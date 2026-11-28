package heronarts.lx;

import java.util.Arrays;

public class ModelLongBuffer implements Buffer {
    private final LX lx;
    private long[] array;
    private int lastModelVersion = -1;

    public ModelLongBuffer(LX lx) {
        this.lx = lx;
        this.array = new long[(lx.model != null) ? lx.model.size : 0];
        this.lastModelVersion = lx.modelVersion;
    }

    public long[] getArray() {
        int mv = lx.modelVersion;
        int targetSize = (lx.model != null) ? lx.model.size : 0;
        if (this.lastModelVersion != mv || this.array.length != targetSize) {
            if (this.array.length != targetSize) {
                this.array = new long[targetSize];
            } else {
                Arrays.fill(this.array, 0L);
            }
            this.lastModelVersion = mv;
        }
        return this.array;
    }
}
