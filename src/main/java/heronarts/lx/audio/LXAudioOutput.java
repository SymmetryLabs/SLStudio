/**
 * Copyright 2017- Mark C. Slee, Heron Arts LLC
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

package heronarts.lx.audio;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineListener;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

import heronarts.lx.LX;
import heronarts.lx.osc.LXOscComponent;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.StringParameter;

public class LXAudioOutput extends LXAudioComponent implements LXOscComponent, LineListener {

    private SourceDataLine line;
    private AudioFormat format;
    private AudioInputStream inputStream;

    private boolean stopped = false;
    private boolean closed = false;
    private boolean playable = false;

    private String mediaPath = ".";

    public final BooleanParameter trigger = new BooleanParameter("Trigger", false)
        .setDescription("Triggers playback of the audio file from its beginning");

    public final BooleanParameter play = new BooleanParameter("Play", false)
        .setDescription("Play/Pause state of the output audio file");

    public final BooleanParameter looping = new BooleanParameter("Loop", false)
        .setDescription("Whether playback of the audio file should loop");

    public final StringParameter file = new StringParameter("File")
        .setDescription("File for audio playback");

    public LXAudioOutput(LX lx) {
        super(lx, "Audio Output");
        this.format = STEREO;
        addParameter("file", this.file);
        addParameter("trigger", this.trigger);
        addParameter("looping", this.looping);
        addParameter("play", this.play);
    }

    public String getOscAddress() {
        return "/lx/audio/output";
    }

    /*
     * How much sound is kept ready to play. This was 46 ms, so any longer stall
     * in the program made the music pause.
     */
    private static final int LINE_BUFFER_SIZE = STEREO_FRAME_SIZE * (SAMPLE_RATE / 4);

    private OutputThread outputThread = null;

    /* Frames sent to the sound card since the song last started from the top. */
    private volatile long framesWritten = 0;

    private class OutputThread extends Thread {

        private final SourceDataLine line;

        private final byte[] buffer = new byte[STEREO_BUFFER_SIZE];

        private volatile boolean trigger = false;
        private volatile boolean flush = false;

        private OutputThread(SourceDataLine line) {
            super("LXAudioEngine Output Thread");
            this.line = line;
            setPriority(Thread.MAX_PRIORITY);
        }

        @Override
        public void run() {
            while (!closed) {
                while (stopped) {
                    if (closed) {
                        return;
                    }
                    try {
                        synchronized (this) {
                            // Checked again under the lock, so a start() can't be missed
                            if (stopped && !closed) {
                                wait();
                            }
                        }
                    } catch (InterruptedException ix) {}
                }

                try {
                    if (this.flush) {
                        line.flush();
                        this.flush = false;
                    }

                    if (this.trigger) {
                        // Drop what is left of the old sound so the song starts now
                        line.flush();
                        framesWritten = 0;
                        if (inputStream.markSupported()) {
                            inputStream.reset();
                        } else {
                            System.err.println("Audio format does not support reset");
                        }
                        this.trigger = false;
                    }

                    boolean mono = inputStream.getFormat().getChannels() == 1;

                    // Read from the input stream
                    int len = inputStream.read(this.buffer, 0, mono ? MONO_BUFFER_SIZE : STEREO_BUFFER_SIZE);

                    // Reached the end of the file...
                    if (len <= 0) {
                        line.drain();
                        synchronized (this) {
                            // If the show restarted the song while its last sound was
                            // playing out, let it restart instead of stopping it.
                            if (!this.trigger) {
                                this.trigger = true;
                                if (!looping.isOn()) {
                                    play.setValue(false);
                                }
                            }
                        }
                        continue;
                    }

                    // When reading mono files, double the length for stereo output
                    if (mono) {
                        for (int i = len - MONO_FRAME_SIZE; i >= 0; i -= MONO_FRAME_SIZE) {
                            this.buffer[2*i] = this.buffer[2*i+2] = this.buffer[i];
                            this.buffer[2*i+1] = this.buffer[2*i+3] = this.buffer[i+1];
                        }
                        len *= 2;
                    }

                    // Write to the output line
                    try {
                        framesWritten += line.write(this.buffer, 0, len) / STEREO_FRAME_SIZE;
                        com.symmetrylabs.slstudio.health.FlowHealthStats.audioWritten(this.buffer, len);
                    } catch (Exception x) {
                        com.symmetrylabs.slstudio.health.FlowHealthStats.audioFailed(x);
                        System.err.println("LXAudioOutput error: " + x.getLocalizedMessage());
                        x.printStackTrace();
                        play.setValue(false);
                    }

                    // TODO(mcslee): Need some kind of timing-fu in here so that the metering
                    // is in sync. Right now this sort of rushes ahead as the ouptut buffer is
                    // big.

                    // Put the left and right buffers
                    left.putSamples(this.buffer, 0, STEREO_BUFFER_SIZE, STEREO_FRAME_SIZE);
                    right.putSamples(this.buffer, 2, STEREO_BUFFER_SIZE, STEREO_FRAME_SIZE);
                    mix.computeMix(left, right);

                } catch (IOException iox) {
                    System.err.println(iox);
                    iox.printStackTrace();
                    break;
                }
            }

            line.flush();
        }
    }

    public LXAudioOutput setMediaPath(String mediaPath) {
        this.mediaPath = mediaPath;
        return this;
    }

    private void setInputStream(File file) {
        try {
            setInputStream(new FileInputStream(file));
        } catch (FileNotFoundException fnfx) {
            System.err.println(fnfx.getLocalizedMessage());
        }
    }

    private boolean setInputStream(InputStream inputStream) {
        if (!inputStream.markSupported()) {
            inputStream = new BufferedInputStream(inputStream);
        }
        try {
            return setAudioInputStream(AudioSystem.getAudioInputStream(inputStream));
        } catch (UnsupportedAudioFileException uafx) {
            uafx.printStackTrace(System.err);
            System.err.println(uafx.getLocalizedMessage());
        } catch (IOException iox) {
            System.err.println(iox.getLocalizedMessage());
        }
        return false;
    }

    private boolean setAudioInputStream(AudioInputStream inputStream) {
        AudioFormat format = inputStream.getFormat();
        playable = false;

        // Decode MP3 formats or whatever-or-other we got
        if (format.getEncoding() != AudioFormat.Encoding.PCM_SIGNED) {
            try {
                inputStream = AudioSystem.getAudioInputStream(STEREO, inputStream);
                if (!inputStream.markSupported()) {
                    // Buffer it! We need reset/mark support
                    inputStream = new AudioInputStream(new BufferedInputStream(inputStream), STEREO, inputStream.getFrameLength());
                }
                format = inputStream.getFormat();
            } catch (Exception x) {
                System.err.println("Invalid audio format: " + x.getLocalizedMessage());
                return false;
            }
        }

        if (format.getEncoding() != AudioFormat.Encoding.PCM_SIGNED) {
            System.err.println("Audio must be decodable to PCM_SIGNED data");
            return false;
        }
        if (format.getSampleRate() != SAMPLE_RATE) {
            System.err.println("Audio file must have sample rate of " + SAMPLE_RATE);
            return false;
        }
        if (format.getSampleSizeInBits() != BITS_PER_SAMPLE) {
            System.err.println("Audio file must have " + BITS_PER_SAMPLE + " bits per sample");
            return false;
        }
        if (format.isBigEndian()) {
            System.err.println("Audio file must be little endian");
            return false;
        }
        if (format.getEncoding() != AudioFormat.Encoding.PCM_SIGNED) {
            System.err.println("Audio file must be PCM signed");
            return false;
        }
        if (format.getChannels() > 2) {
            System.err.println("Audio file has more than 2 channels");
        }

        // Okay we're valid!
        this.inputStream = inputStream;
        if (this.inputStream.markSupported()) {
            this.inputStream.mark(Integer.MAX_VALUE);
        }
        if (this.outputThread != null) {
            this.outputThread.flush = true;
        }
        open();
        playable = true;
        return true;
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == this.play) {
            if (this.play.isOn()) {
                if (this.line == null) {
                    this.play.setValue(false);
                } else {
                    start();
                }
            } else {
                stop();
            }
        } else if (p == this.trigger) {
            if (this.trigger.isOn()) {
                if (this.line != null) {
                    synchronized (this.outputThread) {
                        this.play.setValue(true);
                        this.outputThread.trigger = true;
                        if (this.stopped) {
                            start();
                        }
                    }
                }
                this.trigger.setValue(false);
            }
        } else if (p == this.file) {
            String path = this.file.getString();
            if (path != null && path.length() > 0) {
                setInputStream(new File(this.mediaPath, path));
            } else {
                stop();
            }
        }
    }

    public String getFileName() {
        return new File(this.file.getString()).getName();
    }

    private void open() {
        if (this.line == null) {
            try {
                this.line = (SourceDataLine) AudioSystem.getLine(STEREO_SOURCE_LINE);
                this.line.addLineListener(this);
                this.closed = false;
                this.line.open(this.format, LINE_BUFFER_SIZE);
                this.stopped = true;
                if (this.play.isOn()) {
                    this.stopped = false;
                    this.line.start();
                }
                this.outputThread = new OutputThread(this.line);
                this.outputThread.start();
            } catch (Exception x) {
                System.err.println(x.getLocalizedMessage());
                return;
            }
        }
    }

    void start() {
        if (this.line != null) {
            this.stopped = false;
            this.line.start();
            synchronized (this.outputThread) {
                this.outputThread.notify();
            }
        }
    }

    void stop() {
        if (this.line != null) {
            this.stopped = true;
            this.line.stop();
        }
    }

    /**
     * Position in the song of the sound being heard now, in milliseconds: what has
     * been sent to the sound card, less what is still waiting in its buffer.
     * Negative if nothing is playing or the song is just being restarted.
     */
    public double getPositionMillis() {
        SourceDataLine line = this.line;
        OutputThread thread = this.outputThread;
        if (line == null || thread == null || thread.trigger || this.stopped || this.closed || !this.play.isOn()) {
            return -1;
        }
        long waiting = (line.getBufferSize() - line.available()) / STEREO_FRAME_SIZE;
        return Math.max(0, (this.framesWritten - waiting) * 1000. / SAMPLE_RATE);
    }

    public boolean isPlayable() {
        return playable;
    }

    @Override
    public void update(LineEvent event) {
        LineEvent.Type type = event.getType();
        if (type == LineEvent.Type.OPEN) {
            System.out.println("LXAudioOuput OPEN");
        } else if (type == LineEvent.Type.START){
            System.out.println("LXAudioOuput START");
        } else if (type == LineEvent.Type.STOP) {
            System.out.println("LXAudioOuput STOP");
            // This message can arrive late, after the song was already started
            // again. Believe it only if the song is meant to be stopped.
            if (this.line == event.getLine() && !this.play.isOn()) {
                this.stopped = true;
            }
        } else if (type == LineEvent.Type.CLOSE) {
            System.out.println("LXAudioOuput CLOSE");
            if (this.line == event.getLine()) {
                this.closed = true;
            }
        }
    }

    void reset() {
        this.play.setValue(false);
        this.looping.setValue(false);
        this.file.setValue("");
    }
}
