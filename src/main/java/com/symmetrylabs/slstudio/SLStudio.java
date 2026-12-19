package com.symmetrylabs.slstudio;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.symmetrylabs.shows.HasWorkspace;
import com.symmetrylabs.shows.Show;
import com.symmetrylabs.shows.ShowRegistry;
import com.symmetrylabs.shows.base.SLShow;
import com.symmetrylabs.shows.tree.Anemometer;
import com.symmetrylabs.slstudio.envelop.Envelop;
import com.symmetrylabs.slstudio.lightcode.LightCodeChannelTool;
import com.symmetrylabs.slstudio.lightcode.PatternOscRouter;
import com.symmetrylabs.slstudio.envelop.EnvelopOscListener;
import com.symmetrylabs.slstudio.mappings.Mappings;
import com.symmetrylabs.slstudio.mappings.SLSculptureControllerMapping;
import com.symmetrylabs.slstudio.midi.NotationXLListener;
import com.symmetrylabs.slstudio.output.MappingPixlite;
import com.symmetrylabs.slstudio.output.OutputControl;
import com.symmetrylabs.slstudio.performance.APC40Listener;
import com.symmetrylabs.slstudio.performance.FoxListener;
import com.symmetrylabs.slstudio.performance.PerformanceManager;
import com.symmetrylabs.slstudio.ui.UIFramerateControl;
import com.symmetrylabs.slstudio.ui.UISpeed;
import com.symmetrylabs.slstudio.ui.UIWorkspace;
import com.symmetrylabs.util.BlobTracker;
import com.symmetrylabs.util.DrawHelper;
import com.symmetrylabs.util.MarkerSource;
import com.symmetrylabs.util.Utils;
import com.symmetrylabs.util.dispatch.Dispatcher;
import com.symmetrylabs.slstudio.cue.CueManager;
import com.symmetrylabs.slstudio.logging.CrashHandler;
import com.symmetrylabs.slstudio.logging.CrashLog;
import com.symmetrylabs.slstudio.logging.FreezeDetector;
import com.symmetrylabs.slstudio.sync.NetworkSyncManager;

import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.SocketException;
import java.util.HashMap;
import java.util.Map;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BooleanParameter;
import processing.core.PApplet;
import processing.core.PFont;
import processing.opengl.PJOGL;

import static com.symmetrylabs.util.DistanceConstants.FEET;

public class SLStudio extends PApplet implements ApplicationState.Provider {
    public static SLStudio applet;
    public static final Font MONO_FONT = new Font("Inconsolata-Bold-14.vlw", 14, 17);
    public static final String SHOW_FILE_NAME = ".show";
    public static final String RESTART_FILE_NAME = ".restart";
    public static final int ENVELOP_OSC_PORT = 3377;
    public static final String MUTE_FILE_NAME = "start-muted";

    private SLStudioLX lx;
    public Show show;
    public String showName;
    private Dispatcher dispatcher;
    private Mappings mappings;
    public OutputControl outputControl;
    public MappingPixlite[] mappingPixlites;
    public APC40Listener apc40Listener;
    public PerformanceManager performanceManager;
    public CueManager cueManager;
    private BlobTracker blobTracker;
    public NetworkSyncManager networkSyncManager;
    public LightCodeChannelTool lightCodeChannelTool;
    public PatternOscRouter patternOscRouter;
    public Anemometer anemometer;
    private Point startupWindowPosition;

    public final BooleanParameter mappingModeEnabled = new BooleanParameter("Mappings");
    public Map<String, int[]> mappingColorsPerPixlite;

    /** Persistent warning messages to be shown in the UI. */
    protected static final Map<String, String> warnings = new HashMap<>();

    static public void main(String[] args) {
        CrashHandler.install();
        System.out.println("SLStudio: Entering main()");
        // Enable JOGL debug output for OpenGL error diagnosis
        System.setProperty("jogl.debug", "true");
        System.setProperty("com.aparapi.enableShowGeneratedOpenCL", "true");
        System.setProperty("com.aparapi.dumpProfilesOnExit", "true");
        System.out.println("SLStudio: Launching Processing sketch...");
        System.setProperty("com.aparapi.enableShowGeneratedOpenCL", "true");
        System.setProperty("com.aparapi.dumpProfilesOnExit", "true");
        PApplet.main(concat(args, new String[] { SLStudio.class.getName() }));
        System.out.println("SLStudio: PApplet.main() returned");
    }

    @Override
    public void settings() {
        System.out.println("SLStudio: settings() called");
        int windowWidth = displayWidth;
        int windowHeight = displayHeight;
        if (isMacOs()) {
            Rectangle usableBounds = getUsableScreenBounds();
            Insets windowInsets = measureWindowInsets();
            int horizontalInsets = windowInsets.left + windowInsets.right;
            int verticalInsets = windowInsets.top + windowInsets.bottom;
            if (usableBounds.width > horizontalInsets && usableBounds.height > verticalInsets) {
                startupWindowPosition = new Point(usableBounds.x, usableBounds.y);
                windowWidth = usableBounds.width - horizontalInsets;
                windowHeight = usableBounds.height - verticalInsets;
            }
        }
        System.out.println("SLStudio: initial window size " + windowWidth + "x" + windowHeight);
        size(windowWidth, windowHeight, P3D);
        PJOGL.setIcon("application.png");

        String hidpiprop = System.getProperty("com.symmetrylabs.hidpi");
        String osname = System.getProperty("os.name");
        boolean useHiDpi =
            hidpiprop != null ||
            displayDensity() == 2 && (osname != null && osname.startsWith("Windows"));
        System.out.println(
            String.format(
                "%s (dpi=%d os=%s)",
                useHiDpi ? "requesting high-DPI pixel density" : "using normal pixel density",
                displayDensity(), osname));
        pixelDensity(useHiDpi ? 2 : 1);
    }

    private static boolean isMacOs() {
        String osName = System.getProperty("os.name");
        return osName != null && osName.startsWith("Mac");
    }

    private Rectangle getUsableScreenBounds() {
        GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice[] devices = environment.getScreenDevices();
        GraphicsDevice device = environment.getDefaultScreenDevice();
        int display = sketchDisplay();
        if (display >= 1 && display <= devices.length) {
            device = devices[display - 1];
        }
        GraphicsConfiguration configuration = device.getDefaultConfiguration();
        Rectangle bounds = configuration.getBounds();
        Insets screenInsets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        return new Rectangle(
            bounds.x + screenInsets.left,
            bounds.y + screenInsets.top,
            bounds.width - screenInsets.left - screenInsets.right,
            bounds.height - screenInsets.top - screenInsets.bottom
        );
    }

    private static Insets measureWindowInsets() {
        Frame frame = new Frame();
        try {
            frame.addNotify();
            Insets insets = frame.getInsets();
            return new Insets(insets.top, insets.left, insets.bottom, insets.right);
        } finally {
            frame.removeNotify();
            frame.dispose();
        }
    }

    /** Gets the show name from the -Pshow= argument or .show file. */
    public String getSelectedShowName() {
        String showName = System.getProperty("com.symmetrylabs.show");
        if (showName != null && !showName.isEmpty()) return showName;
        String[] lines = loadStrings(SHOW_FILE_NAME);
        if (lines != null && lines.length > 0) return lines[0].trim();
        return null;
    }

    /** Writes out a show name as the default show on next startup. */
    public void saveSelectedShowName(String showName) {
        if (showName != null) {
            saveStrings(SHOW_FILE_NAME, new String[] {showName});
        }
    }

    @Override
    public String showName() {
        return showName;
    }

    @Override
    public OutputControl outputControl() {
        return outputControl;
    }

    @Override // ApplicationState.Provider
    public ApplicationState.Mode interfaceMode() {
        return ApplicationState.Mode.SLSTUDIO;
    }

    @Override
    public void setup() {
        System.out.println("SLStudio: setup() started");
        long setupStart = System.nanoTime();
        applet = this;

        ApplicationState.setProvider(this);
        Utils.setSketchPath(sketchPath());
        CrashLog.setLogDirectory(new File(sketchPath(), "logs" + File.separator + "crashes"));
        FreezeDetector.start(Thread.currentThread());

        // Make sure our crash handler stays installed and covers the animation thread
        // and any threads created before Processing took over.
        CrashHandler.install();
        CrashHandler.applyTo(Thread.currentThread());
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            CrashHandler.applyTo(t);
        }

        showName = getSelectedShowName();
        saveSelectedShowName(showName);
        println("\n---- Show: " + showName + " ----");

        show = ShowRegistry.getShow(this, showName);
//        SLShow.mapping = SLSculptureControllerMapping.loadFromDisk(showName, ((SLShow)show).controllerInventory);
        LXModel model = show.buildModel();
        printModelStats(model);

        new SLStudioLX(this, model, true) {

            @Override
            protected void initialize(SLStudioLX lx, SLStudioLX.UI ui) {
                SLStudio.this.lx = lx;
                super.initialize(lx, ui);

                SLStudio.this.dispatcher = Dispatcher.getInstance(lx);

                Envelop envelop = Envelop.getInstance(lx);
                lx.engine.registerComponent("envelop", envelop);
                lx.engine.addLoopTask(envelop);

                try {
                    lx.engine.osc.receiver(ENVELOP_OSC_PORT).addListener(new EnvelopOscListener(lx, envelop));
                } catch (SocketException sx) {
                    throw new RuntimeException(sx);
                }

                show.setupLx(lx);

                outputControl = new OutputControl(lx);
                lx.engine.registerComponent("outputControl", outputControl);
                mappingPixlites = setupPixlites();

                SLStudio.this.apc40Listener = new APC40Listener(lx);
                new FoxListener(lx);

                // SLStudio.this.performanceManager = new PerformanceManager(lx);
                // lx.engine.registerComponent("performanceManager", performanceManager);

                blobTracker = BlobTracker.getInstance(lx);

                networkSyncManager = new NetworkSyncManager(lx);
                lx.engine.registerComponent("networkSyncManager", networkSyncManager);
                lx.engine.addLoopTask(networkSyncManager::update);

                patternOscRouter = new PatternOscRouter(lx);
                lx.engine.registerComponent("patternOscRouter", patternOscRouter);
                // Exact per-pattern routes must be registered before the channel tool:
                // the tool claims even misses, so it would shadow the router otherwise.
                lx.engine.osc.addPatternControlListener(patternOscRouter);

                lightCodeChannelTool = new LightCodeChannelTool(lx);
                lx.engine.registerComponent("lightCode", lightCodeChannelTool);
                lx.engine.osc.addPatternControlListener(lightCodeChannelTool);

                ui.theme.setPrimaryColor(0xff008ba0);
                ui.theme.setSecondaryColor(0xff00a08b);
                ui.theme.setAttentionColor(0xffa00044);
                ui.theme.setFocusColor(0xff0094aa);
                ui.theme.setControlBorderColor(0xff292929);
                ui.theme.setDeviceFocusedBackgroundColor(0xff3E585A);

                cueManager = CueManager.attach(lx);
                ui.addSaveHook(cueManager);
            }

            @Override
            protected void onUIReady(SLStudioLX lx, SLStudioLX.UI ui) {
                ui.leftPane.audio.setVisible(true);
                ui.preview.setCenter(lx.model.cx, lx.model.cy, lx.model.cz);
                ui.preview.setPhi(0).setMinRadius(0 * FEET).setMaxRadius(150 * FEET).setRadius(25 * FEET);
                new UIFramerateControl(ui, lx, 0, 0, ui.leftPane.global.getContentWidth()).addToContainer(ui.leftPane.global, 1);
                new UISpeed(ui, lx, 0, 0, ui.leftPane.global.getContentWidth()).addToContainer(ui.leftPane.global, 2);

                show.setupUi(lx, ui);

                if (show instanceof HasWorkspace) {
                    HasWorkspace hwShow = (HasWorkspace) show;
                    new UIWorkspace(ui, lx, hwShow.getWorkspace(), 0, 0, ui.leftPane.global.getContentWidth())
                        .addToContainer(ui.leftPane.global);
                }
                if (show instanceof MarkerSource) {
                    ui.markerPainter.addSource((MarkerSource) show);
                }

                lx.engine.midi.whenReady(new Runnable() {
                    @Override
                    public void run() {
                        NotationXLListener.bindMidi(lx, ui);
                    }
                });

                cueManager.loadFromCueFile();
            }
        };

        lx.engine.isChannelMultithreaded.setValue(true);
        lx.engine.isNetworkMultithreaded.setValue(true);

        /* don't mess with enabled if the mute file isn't there; output.enabled is
             set to the value stored in the project file */
        if (new File(MUTE_FILE_NAME).exists()) {
            lx.engine.output.enabled.setValue(false);
        }

        long setupFinish = System.nanoTime();
        println("Initialization time: " + ((setupFinish - setupStart) / 1000000) + "ms");
        System.out.println("SLStudio: setup() finished");
    }

    void printModelStats(LXModel model) {
        println("# of points: " + model.points.length);
        println("model.xMin: " + model.xMin);
        println("model.xMax: " + model.xMax);
        println("model.xRange: " + model.xRange);
        println("model.yMin: " + model.yMin);
        println("model.yMax: " + model.yMax);
        println("model.yRange: " + model.yRange);
        println("model.zMin: " + model.zMin);
        println("model.zMax: " + model.zMax);
        println("model.zRange: " + model.zRange + "\n");
    }

    int frameLogCounter = 0;
@Override
public void draw() {
    FreezeDetector.pulse();
    DrawHelper.runAll();

    if (startupWindowPosition != null && surface != null) {
        surface.setLocation(startupWindowPosition.x, startupWindowPosition.y);
        startupWindowPosition = null;
    }

    background(0);
    fill(255);
    ellipse(width/2, height/2, 100, 100);
}

    @Override
    public void setWarning(String key, String message) {
        if (message != null && !message.isEmpty()) {
            if (!message.equals(warnings.get(key))) {
//                System.err.println("WARNING: " + key + ": " + message);
            }
            warnings.put(key, message);
        } else {
            warnings.remove(key);
        }
        if (lx != null && lx.ui != null) {
            lx.ui.updateWarningText(warnings);
        }
    }

    public void restart() {
        saveStrings(SLStudio.RESTART_FILE_NAME, new String[0]);
        exit();
    }

    private MappingPixlite[] setupPixlites() {
        return new MappingPixlite[0]; // todo
    }

    public final static int CHAN_WIDTH = 200;
    public final static int CHAN_HEIGHT = 650;
    public final static int CHAN_Y = 20;
    public final static int PAD = 5;

    public static class Font {
        public final String filename;
        public final int size;
        public final int lineHeight;
        private static PFont font = null;

        public Font(String filename, int size, int lineHeight) {
            this.filename = filename;
            this.size = size;
            this.lineHeight = lineHeight;
        }

        public PFont getFont() {
            if (font == null) {
                font = applet.loadFont(filename);
            }
            return font;
        }
    }
}
