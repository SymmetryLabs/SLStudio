package com.symmetrylabs.slstudio.pattern;

import com.symmetrylabs.slstudio.model.SLModel;
import com.symmetrylabs.slstudio.palettes.ColorPalette;
import com.symmetrylabs.slstudio.palettes.PaletteLibrary;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

import static processing.core.PConstants.TWO_PI;

public class TidalInterference extends SLPattern<SLModel> {

  private final PaletteLibrary paletteLibrary = PaletteLibrary.getInstance();

  // Palette selection
  private final DiscreteParameter palette =
      new DiscreteParameter("palette", paletteLibrary.getNames());

  // Wave controls
  private final CompoundParameter speedL =
      new CompoundParameter("spdL", 12, -100, 100); // units ~ dist/sec
  private final CompoundParameter speedR =
      new CompoundParameter("spdR", 10, -100, 100);
  private final CompoundParameter widthL =
      new CompoundParameter("wL", model.rRange / 2f, 1, 2 * model.rRange);
  private final CompoundParameter widthR =
      new CompoundParameter("wR", model.rRange / 2f, 1, 2 * model.rRange);

  // Interference mix: 0 = pure sum, 1 = strong moiré (phase difference)
  private final CompoundParameter moireMix =
      new CompoundParameter("moire", 0.6, 0, 1);

  // Dissolve factor to slowly relax pattern back to calm after collisions
  private final CompoundParameter dissolve =
      new CompoundParameter("dissolve", 0.02, 0, 0.2);

  // Collision pulse
  private final CompoundParameter pulseMs =
      new CompoundParameter("pulseMs", 280, 50, 1500);
  private final CompoundParameter pulseBoost =
      new CompoundParameter("pBoost", 0.65, 0, 1);

  // Manual pulse trigger
  private final BooleanParameter trigger =
      new BooleanParameter("trigger", false).setMode(BooleanParameter.Mode.MOMENTARY);

  // Internal state
  private float tL = 0; // phase-time integrators
  private float tR = 0;

  private float pulseTimer = 0;
  private boolean pulseArmed = true;

  // A slow evolving bias that helps the pattern breathe between events
  private float calmBias = 0;

  public TidalInterference(LX lx) {
    super(lx);

    addParameter(palette);

    addParameter(speedL);
    addParameter(speedR);
    addParameter(widthL);
    addParameter(widthR);

    addParameter(moireMix);
    addParameter(dissolve);

    addParameter(pulseMs);
    addParameter(pulseBoost);
    addParameter(trigger);
  }

  @Override
  public void run(double elapsedMs) {
    final float dt = (float) elapsedMs / 1000f;

    // Update wave time (phase accumulators)
    tL += speedL.getValuef() * dt;
    tR += speedR.getValuef() * dt;

    // Model extents: set opposing origins along +X/-X edges
    final float halfX = model.xRange * 0.5f;
    final float halfY = model.yRange * 0.5f;
    final float halfZ = model.zRange * 0.5f;

    // Left wave origin (min X edge), centered on Y/Z
    final float oxL = model.cx - halfX;
    final float oyL = model.cy;
    final float ozL = model.cz;

    // Right wave origin (max X edge), centered on Y/Z
    final float oxR = model.cx + halfX;
    final float oyR = model.cy;
    final float ozR = model.cz;

    // Wavenumbers set from widths
    final float kL = TWO_PI / Math.max(1e-6f, widthL.getValuef());
    final float kR = TWO_PI / Math.max(1e-6f, widthR.getValuef());

    // Collision detection at model center: crests meet if both cos ~ 1
    final float cDistL = dist(model.cx, model.cy, model.cz, oxL, oyL, ozL);
    final float cDistR = dist(model.cx, model.cy, model.cz, oxR, oyR, ozR);
    final float phaseLCenter = kL * cDistL - tL;
    final float phaseRCenter = kR * cDistR - tR;
    final float crestLC = (float) Math.cos(phaseLCenter);
    final float crestRC = (float) Math.cos(phaseRCenter);
    final boolean collisionNow = (crestLC > 0.985f && crestRC > 0.985f);

    // Pulses disabled: ignore trigger/collision
    final float pulseDurSec = Math.max(0.001f, pulseMs.getValuef() / 1000f);
    trigger.setValue(false);
    pulseTimer = 0f;
    pulseArmed = false;

    // Calm bias slowly drifts down; replenished subtly by collisions
    calmBias = lerp(calmBias, 0, dissolve.getValuef());
    if (false && pulseTimer > 0) {
      calmBias = Math.min(1f, calmBias + 0.02f);
    }

    // Get palette
    final ColorPalette gradient = paletteLibrary.get(palette.getOption());

    // Render per-point
    final float mmix = moireMix.getValuef();
    final float pBoost = pulseBoost.getValuef();
    final float pulsePhase = (pulseTimer > 0) ? (pulseTimer / pulseDurSec) : 0f;

    for (LXVector v : getVectors()) {
      // Distances to each origin (spherical wavefronts)
      final float dL = dist(v.x, v.y, v.z, oxL, oyL, ozL);
      final float dR = dist(v.x, v.y, v.z, oxR, oyR, ozR);

      // Phases
      final float pL = kL * dL - tL;
      final float pR = kR * dR - tR;

      // Base waves
      final float wL = (float) Math.cos(pL);
      final float wR = (float) Math.cos(pR);

      // Interference constructions
      final float sum = 0.5f * (wL + wR);              // simple sum of cos
      final float diff = (float) Math.cos(pL - pR);    // moiré from phase difference

      // Mix the two to create rich interference
      float m = (1 - mmix) * sum + mmix * diff;

      // Map to 0..1 for palette lookup
      float baseT = 0.5f + 0.5f * m;

      // Add calm bias (breathing after big collisions)
      baseT = clamp(baseT + 0.15f * calmBias, 0f, 1f);

      // Sample palette for oceanic field
      int color = gradient.getColor(baseT);
      // Preserve base brightness for non-dimming guarantee during pulse
      float baseB = LXColor.b(color);

      // Collision highlight disabled with pulses
      if (false && pulseTimer > 0) {
        // A soft radial weight that favors center interference region
        float centerWeight = softCenterWeight(v, model.cx, model.cy, model.cz, halfX, halfY, halfZ);
        float pulseShape = smoothstep(0f, 0.2f, pulsePhase) * smoothstep(1f, 0.8f, pulsePhase); // up then down
        float amount = pBoost * centerWeight * pulseShape;

        // Mix toward bright cool highlight (turquoise-white)
        int highlight = LXColor.rgb(210, 255, 255);
        color = LXColor.lerp(color, highlight, amount);

        // Push brightness
        int a = LXColor.alpha(color);
        float h = LXColor.h(color);
        float s = LXColor.s(color);
        float b = LXColor.b(color);
        // Never allow pulse to dim below the base brightness
        b = Math.max(baseB, clamp(b + 100 * amount, 0, 100));
        color = LXColor.hsba(h, s, b, a);
      }

      colors[v.index] = color;
    }

    // Step down pulse timer
    if (false && pulseTimer > 0) {
      pulseTimer -= dt;
      if (pulseTimer < 0) pulseTimer = 0;
    }
  }

  // ------------------------------------------
  // Utilities
  // ------------------------------------------

  private static float dist(float x1, float y1, float z1, float x2, float y2, float z2) {
    float dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
    return (float) Math.sqrt(dx*dx + dy*dy + dz*dz);
  }

  private static float clamp(float x, float lo, float hi) {
    return (x < lo) ? lo : (x > hi) ? hi : x;
  }

  private static float lerp(float a, float b, float t) {
    return a + t * (b - a);
  }

  // weight near center to emphasize collision region
  private static float softCenterWeight(LXVector v, float cx, float cy, float cz,
                                        float hx, float hy, float hz) {
    // Normalize distances from center [0..1] on each axis
    float nx = 1f - clamp(Math.abs(v.x - cx) / hx, 0f, 1f);
    float ny = 1f - clamp(Math.abs(v.y - cy) / hy, 0f, 1f);
    float nz = 1f - clamp(Math.abs(v.z - cz) / hz, 0f, 1f);
    // Favor X (collision axis), but keep some Y/Z presence
    float w = 0.6f * nx + 0.25f * ny + 0.15f * nz;
    return clamp(w, 0f, 1f);
  }

  // Smoothstep helpers
  private static float smoothstep(float edge0, float edge1, float x) {
    float t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f);
    return t * t * (3f - 2f * t);
  }
}
