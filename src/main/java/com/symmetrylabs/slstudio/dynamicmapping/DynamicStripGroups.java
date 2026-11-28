package com.symmetrylabs.slstudio.dynamicmapping;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Instance-based per-show strip group membership store. JSON-compatible with the
 * existing static StripGroups file format ({ "membership": boolean[][] }).
 */
public class DynamicStripGroups {

    public final int numGroups;
    private final File groupsFile;

    /** membership[stripIndex][group] */
    private boolean[][] membership;

    public static class StripGroupsFile {
        public boolean[][] membership;
    }

    public DynamicStripGroups(int numGroups, File groupsFile) {
        this.numGroups = numGroups;
        this.groupsFile = groupsFile;
        this.membership = new boolean[0][numGroups];
    }

    /** Ensure the table can hold at least stripCount rows (grows, never shrinks). */
    public synchronized void ensureSize(int stripCount) {
        if (membership.length >= stripCount) return;
        boolean[][] grown = new boolean[stripCount][numGroups];
        for (int i = 0; i < membership.length; i++) {
            System.arraycopy(membership[i], 0, grown[i], 0, numGroups);
        }
        membership = grown;
    }

    public synchronized boolean isInGroup(int stripIndex, int group) {
        if (stripIndex < 0 || stripIndex >= membership.length) return false;
        if (group < 0 || group >= numGroups) return false;
        return membership[stripIndex][group];
    }

    public synchronized void setInGroup(int stripIndex, int group, boolean in) {
        if (group < 0 || group >= numGroups) return;
        ensureSize(stripIndex + 1);
        membership[stripIndex][group] = in;
    }

    /** Inserts a blank row at atIndex, shifting later rows down by one. */
    public synchronized void insertStripRow(int atIndex) {
        boolean[][] shifted = new boolean[membership.length + 1][numGroups];
        for (int i = 0; i < shifted.length; i++) {
            if (i < atIndex) {
                System.arraycopy(membership[i], 0, shifted[i], 0, numGroups);
            } else if (i > atIndex) {
                System.arraycopy(membership[i - 1], 0, shifted[i], 0, numGroups);
            }
            // row at atIndex stays blank
        }
        membership = shifted;
    }

    /** Removes the row at atIndex, shifting later rows up by one. */
    public synchronized void removeStripRow(int atIndex) {
        removeStripRange(atIndex, 1);
    }

    /** Removes a contiguous range of rows. */
    public synchronized void removeStripRange(int startIndex, int count) {
        if (count <= 0 || startIndex >= membership.length) return;
        int clampedCount = Math.min(count, membership.length - Math.max(0, startIndex));
        int newLen = membership.length - clampedCount;
        boolean[][] shifted = new boolean[Math.max(0, newLen)][numGroups];
        for (int i = 0; i < shifted.length; i++) {
            int src = (i < startIndex) ? i : i + clampedCount;
            if (src < membership.length) {
                System.arraycopy(membership[src], 0, shifted[i], 0, numGroups);
            }
        }
        membership = shifted;
    }

    public synchronized boolean isInAnyGroup(int stripIndex) {
        if (stripIndex < 0 || stripIndex >= membership.length) return false;
        for (int g = 0; g < numGroups; g++) {
            if (membership[stripIndex][g]) return true;
        }
        return false;
    }

    public synchronized int stripCount() {
        return membership.length;
    }

    public synchronized void saveToDisk() {
        if (groupsFile == null) return;
        StripGroupsFile file = new StripGroupsFile();
        file.membership = membership;
        if (groupsFile.getParentFile() != null) groupsFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(groupsFile)) {
            new Gson().toJson(file, writer);
        } catch (IOException e) {
            System.err.println("DynamicStripGroups: failed to save groups");
            e.printStackTrace();
        }
    }

    public synchronized void loadFromDisk() {
        if (groupsFile == null || !groupsFile.exists()) {
            return;
        }
        try (FileReader reader = new FileReader(groupsFile)) {
            StripGroupsFile file = new Gson().fromJson(reader, StripGroupsFile.class);
            if (file != null && file.membership != null) {
                boolean[][] loaded = new boolean[file.membership.length][numGroups];
                for (int i = 0; i < file.membership.length; i++) {
                    boolean[] src = file.membership[i];
                    if (src != null) {
                        System.arraycopy(src, 0, loaded[i], 0, Math.min(src.length, numGroups));
                    }
                }
                membership = loaded;
            }
        } catch (Exception e) {
            System.err.println("DynamicStripGroups: failed to load groups");
            e.printStackTrace();
        }
    }
}
