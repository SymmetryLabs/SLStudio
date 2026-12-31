package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;

/**
 * Whole colour palettes flowing along the alley. Set picks the palette, and a
 * change of Set melts from the old palette into the new one over Fade seconds.
 *
 * Strings take their colour from the opposite side of the palette, so they
 * stand out from the bars next to them.
 */
public class PaletteFlow extends SLPattern<StripsModel<Strip>> {

    private static final String[] NAMES = {
        "Lagoon", "Moon", "Holy warm", "Holy icy", "Meadow", "Midwinter", "Neon", "Dusk", "Night", "Sunrise", "Reef"
    };
    /** Holy, Midwinter and Neon are the colours of those songs in the Xmas show. */
    private static final int[][] SETS = {
        {0x0050FF, 0x00B8D0, 0x20E08A, 0xFFD040, 0x00C8A0},   // Lagoon: aquatic, with a touch of gold
        {0x1848FF, 0x58B8FF, 0xFFE0A0, 0x30D8D0},             // Moon: blues with pale gold moonlight
        {0xF0B830, 0xF0609C, 0xF09858, 0xFFB8D0},             // O Holy Night: gold, pink, peach
        {0x0D5FE0, 0x11C5E9, 0x8112E0, 0x90E0E8},             // O Holy Night climax: icy
        {0x20C868, 0xF0E040, 0x00A8A0, 0xFFB040},             // Meadow: greens and golds
        {0x30A8E0, 0xB140CA, 0x30D8A8, 0x4D50E0, 0x30D070},   // Bleak Midwinter
        {0x80E010, 0xFFA006, 0x10C8D8, 0x9A13EF, 0xF0106D},   // Shchedryk neon
        {0x2038E0, 0x8030E0, 0xFF5088, 0xFFC040, 0x40A0FF},   // Dusk: blue to gold
        {0x0828D0, 0x0060E0, 0x1010B0, 0x0088B0},             // Night: deep blues, for gold drops to sit on
        {0xFFC830, 0xFF8040, 0xFFE890, 0x40C8FF, 0x3070FF},   // Sunrise: gold opening out of blue
        {0x0068F0, 0x00C0D0, 0xFFD040, 0xFF8868, 0x7040E0},   // Reef: blue and turquoise with gold and coral
    };
    private static final int LUT = 96;

    private final CompoundParameter set = new CompoundParameter("Set", 0, 0, SETS.length - 1)
        .setDescription("Palette: Lagoon, Moon, Holy warm, Holy icy, Meadow, Midwinter, Neon, Dusk, Night, Sunrise, Reef");
    private final CompoundParameter fade = new CompoundParameter("Fade", 3, 0.1, 20)
        .setDescription("Seconds to melt into a new palette");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.4, 0, 1)
        .setDescription("How fast the colours travel");
    private final CompoundParameter scale = new CompoundParameter("Scale", 0.5, 0, 1)
        .setDescription("How much of the palette shows at once: 0 = one or two colours, 1 = all of it twice");
    private final CompoundParameter swirl = new CompoundParameter("Swirl", 1, 0, 1)
        .setDescription("1 = the two walls flow opposite ways, 0 = the same way");
    private final CompoundParameter depth = new CompoundParameter("Depth", 0.45, 0, 1)
        .setDescription("Difference between bright crests and troughs");
    private final CompoundParameter strings = new CompoundParameter("Strings", 0.6, 0, 1)
        .setDescription("Level of the south string lights");
    private final CompoundParameter maumee = new CompoundParameter("Maumee", 0, 0, 1)
        .setDescription("Level of the Maumee strings, scattered points of light. For moments only");

    private final float[][] from = new float[LUT][3], to = new float[LUT][3], now = new float[LUT][3];
    private FlowKit kit;
    private int current = -1;
    private float melt = 1;
    private double phase = 0, time = 0;

    public PaletteFlow(LX lx) {
        super(lx);
        addParameter(set);
        addParameter(fade);
        addParameter(speed);
        addParameter(scale);
        addParameter(swirl);
        addParameter(depth);
        addParameter(strings);
        addParameter(maumee);
    }

    /**
     * Fills a ring of colours. Strong neighbours blend the short way round the colour wheel, so they never go grey.
     * Next to a pale colour they blend directly, so blue into pale gold passes through white and not through green.
     */
    private static void fill(int[] pal, float[][] out) {
        for (int i = 0; i < LUT; i++) {
            float at = (float) i / LUT * pal.length;
            int a = pal[(int) at], b = pal[((int) at + 1) % pal.length];
            float k = FlowKit.smooth(at - (int) at);
            float gap = ((LXColor.h(b) - LXColor.h(a) + 540) % 360) - 180;
            int c = FlowKit.color(LXColor.h(a) + gap * k,
                FlowKit.lerp(LXColor.s(a), LXColor.s(b), k) / 100, FlowKit.lerp(LXColor.b(a), LXColor.b(b), k) / 100);
            if (Math.min(LXColor.s(a), LXColor.s(b)) < 50) c = LXColor.lerp(a | 0xff000000, b | 0xff000000, k);
            out[i][0] = (c >> 16) & 0xff;
            out[i][1] = (c >> 8) & 0xff;
            out[i][2] = c & 0xff;
        }
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        phase += dt * FlowKit.lerp(0.01f, 0.35f, speed.getValuef());

        int want = Math.max(0, Math.min(SETS.length - 1, Math.round(set.getValuef())));
        if (want != current) {
            fill(SETS[want], to);
            melt = current < 0 ? 1 : 0;
            for (int i = 0; i < LUT; i++) System.arraycopy(now[i], 0, from[i], 0, 3);
            current = want;
        }
        melt = Math.min(1, melt + dt / fade.getValuef());
        float m = FlowKit.smooth(melt);
        for (int i = 0; i < LUT; i++) {
            for (int j = 0; j < 3; j++) now[i][j] = FlowKit.lerp(from[i][j], to[i][j], m);
        }

        float shown = FlowKit.lerp(0.25f, 2f, scale.getValuef()), swirlV = swirl.getValuef();
        float depthV = depth.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            if (p.spot || p.unused) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            float way = p.side > 0.5f ? 1 - 2 * swirlV : 1;   // the east wall can run the other way
            float bend = 0.25f * (FlowKit.noise(p.s * 4, time * 0.15 + p.side * 3) - 0.5f);
            double at = p.s * shown + bend - way * phase + (p.string ? 0.5 : 0) + p.side * 0.08;
            float x = (float) (at - Math.floor(at)) * LUT;
            int i = (int) x % LUT, n = (i + 1) % LUT;
            float k = x - (int) x;

            float crest = 0.5f + 0.5f * (float) Math.sin(2 * Math.PI * (p.s * 3.2 - way * phase * 2.2 + bend * 2 + p.side * 0.2));
            float ripple = FlowKit.noise(p.s * 40 - way * phase * 40, time * 0.5 + p.side * 7);
            float light = 1 - depthV * (1 - FlowKit.clamp(0.75f * crest + 0.45f * ripple));
            if (p.string) light *= p.s > 0.52f ? maumee.getValuef() * TwoRivers.scatter(p.index, time * 0.6) : stringsV;
            int r = (int) (FlowKit.lerp(now[i][0], now[n][0], k) * light);
            int g = (int) (FlowKit.lerp(now[i][1], now[n][1], k) * light);
            int b = (int) (FlowKit.lerp(now[i][2], now[n][2], k) * light);
            colors[p.index] = LXColor.rgb(r, g, b);
        }
    }

    @Override
    public String getCaption() {
        return current < 0 ? null : "PaletteFlow  |  " + NAMES[current];
    }
}
