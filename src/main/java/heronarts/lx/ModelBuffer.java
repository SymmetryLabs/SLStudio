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


public class ModelBuffer implements Buffer, LXBuffer {

    private final LX lx;
    private int[] array;
    private int lastModelVersion = -1;

    public ModelBuffer(LX lx) {
        this.lx = lx;
        this.array = new int[(lx.model != null) ? lx.model.size : 0];
        this.lastModelVersion = lx.modelVersion;
    }

    public int[] getArray() {
        int mv = lx.modelVersion;
        int targetSize = (lx.model != null) ? lx.model.size : 0;
        if (this.lastModelVersion != mv || this.array.length != targetSize) {
            if (this.array.length != targetSize) {
                this.array = new int[targetSize];
            } else {
                java.util.Arrays.fill(this.array, 0);
            }
            this.lastModelVersion = mv;
        }
        return this.array;
    }

}
