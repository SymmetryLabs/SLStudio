package com.symmetrylabs.shows.pilots;

import com.symmetrylabs.slstudio.model.SLModel;
import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

public class OneBigAngledPlane extends SLPattern<SLModel> {
    public static final String GROUP_NAME = PilotsShow.SHOW_NAME;

    private final ModelParameter thickParam = ModelParameter.absolute("thick", 12, 0, Math.max(1f, model.rMax));
    private final CompoundParameter normalXParam = new CompoundParameter("x", 0.9, -1, 1);
    private final CompoundParameter normalYParam = new CompoundParameter("y", 0.3, -1, 1);
    private final CompoundParameter normalZParam = new CompoundParameter("z", 0.315, -1, 1);
    private final ModelParameter cXParam = ModelParameter.relative("cx", .5, model.xMin, model.xMax);
    private final ModelParameter cYParam = ModelParameter.relative("cy", .5, model.yMin, model.yMax);
    private final ModelParameter cZParam = ModelParameter.relative("cz", .5, model.zMin, model.zMax);

    public OneBigAngledPlane(LX lx) {
        super(lx);

        addParameter(thickParam);
        addParameter(normalXParam);
        addParameter(normalYParam);
        addParameter(normalZParam);
        addParameter(cXParam);
        addParameter(cYParam);
        addParameter(cZParam);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        super.onModelGeometryChanged(model);
        cXParam.remap(model.xMin, model.xMax);
        cYParam.remap(model.yMin, model.yMax);
        cZParam.remap(model.zMin, model.zMax);
        thickParam.remap(0, Math.max(1f, model.rMax));
    }

    @Override
    public void run(double deltaMs) {
        for (int i = 0; i < colors.length; i++) {
            colors[i] = 0;
        }

        LXVector normal = new LXVector(normalXParam.getValuef(), normalYParam.getValuef(), normalZParam.getValuef());
        normal.normalize();

        float halfThick = thickParam.getValuef() / 2f;
        LXVector negCenter = new LXVector(-cXParam.getValuef(), -cYParam.getValuef(), -cZParam.getValuef());

        for (LXVector v : getVectors()) {
            float proj = normal.dot(v.copy().add(negCenter));
            if (Math.abs(proj) < halfThick) {
                colors[v.index] = LXColor.WHITE;
            }
        }
    }
}
