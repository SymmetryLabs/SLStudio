/**
 * Copyright 2013- Mark C. Slee, Heron Arts LLC
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * @author Mark C. Slee <mark@heronarts.com>
 */

package heronarts.lx;

import heronarts.lx.midi.MidiAftertouch;
import heronarts.lx.midi.MidiControlChange;
import heronarts.lx.midi.LXMidiListener;
import heronarts.lx.midi.MidiNote;
import heronarts.lx.midi.MidiNoteOn;
import heronarts.lx.midi.MidiPitchBend;
import heronarts.lx.midi.MidiProgramChange;
import heronarts.lx.midi.LXShortMessage;
import heronarts.lx.color.ColorParameter;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.StringParameter;
import heronarts.lx.parameter.LXListenableParameter;
import heronarts.lx.parameter.LXParameterListener;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.osc.LXOscComponent;
import heronarts.lx.osc.OscMessage;
import heronarts.lx.osc.LXOscEngine;
import heronarts.lx.warp.LXWarp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.ShortMessage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.SocketException;
import java.net.UnknownHostException;

/**
 * Records changes to the controls of channels, patterns, effects and warps
 * as timestamped events, and plays them back. The recording is saved inside
 * the project file.
 *
 * Ported from the Hike Studio (Volume) version, with fixes:
 *  - pattern changes are saved by name, so they survive a project reload
 *  - listeners are attached once per parameter, so repeated takes don't
 *    record duplicate events
 *  - Stop stops the audio track, and looping restarts it with the lights
 *  - Record/Play/Stop run on the engine thread
 *
 * Controllable over OSC at /lx/automation/&lt;param&gt; (e.g. /lx/automation/Play).
 */
public class LXAutomationRecorder extends LXRunnableComponent implements LXEngine.MessageListener, LXMidiListener, LXOscComponent {

    private final static String EVENT_PATTERN = "PATTERN";
    private final static String EVENT_PARAMETER = "PARAMETER";
    private final static String EVENT_MESSAGE = "MESSAGE";
    private final static String EVENT_MIDI = "MIDI";
    private final static String EVENT_FINISH = "FINISH";

    private final static String KEY_EVENTS = "AUTOMATION_EVENTS";
    private final static String KEY_EVENT = "event";
    private final static String KEY_MILLIS = "millis";
    private final static String KEY_CHANNEL = "channel";
    private final static String KEY_PATTERN = "pattern";
    private final static String KEY_PATTERN_INDEX = "patternIndex";
    private final static String KEY_PARAMETER = "parameter";
    private final static String KEY_VALUE = "value";
    private final static String KEY_COMMAND = "command";
    private final static String KEY_DATA_1 = "data1";
    private final static String KEY_DATA_2 = "data2";
    private final static String KEY_MESSAGE = "message";

    private final static String DEFAULT_VEZER_IP_ADDRESS = "localhost";
    private final static String DEFAULT_VEZER_OSC_PORT = "7777";
    private final static String DEFAULT_VEZER_SEQUENCE = "";

    private final LX lx;
    private final LXEngine engine;
    private LXOscEngine.Transmitter osc = null;

    public final BooleanParameter armRecord = new BooleanParameter("ArmRecord", false);
    public final BooleanParameter triggerVezer = new BooleanParameter("TriggerVezer", false);

    public final StringParameter vezerIpAddress = new StringParameter("VezerIpAddress", DEFAULT_VEZER_IP_ADDRESS);
    public final StringParameter vezerOscPort = new StringParameter("VezerPort", DEFAULT_VEZER_OSC_PORT);
    public final StringParameter vezerSequence = new StringParameter("VezerSequence", DEFAULT_VEZER_SEQUENCE);

    public final BooleanParameter looping = new BooleanParameter("Loop", false);

    /** Start playback automatically when the project is opened. */
    public final BooleanParameter autoPlay = new BooleanParameter("AutoPlay", false);

    public final BooleanParameter record = new BooleanParameter("Record")
            .setMode(BooleanParameter.Mode.MOMENTARY);
    public final BooleanParameter play = new BooleanParameter("Play")
            .setMode(BooleanParameter.Mode.MOMENTARY);
    public final BooleanParameter stop = new BooleanParameter("Stop")
            .setMode(BooleanParameter.Mode.MOMENTARY);

    private final List<LXChannel> channels = new ArrayList<LXChannel>();
    private final List<LXListenableParameter> automatableParameters = new ArrayList<>();
    private final Map<LXChannel, LXChannel.Listener> channelListeners = new HashMap<>();

    /* Events can be added from the UI thread (knob moves) and the engine thread (OSC). */
    private final List<LXAutomationEvent> events = Collections.synchronizedList(new ArrayList<LXAutomationEvent>());
    private final Map<String, LXParameter> pathToParameter = new HashMap<String, LXParameter>();
    private final Map<LXParameter, String> parameterToPath = new HashMap<LXParameter, String>();

    /* One shared listener, attached once per parameter and removed in clear(). */
    private final LXParameterListener recordingListener = (LXParameter p) -> {
        if (armRecord.isOn() && parameterToPath.containsKey(p)) {
            events.add(new ParameterAutomationEvent(p));
        }
    };

    private boolean listeningToEngine = false;
    private boolean startedAudio = false;

    private int cursor = 0;
    private volatile double elapsedMillis = 0;

    /* Keeps the cues in step with the song that is really being heard. */
    private final CueClock cueClock = new CueClock();

    private FinishAutomationEvent lastDuration = null;

    /**
     * AutoPlay waits this long after a project opens before starting, so the
     * audio device, outputs and patterns have settled (e.g. after a crash and
     * automatic reopen).
     */
    public static final double AUTOPLAY_DELAY_MS = 10_000;

    /**
     * Asked when AutoPlay is about to start. If it returns false (e.g. outside
     * show hours) the show is not started and output brightness is set to 0,
     * so a reopen at an off time stays dark and silent. Null means always allowed.
     */
    public volatile java.util.function.BooleanSupplier autoPlayAllowed = null;

    /**
     * Output brightness a show starts at when brightness is 0 at Play time.
     * Set from flow-show-brightness.txt by FlowHealth (default 1.0).
     */
    public volatile double showBrightness = 1.0;

    private volatile double autoPlayCountdownMs = -1;
    /* Brightness before AutoPlay was held off, restored when a show next starts. */
    private double heldBrightness = -1;

    public LXAutomationRecorder(LX lx, LXEngine engine) {
        super(lx, "automation");

        this.lx = lx;
        this.engine = engine;

        addParameter(armRecord);
        addParameter(triggerVezer);
        addParameter(vezerSequence);
        addParameter(vezerOscPort);
        addParameter(vezerIpAddress);
        addParameter(looping);
        addParameter(autoPlay);
        addParameter(record);
        addParameter(play);
        addParameter(stop);

        engine.addLoopTask(this::autoPlayLoop);

        // Transport state is never saved, so opening a project never starts
        // recording or playing on its own (AutoPlay handles that explicitly).
        armRecord.setShouldSerialize(false);
        record.setShouldSerialize(false);
        play.setShouldSerialize(false);
        stop.setShouldSerialize(false);
        running.setShouldSerialize(false);
        trigger.setShouldSerialize(false);

        try {
            int port = Integer.parseInt(vezerOscPort.getString());
            this.osc = engine.osc.transmitter(vezerIpAddress.getString(), port);
        } catch (SocketException e) {
            e.printStackTrace();
        } catch (UnknownHostException e) {
            e.printStackTrace();
        }

        vezerIpAddress.addListener((LXParameter p) -> {
            if (osc == null) {
                return;
            }
            try {
                osc.setHost(vezerIpAddress.getString());
            } catch (UnknownHostException e) {
                e.printStackTrace();
            }
        });
        vezerOscPort.addListener((LXParameter p) -> {
            if (osc == null) {
                return;
            }
            try {
                osc.setPort(Integer.parseInt(vezerOscPort.getString()));
            } catch (NumberFormatException e) {
                System.err.println("LXAutomationRecorder::Invalid Vezer port: " + vezerOscPort.getString());
            }
        });

        // Record toggles: press once to start, again to finish.
        record.addListener((LXParameter p) -> {
            if (record.isOn()) {
                record.setValue(false);
                engine.addTask(() -> {
                    if (isRunning() && armRecord.isOn()) {
                        stop();
                    } else if (armRecord.isOn()) {
                        trigger();
                    }
                });
            }
        });

        // Play always restarts from the top, lights and audio together.
        play.addListener((LXParameter p) -> {
            if (play.isOn()) {
                play.setValue(false);
                engine.addTask(this::startPlayback);
            }
        });

        stop.addListener((LXParameter p) -> {
            if (stop.isOn()) {
                stop.setValue(false);
                engine.addTask(() -> reset());
            }
        });
    }

    private void startPlayback() {
        if (armRecord.isOn() || isEmpty()) {
            return;
        }
        autoPlayCountdownMs = -1;
        if (heldBrightness >= 0) {
            engine.output.brightness.setValue(heldBrightness);
            heldBrightness = -1;
        }
        // A project saved at brightness 0 (or a reopen held dark at brightness 0)
        // would otherwise play the whole show dark (FLOW, Dec 12 2026).
        if (engine.output.brightness.getValue() <= 0) {
            System.out.println("LXAutomationRecorder::show starting with output brightness 0, raising to " + showBrightness);
            engine.output.brightness.setValue(showBrightness);
        }
        reset();
        trigger();
    }

    /** True while an AutoPlay start is counting down after a project open. */
    public boolean isAutoPlayPending() {
        return autoPlayCountdownMs >= 0;
    }

    /* Runs every frame; only does work while an AutoPlay start is pending. */
    private void autoPlayLoop(double deltaMs) {
        if (autoPlayCountdownMs < 0) {
            return;
        }
        autoPlayCountdownMs -= deltaMs;
        if (autoPlayCountdownMs > 0) {
            return;
        }
        autoPlayCountdownMs = -1;
        java.util.function.BooleanSupplier allowed = autoPlayAllowed;
        if (allowed == null || allowed.getAsBoolean()) {
            System.out.println("LXAutomationRecorder::AutoPlay starting show");
            startPlayback();
        } else {
            System.out.println("LXAutomationRecorder::AutoPlay held: outside show hours, output brightness set to 0");
            if (heldBrightness < 0) {
                heldBrightness = engine.output.brightness.getValue();
            }
            engine.output.brightness.setValue(0);
        }
    }

    private abstract class LXAutomationEvent {

        private final String eventType;
        public double millis;

        private LXAutomationEvent(String eventType) {
            this.eventType = eventType;
            this.millis = elapsedMillis;
        }

        public final JsonObject toJson() {
            JsonObject jsonObj = new JsonObject();
            jsonObj.addProperty(KEY_EVENT, this.eventType);
            jsonObj.addProperty(KEY_MILLIS, (float) this.millis);
            toJson(jsonObj);
            return jsonObj;
        }

        protected abstract void toJson(JsonObject jsonObj);

        abstract void play();
    }

    private class PatternAutomationEvent extends LXAutomationEvent {

        final LXChannel channel;
        final LXPattern pattern;

        private PatternAutomationEvent(LXChannel channel, LXPattern pattern) {
            super(EVENT_PATTERN);
            this.channel = channel;
            this.pattern = pattern;
        }

        @Override
        void play() {
            if (this.pattern != null) {
                this.channel.goPattern(this.pattern);
            }
        }

        @Override
        protected void toJson(JsonObject jsonObj) {
            jsonObj.addProperty(KEY_CHANNEL, this.channel.getIndex());
            // Save the real pattern name (the Volume version wrote the literal
            // text "class name" here, so pattern changes were lost on reload).
            jsonObj.addProperty(KEY_PATTERN, this.pattern.getClass().getName());
            jsonObj.addProperty(KEY_PATTERN_INDEX, this.channel.getPatterns().indexOf(this.pattern));
        }
    }

    private class ParameterAutomationEvent extends LXAutomationEvent {

        final LXParameter parameter;
        final double value;

        private ParameterAutomationEvent(LXParameter parameter) {
            this(parameter, parameter.getValue());
        }

        private ParameterAutomationEvent(LXParameter parameter, double value) {
            super(EVENT_PARAMETER);
            this.parameter = parameter;
            this.value = value;
        }

        @Override
        void play() {
            this.parameter.setValue(this.value);
        }

        @Override
        protected void toJson(JsonObject jsonObj) {
            jsonObj.addProperty(KEY_PARAMETER, parameterToPath.get(this.parameter));
            jsonObj.addProperty(KEY_VALUE, (float) this.value);
        }
    }

    private class MidiAutomationEvent extends LXAutomationEvent {

        private final LXShortMessage shortMessage;

        private MidiAutomationEvent(LXShortMessage shortMessage) {
            super(EVENT_MIDI);
            this.shortMessage = shortMessage;
        }

        @Override
        protected void toJson(JsonObject jsonObj) {
            jsonObj.addProperty(KEY_CHANNEL, this.shortMessage.getChannel());
            jsonObj.addProperty(KEY_COMMAND, this.shortMessage.getCommand());
            jsonObj.addProperty(KEY_DATA_1, this.shortMessage.getData1());
            jsonObj.addProperty(KEY_DATA_2, this.shortMessage.getData2());
        }

        @Override
        void play() {
            engine.midi.dispatch(this.shortMessage);
        }
    }

    private class MessageAutomationEvent extends LXAutomationEvent {

        private final String message;

        private MessageAutomationEvent(String message) {
            super(EVENT_MESSAGE);
            this.message = message;
        }

        @Override
        protected void toJson(JsonObject jsonObj) {
            jsonObj.addProperty(KEY_MESSAGE, this.message);
        }

        @Override
        void play() {
            engine.broadcastMessage(this.message);
        }
    }

    private class FinishAutomationEvent extends LXAutomationEvent {

        private FinishAutomationEvent() {
            super(EVENT_FINISH);
            lastDuration = this;
        }

        @Override
        void play() {
            if (looping.isOn()) {
                elapsedMillis = 0;
                cursor = 0;
                cueClock.reset();
                // Restart the song together with the lights.
                if (startedAudio) {
                    engine.audio.output.trigger.setValue(true);
                }
            } else {
                reset();
            }
        }

        @Override
        protected void toJson(JsonObject jsonObj) {
            // Nothing extra needed
        }
    }

    public boolean isEmpty() {
        return events.isEmpty();
    }

    public boolean isRecording() {
        return isRunning() && armRecord.isOn();
    }

    public String getDurationString() {
        if (lastDuration != null) {
            return millisToString(lastDuration.millis);
        }
        return millisToString(0);
    }

    public String getPlayheadString() {
        return millisToString(elapsedMillis);
    }

    private String millisToString(double millis) {
        int totalSeconds = (int) (millis / 1000);
        return String.format("%d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    public String getOscAddress() {
        return "/lx/automation";
    }

    private LXAutomationRecorder registerEngine() {
        for (LXParameter parameter : this.engine.getParameters()) {
            // Don't record engine housekeeping (threading), or playback
            // would flip threading modes mid-show.
            if (parameter == engine.isMultithreaded
                || parameter == engine.isChannelMultithreaded
                || parameter == engine.isNetworkMultithreaded) {
                continue;
            }
            if (parameter instanceof LXListenableParameter) {
                registerParameter("engine/" + parameter.getLabel(), (LXListenableParameter) parameter);
            }
        }
        return this;
    }

    private LXAutomationRecorder registerChannel(LXChannel channel) {
        String path = "channel/" + channel.getIndex();
        this.channels.add(channel);
        LXChannel.Listener listener = new LXChannel.AbstractListener() {
            @Override
            public void patternWillChange(LXChannel channel, LXPattern pattern,
                    LXPattern nextPattern) {
                if (armRecord.isOn() && nextPattern != null) {
                    events.add(new PatternAutomationEvent(channel, nextPattern));
                }
            }
        };
        channel.addListener(listener);
        this.channelListeners.put(channel, listener);

        registerParameter(path + "/fader", channel.fader);
        registerParameter(path + "/blendMode", channel.blendMode);

        Map<String, Integer> seen = new HashMap<>();
        for (LXPattern pattern : channel.getPatterns()) {
            registerComponent(uniquePath(path + "/pattern/", pattern, seen), pattern);
        }
        for (LXEffect effect : channel.getEffects()) {
            registerComponent(uniquePath(path + "/effect/", effect, seen), effect);
        }
        for (LXWarp warp : channel.getWarps()) {
            registerComponent(uniquePath(path + "/warp/", warp, seen), warp);
        }
        return this;
    }

    /**
     * Path by class name; a second instance of the same class on the same
     * channel gets "#2" etc. so the two don't overwrite each other.
     */
    private String uniquePath(String prefix, LXComponent component, Map<String, Integer> seen) {
        String base = prefix + component.getClass().getName();
        int n = seen.getOrDefault(base, 0) + 1;
        seen.put(base, n);
        return (n == 1) ? base : base + "#" + n;
    }

    private LXAutomationRecorder registerComponent(String prefix, LXComponent component) {
        for (LXParameter parameter : component.getParameters()) {
            if (parameter instanceof LXListenableParameter) {
                registerParameter(prefix + "/" + parameter.getLabel(), (LXListenableParameter) parameter);
            }
        }
        return this;
    }

    private LXAutomationRecorder registerParameter(String path, LXListenableParameter parameter) {
        // A colour is one packed number that does not survive being saved (it
        // comes back as black, which turned the FLOW spots off). Its hue,
        // saturation and brightness are separate parameters and are recorded.
        if (parameter instanceof ColorParameter) {
            return this;
        }
        // Each parameter is registered (and listened to) exactly once.
        if (this.parameterToPath.containsKey(parameter) || this.pathToParameter.containsKey(path)) {
            return this;
        }
        this.pathToParameter.put(path, parameter);
        this.parameterToPath.put(parameter, path);
        this.automatableParameters.add(parameter);
        parameter.addListener(this.recordingListener);
        return this;
    }

    private void playVezerSequence() {
        triggerVezerSequence(1);
    }

    private void pauseVezerSequence() {
        triggerVezerSequence(0);
    }

    private void triggerVezerSequence(int on) {
        if (!triggerVezer.isOn() || osc == null) {
            return;
        }
        OscMessage message = new OscMessage("/vezer/" + vezerSequence.getString() + "/play").add(on);
        try {
            osc.send(message);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onStart() {
        this.elapsedMillis = 0;
        this.cursor = 0;
        this.cueClock.reset();
        if (this.armRecord.isOn()) {
            initialize();
            // Snapshot of every control at time 0, so playback always starts
            // from the same state.
            for (LXParameter parameter : automatableParameters) {
                this.events.add(new ParameterAutomationEvent(parameter));
            }
            for (LXChannel channel : this.channels) {
                LXPattern active = channel.getActivePattern();
                if (active != null) {
                    this.events.add(new PatternAutomationEvent(channel, active));
                }
            }
            playVezerSequence();
        } else {
            this.startedAudio = true;
            engine.audio.output.trigger.setValue(true);
        }
    }

    @Override
    protected void onStop() {
        if (this.armRecord.isOn()) {
            this.events.add(new FinishAutomationEvent());
            this.armRecord.setValue(false);
            pauseVezerSequence();
        }
        if (this.startedAudio) {
            this.startedAudio = false;
            engine.audio.output.play.setValue(false);
        }
    }

    @Override
    protected void onReset() {
        this.cursor = 0;
        this.elapsedMillis = 0;
    }

    @Override
    protected void run(double deltaMs) {
        if (this.armRecord.isOn() || !this.startedAudio) {
            this.elapsedMillis += deltaMs;
        } else {
            this.elapsedMillis = this.cueClock.advance(
                this.elapsedMillis, deltaMs, engine.audio.output.getPositionMillis());
        }
        if (!this.armRecord.isOn()) {
            if (isEmpty()) {
                stop();
                return;
            }
            while (isRunning() && (this.cursor < this.events.size())) {
                LXAutomationEvent event = this.events.get(this.cursor);
                if (this.elapsedMillis < event.millis) {
                    return;
                }
                ++this.cursor;
                event.play();
            }
        }
    }

    public final JsonArray toJson() {
        JsonArray jsonArr = new JsonArray();
        synchronized (this.events) {
            for (LXAutomationEvent event : this.events) {
                jsonArr.add(event.toJson());
            }
        }
        return jsonArr;
    }

    /** Removes the recording and detaches every listener. */
    public void clear() {
        for (LXListenableParameter parameter : automatableParameters) {
            parameter.removeListener(this.recordingListener);
        }
        for (Map.Entry<LXChannel, LXChannel.Listener> entry : channelListeners.entrySet()) {
            entry.getKey().removeListener(entry.getValue());
        }
        if (listeningToEngine) {
            engine.midi.removeListener(this);
            engine.removeMessageListener(this);
            listeningToEngine = false;
        }
        channelListeners.clear();
        channels.clear();
        automatableParameters.clear();
        events.clear();
        pathToParameter.clear();
        parameterToPath.clear();
        lastDuration = null;
    }

    private void initialize() {
        clear();
        registerEngine();
        for (LXChannel channel : engine.getChannels()) {
            registerChannel(channel);
        }
        for (LXEffect effect : engine.masterChannel.getEffects()) {
            registerComponent("effect/" + effect.getClass().getName(), effect);
        }
        for (LXWarp warp : engine.masterChannel.getWarps()) {
            registerComponent("warp/" + warp.getClass().getName(), warp);
        }
        engine.midi.addListener(this);
        engine.addMessageListener(this);
        listeningToEngine = true;
    }

    @Override
    public void save(LX lx, JsonObject obj) {
        super.save(lx, obj);
        obj.add(KEY_EVENTS, toJson());
    }

    @Override
    public void load(LX lx, JsonObject json) {
        reset();
        if (!json.has(KEY_EVENTS)) {
            // Project has no recording: don't carry settings over from the last one.
            looping.setValue(false);
            autoPlay.setValue(false);
        }
        super.load(lx, json);
        armRecord.setValue(false);

        // Remove everything first
        initialize();

        if (json.has(KEY_EVENTS)) {
            JsonArray jsonArr = json.getAsJsonArray(KEY_EVENTS);
            // Unknown paths are reported once each at the end, not per event:
            // big recordings have hundreds of thousands of events, and a line
            // per event made opening a project look frozen.
            Map<String, Integer> unknownPaths = new HashMap<>();
            int badEvents = 0;

            for (JsonElement element : jsonArr) {
                try {
                    JsonObject obj = element.getAsJsonObject();
                    LXAutomationEvent event = null;
                    String eventType = obj.get(KEY_EVENT).getAsString();
                    if (eventType.equals(EVENT_PARAMETER)) {
                        String parameterPath = obj.get(KEY_PARAMETER).getAsString();
                        LXParameter parameter = pathToParameter.get(parameterPath);
                        if (parameter == null) {
                            parameter = pathToParameter.get(legacyPath(parameterPath));
                        }
                        if (parameter != null) {
                            event = new ParameterAutomationEvent(parameter, obj.get(KEY_VALUE).getAsFloat());
                        } else {
                            unknownPaths.merge(parameterPath, 1, Integer::sum);
                        }
                    } else if (eventType.equals(EVENT_PATTERN)) {
                        event = loadPatternEvent(obj);
                    } else if (eventType.equals(EVENT_MIDI)) {
                        int command = obj.get(KEY_COMMAND).getAsInt();
                        int channel = obj.get(KEY_CHANNEL).getAsInt();
                        int data1 = obj.get(KEY_DATA_1).getAsInt();
                        int data2 = obj.get(KEY_DATA_2).getAsInt();
                        try {
                            ShortMessage sm = new ShortMessage();
                            sm.setMessage(command, channel, data1, data2);
                            event = new MidiAutomationEvent(LXShortMessage.fromShortMessage(sm));
                        } catch (InvalidMidiDataException imdx) {
                            System.err.println("LXAutomationRecorder::Invalid midi data: " + imdx.getMessage());
                        }
                    } else if (eventType.equals(EVENT_MESSAGE)) {
                        String message = obj.get(KEY_MESSAGE).getAsString();
                        event = new MessageAutomationEvent(message);
                    } else if (eventType.equals(EVENT_FINISH)) {
                        event = new FinishAutomationEvent();
                    }
                    if (event != null) {
                        event.millis = obj.get(KEY_MILLIS).getAsFloat();
                        this.events.add(event);
                    }
                } catch (RuntimeException rx) {
                    if (badEvents++ < 10) {
                        System.err.println("LXAutomationRecorder::Invalid automation event: " + element);
                    }
                }
            }
            if (badEvents > 10) {
                System.err.println("LXAutomationRecorder::" + badEvents + " invalid automation events in total");
            }
            for (Map.Entry<String, Integer> e : unknownPaths.entrySet()) {
                System.err.println("LXAutomationRecorder::Skipped " + e.getValue()
                    + " events for unknown parameter: " + e.getKey());
            }
            System.out.println("LXAutomationRecorder::Loaded " + this.events.size()
                + " of " + jsonArr.size() + " automation events");
        }

        if (autoPlay.isOn() && !isEmpty()) {
            System.out.println("LXAutomationRecorder::AutoPlay in " + (int) (AUTOPLAY_DELAY_MS / 1000) + "s");
            autoPlayCountdownMs = AUTOPLAY_DELAY_MS;
        } else {
            autoPlayCountdownMs = -1;
        }
    }

    private static final java.util.regex.Pattern LEGACY_PATH =
        java.util.regex.Pattern.compile("^(channel/\\d+/(?:pattern|effect|warp))(?=[^/])");

    /**
     * Old Volume recordings joined the slot and class with no slash
     * ("channel/28/patterncom.x.Noise/Speed"); today's paths are
     * "channel/28/pattern/com.x.Noise/Speed".
     */
    private static String legacyPath(String path) {
        return LEGACY_PATH.matcher(path).replaceFirst("$1/");
    }

    private LXAutomationEvent loadPatternEvent(JsonObject obj) {
        int channelIndex = obj.get(KEY_CHANNEL).getAsInt();
        List<LXChannel> all = engine.getChannels();
        if (channelIndex < 0 || channelIndex >= all.size()) {
            System.err.println("LXAutomationRecorder::Invalid channel: " + channelIndex);
            return null;
        }
        LXChannel channel = all.get(channelIndex);
        String className = obj.get(KEY_PATTERN).getAsString();
        if (className.equals("class name")) {
            // Old Volume recordings wrote this placeholder instead of the
            // pattern; the active pattern comes from the project itself.
            return null;
        }

        // Prefer the exact slot (handles two copies of one pattern), fall
        // back to the first pattern of that class.
        LXPattern pattern = null;
        if (obj.has(KEY_PATTERN_INDEX)) {
            int idx = obj.get(KEY_PATTERN_INDEX).getAsInt();
            List<LXPattern> patterns = channel.getPatterns();
            if (idx >= 0 && idx < patterns.size()
                && patterns.get(idx).getClass().getName().equals(className)) {
                pattern = patterns.get(idx);
            }
        }
        if (pattern == null) {
            pattern = channel.getPatternByClassName(className);
        }
        if (pattern == null) {
            System.err.println("LXAutomationRecorder::Pattern not found on channel " + channelIndex + ": " + className);
            return null;
        }
        return new PatternAutomationEvent(channel, pattern);
    }

    private void midiEventReceived(LXShortMessage shortMessage) {
        if (this.armRecord.isOn()) {
            this.events.add(new MidiAutomationEvent(shortMessage));
        }
    }

    @Override
    public void noteOnReceived(MidiNoteOn note) {
        midiEventReceived(note);
    }

    @Override
    public void noteOffReceived(MidiNote note) {
        midiEventReceived(note);
    }

    @Override
    public void controlChangeReceived(MidiControlChange cc) {
        midiEventReceived(cc);
    }

    @Override
    public void programChangeReceived(MidiProgramChange pc) {
        midiEventReceived(pc);
    }

    @Override
    public void pitchBendReceived(MidiPitchBend pitchBend) {
        midiEventReceived(pitchBend);
    }

    @Override
    public void aftertouchReceived(MidiAftertouch aftertouch) {
        midiEventReceived(aftertouch);
    }

    @Override
    public void onMessage(LXEngine engine, String message) {
        if (this.armRecord.isOn()) {
            this.events.add(new MessageAutomationEvent(message));
        }
    }
}
