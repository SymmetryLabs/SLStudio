package com.symmetrylabs.shows.gospel;

import com.symmetrylabs.slstudio.effect.SLEffect;
import heronarts.lx.LX;
import heronarts.lx.model.LXPoint;
import heronarts.lx.ModelBuffer;
import heronarts.lx.blend.NormalBlend;
import heronarts.lx.blend.ScreenBlend;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.BooleanParameter;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.model.SLModel;
import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.shows.gospel.GospelModel;




public class StairsMask extends SLEffect<GospelModel> {
  public final String className = "stairs";

  private final LX lx;

  public final BooleanParameter exclude = new BooleanParameter("exclude", false);

  public StairsMask(LX lx) {
    super(lx);
    this.lx = lx;

    addParameter(exclude);
  }

  public void run(double deltaMs, double amount) {
    if (model == null) return;
    for (Strip strip : model.strips) {

      boolean in = strip.modelId.contains(className);

      if ((!in && !exclude.isOn()) || (in && exclude.isOn())) {
        for (LXPoint p : strip.points) {
          colors[p.index] = 0;
        }
      }
    }
  }
}


// public class BarMask extends LXEffect {
//   public final String className = "bar";

//   private final LX lx;

//   public BarMask(LX lx) {
//     super(lx);
//     this.lx = lx;
//   }

//   public void run(double deltaMs, double amount) {
//     for (Strip strip : ((SLModel)model).strips) {
//       if (!strip.classes.contains(className)) {
//         for (LXPoint p : strip.points) {
//           colors[p.index] = 0;
//         }
//       }
//     }
//   }
// }