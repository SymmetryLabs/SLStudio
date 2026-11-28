package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.slstudio.output.ArtNetDatagramUtil;
import com.symmetrylabs.slstudio.output.ArtNetDmxDatagram;
import heronarts.lx.LX;
import heronarts.lx.PolyBuffer;
import heronarts.lx.model.LXPoint;
import heronarts.lx.output.LXOutput;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Live-rebuildable multi-controller ArtNet output. All universes of all controllers
 * share one DatagramSocket. The immutable OutputSnapshot is swapped atomically so
 * the network thread never sees a partially-built output state.
 */
public class DynamicArtNetOutput extends LXOutput {

    /** Packet sender abstraction so unit tests can capture packets in-memory. */
    public interface PacketSender {
        void send(DatagramPacket packet) throws IOException;
    }

    private final LX lx;
    private DatagramSocket socket;
    private volatile PacketSender packetSender;
    private volatile OutputSnapshot snapshot = new OutputSnapshot(new ArrayList<>());

    public DynamicArtNetOutput(LX lx) {
        this(lx, null);
    }

    public DynamicArtNetOutput(LX lx, PacketSender packetSender) {
        super(lx, "DynamicArtNet");
        this.lx = lx;
        try {
            this.socket = new DatagramSocket();
            this.socket.setBroadcast(false);
        } catch (SocketException e) {
            throw new RuntimeException("DynamicArtNetOutput: failed to create socket", e);
        }
        if (packetSender != null) {
            this.packetSender = packetSender;
        } else {
            final DatagramSocket sock = this.socket;
            this.packetSender = sock::send;
        }
    }

    public void setPacketSender(PacketSender sender) {
        this.packetSender = sender;
    }

    public OutputSnapshot getSnapshot() {
        return snapshot;
    }

    public static class UniversePacket {
        public final String universeId;
        /** Logical (UI) universe number. */
        public final int universeNumber;
        /** Actual Art-Net wire universe = max(0, universeNumber + controller.universeWireOffset). */
        public final int wireUniverse;
        public final boolean enabled;
        public final boolean rgbw;
        public final ArtNetDmxDatagram datagram;
        public final int pixelCount;
        /** true if strip pixels had to be dropped because auto-span could not claim more universes. */
        public final boolean overflowTruncated;
        public final List<LXPoint> points;

        public UniversePacket(String universeId, int universeNumber, boolean enabled, boolean rgbw,
                              ArtNetDmxDatagram datagram, int pixelCount, boolean overflowTruncated, List<LXPoint> points) {
            this(universeId, universeNumber, universeNumber, enabled, rgbw, datagram, pixelCount, overflowTruncated, points);
        }

        public UniversePacket(String universeId, int universeNumber, int wireUniverse, boolean enabled, boolean rgbw,
                              ArtNetDmxDatagram datagram, int pixelCount, boolean overflowTruncated, List<LXPoint> points) {
            this.universeId = universeId;
            this.universeNumber = universeNumber;
            this.wireUniverse = wireUniverse;
            this.enabled = enabled;
            this.rgbw = rgbw;
            this.datagram = datagram;
            this.pixelCount = pixelCount;
            this.overflowTruncated = overflowTruncated;
            this.points = points;
        }
    }

    public static class ControllerRuntime {
        public final String controllerId;
        public final String name;
        public final String ip;
        public final boolean enabled;
        public final int packetGapMicros;
        public final boolean sendArtSync;
        public final InetAddress resolvedAddress;
        public final List<UniversePacket> packets;

        public ControllerRuntime(String controllerId, String name, String ip, boolean enabled,
                                 int packetGapMicros, boolean sendArtSync,
                                 InetAddress resolvedAddress, List<UniversePacket> packets) {
            this.controllerId = controllerId;
            this.name = name;
            this.ip = ip;
            this.enabled = enabled;
            this.packetGapMicros = packetGapMicros;
            this.sendArtSync = sendArtSync;
            this.resolvedAddress = resolvedAddress;
            this.packets = packets;
        }
    }

    public static class OutputSnapshot {
        public final List<ControllerRuntime> controllers;
        public final Map<String, UniversePacket> packetsByUniverseId = new HashMap<>();
        public final List<UniversePacket> allPackets = new ArrayList<>();

        public OutputSnapshot(List<ControllerRuntime> controllers) {
            this.controllers = controllers;
            for (ControllerRuntime ctrl : controllers) {
                for (UniversePacket pkt : ctrl.packets) {
                    packetsByUniverseId.put(pkt.universeId, pkt);
                    allPackets.add(pkt);
                }
            }
        }

        public UniversePacket getPacket(String universeId) {
            return packetsByUniverseId.get(universeId);
        }
    }

    /** Builds a fresh immutable snapshot from the model's config snapshot and swaps it in. */
    public void rebuildFromModel(DynamicStripsModel model) {
        DynamicMappingConfig config = model.configSnapshot;
        List<ControllerRuntime> controllers = new ArrayList<>();

        for (int ci = 0; ci < config.controllers.size(); ci++) {
            DynamicMappingConfig.ControllerConfig ctrl = config.controllers.get(ci);

            // Collect explicitly claimed universe numbers on this controller
            Set<Integer> claimed = new HashSet<>();
            for (DynamicMappingConfig.ChannelConfig ch : ctrl.channels) {
                for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                    claimed.add(u.universeNumber);
                }
            }

            InetAddress resolved = null;
            try {
                resolved = InetAddress.getByName(ctrl.ip);
            } catch (UnknownHostException e) {
                System.err.println("DynamicArtNetOutput: cannot resolve " + ctrl.ip);
            }

            List<UniversePacket> packets = new ArrayList<>();

            int flatUniverse = 0;
            for (int fci = 0; fci < config.controllers.size(); fci++) {
                DynamicMappingConfig.ControllerConfig fc = config.controllers.get(fci);
                for (DynamicMappingConfig.ChannelConfig fch : fc.channels) {
                    for (DynamicMappingConfig.UniverseConfig fu : fch.universes) {
                        if (fci == ci) {
                            packets.addAll(buildUniversePackets(model, ctrl, fu, claimed, flatUniverse));
                        }
                        flatUniverse++;
                    }
                }
            }

            controllers.add(new ControllerRuntime(ctrl.id, ctrl.name, ctrl.ip, ctrl.enabled,
                ctrl.packetGapMicros, ctrl.sendArtSync, resolved, packets));
        }

        this.snapshot = new OutputSnapshot(controllers);
    }

    private List<UniversePacket> buildUniversePackets(DynamicStripsModel model,
                                                      DynamicMappingConfig.ControllerConfig ctrl,
                                                      DynamicMappingConfig.UniverseConfig u,
                                                      Set<Integer> claimed,
                                                      int flatUniverseIndex) {
        List<UniversePacket> out = new ArrayList<>();
        boolean effectiveEnabled = ctrl.enabled && channelEnabled(model, u) && u.enabled;

        DynamicStripsModel.UniverseEntry entry = model.getUniverseEntry(flatUniverseIndex);
        List<LXPoint> points = entry != null ? entry.points : new ArrayList<>();

        // Per-pixel grb flags and blackout sentinels, in strip output order
        int totalPixels = points.size();
        int[] indices = new int[totalPixels];
        boolean[] grbFlags = new boolean[totalPixels];
        int pos = 0;
        if (entry != null) {
            for (DynamicStripsModel.StripEntry se : entry.strips) {
                boolean blackout = se.ref.strip.blackout;
                boolean grb = se.ref.strip.grb;
                for (LXPoint p : se.strip.getPoints()) {
                    indices[pos] = blackout ? -1 : p.index;
                    grbFlags[pos] = grb;
                    pos++;
                }
            }
        }

        if (totalPixels == 0) {
            // Record empty entry for stats, no datagram
            out.add(new UniversePacket(u.id, u.universeNumber, effectiveEnabled, u.rgbw,
                null, 0, false, points));
            return out;
        }

        int maxPixels = u.rgbw ? 128 : 170;
        int bytesPerPixel = u.rgbw ? 4 : 3;

        int remaining = totalPixels;
        int offset = 0;
        int chunkIndex = 0;
        boolean truncated = false;
        List<UniversePacket> chunks = new ArrayList<>();
        while (remaining > 0) {
            int chunkLen = Math.min(maxPixels, remaining);
            int logicalUniverse = u.universeNumber + chunkIndex;
            if (chunkIndex > 0) {
                // Auto-span overflow: only allowed if the overflow universe is not explicitly claimed
                if (!u.autoSpan || claimed.contains(logicalUniverse)) {
                    truncated = true;
                    break;
                }
            }
            int wireUniverse = Math.max(0, logicalUniverse + ctrl.universeWireOffset);

            int[] chunkIndices = new int[chunkLen];
            boolean[] chunkGrb = new boolean[chunkLen];
            System.arraycopy(indices, offset, chunkIndices, 0, chunkLen);
            System.arraycopy(grbFlags, offset, chunkGrb, 0, chunkLen);

            int dataLength = ctrl.fullDmxFrame ? 512 : bytesPerPixel * chunkLen;
            ArtNetDmxDatagram dgram = new ArtNetDmxDatagram(lx, ctrl.ip, chunkIndices, dataLength, wireUniverse);
            dgram.setGrbFlags(chunkGrb);
            dgram.setRgbw(u.rgbw);
            dgram.enabled.setValue(effectiveEnabled);

            chunks.add(new UniversePacket(u.id, logicalUniverse, wireUniverse, effectiveEnabled, u.rgbw,
                dgram, chunkLen, false, points));

            remaining -= chunkLen;
            offset += chunkLen;
            chunkIndex++;
        }
        if (truncated && !chunks.isEmpty()) {
            // mark the first chunk as truncated for stats
            UniversePacket first = chunks.get(0);
            chunks.set(0, new UniversePacket(first.universeId, first.universeNumber, first.wireUniverse, first.enabled,
                first.rgbw, first.datagram, first.pixelCount, true, first.points));
        }
        out.addAll(chunks);
        return out;
    }

    private boolean channelEnabled(DynamicStripsModel model, DynamicMappingConfig.UniverseConfig u) {
        for (DynamicMappingConfig.ControllerConfig ctrl : model.configSnapshot.controllers) {
            for (DynamicMappingConfig.ChannelConfig ch : ctrl.channels) {
                for (DynamicMappingConfig.UniverseConfig uu : ch.universes) {
                    if (uu == u || uu.id.equals(u.id)) {
                        return ch.enabled;
                    }
                }
            }
        }
        return true;
    }

    /** Fast mute control: true = sending, false = muted. Toggles ALL chunks of an auto-spanned universe. */
    public void setUniverseEnabled(String universeId, boolean enabled) {
        OutputSnapshot snap = this.snapshot;
        for (UniversePacket pkt : snap.allPackets) {
            if (pkt.universeId.equals(universeId) && pkt.datagram != null) {
                pkt.datagram.enabled.setValue(enabled);
            }
        }
    }

    @Override
    protected void onSend(PolyBuffer src) {
        OutputSnapshot snap = this.snapshot;
        for (ControllerRuntime ctrl : snap.controllers) {
            if (!ctrl.enabled) {
                continue;
            }
            boolean sentAny = false;
            for (UniversePacket pkt : ctrl.packets) {
                if (!pkt.enabled || pkt.datagram == null || !pkt.datagram.enabled.isOn()) {
                    continue;
                }
                pkt.datagram.onSend(src);
                try {
                    this.packetSender.send(pkt.datagram.packet);
                    sentAny = true;
                } catch (IOException iox) {
                    // silently skip
                }
                if (ctrl.packetGapMicros > 0) {
                    pace(ctrl.packetGapMicros * 1000L);
                }
            }
            if (ctrl.sendArtSync && ctrl.resolvedAddress != null && sentAny) {
                try {
                    byte[] syncBuf = new byte[ArtNetDatagramUtil.HEADER_LENGTH + 2];
                    ArtNetDatagramUtil.fillHeader(syncBuf, (short) 0x5200);
                    this.packetSender.send(new DatagramPacket(syncBuf, syncBuf.length,
                        ctrl.resolvedAddress, ArtNetDatagramUtil.ARTNET_PORT));
                } catch (IOException iox) {
                    // silently skip
                }
            }
        }
    }

    private static void pace(long nanos) {
        long start = System.nanoTime();
        while (System.nanoTime() - start < nanos) { /* spin */ }
    }

    @Override
    public void dispose() {
        if (this.socket != null) {
            this.socket.close();
            this.socket = null;
        }
        super.dispose();
    }
}
