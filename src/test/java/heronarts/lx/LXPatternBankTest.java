package heronarts.lx;

import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.symmetrylabs.shows.streetlamp.SquareSelectorEffect;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import heronarts.lx.data.LXVersion;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.osc.LXOscEngine;
import heronarts.lx.osc.LXOscListener;
import heronarts.lx.osc.OscMessage;
import heronarts.lx.osc.OscPacket;
import heronarts.lx.pattern.SolidColorPattern;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class LXPatternBankTest {
    public static class Solid extends LXPattern {
        int color = 0xffff0000;
        public Solid(LX lx) { super(lx); }
        @Override public void run(double deltaMs) { Arrays.fill(colors, color); }
    }

    public static class Probe extends LXEffect {
        int calls;
        int input;
        public Probe(LX lx) { super(lx); }
        @Override protected void run(double deltaMs, double amount) {
            ++calls;
            input = colors[0];
            colors[0] = 0xff00ff00;
        }
    }

    private LX lx;
    private LXChannel channel;
    private LXPatternBank bank;
    private Solid target;
    private Probe local, group, global;
    private LXOscListener receiver;

    @Before public void setup() throws Exception {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
        LXPoint.resetIdCounter();
        lx = new LX(LXVersion.SLSTUDIO_ORIG,
            new LXModel("test", Collections.singletonList(new LXPoint(0, 0, 0))));
        channel = lx.engine.addChannel(new LXPattern[] { new Solid(lx) });
        channel.addBank();
        channel.focusedBank.setValue(1);
        bank = channel.getFocusedBank();
        target = new Solid(lx);
        channel.addPattern(new Solid(lx)).addPattern(target);
        bank.focusedPattern.setValue(1);
        channel.addPatternEffect(channel.getFocusedPattern(), local = new Probe(lx));
        bank.addBankEffect(group = new Probe(lx));
        channel.addEffect(global = new Probe(lx));
        Field listener = LXOscEngine.class.getDeclaredField("engineListener");
        listener.setAccessible(true);
        receiver = (LXOscListener) listener.get(lx.engine.osc);
    }

    private void send(String path, int value) {
        receiver.oscMessage(new OscMessage(channel.getOscAddress() + path).add(value));
    }

    private static LXModel strip(int count) {
        LXPoint.resetIdCounter();
        List<LXPoint> points = new ArrayList<>();
        for (int i = 0; i < count; i++) points.add(new LXPoint(0, i, 0));
        return new LXModel("strip", points);
    }

    @Test public void selectorsFollowRemapsWithoutErasingTheSourcePattern() {
        SolidColorPattern solid = new SolidColorPattern(lx);
        bank.addPattern(solid);
        channel.goPattern(solid);
        SquareSelectorEffect[] filters = {new SquareSelectorEffect(lx), new SquareSelectorEffect(lx),
            new SquareSelectorEffect(lx), new SquareSelectorEffect(lx)};
        channel.addPatternEffect(solid, filters[0]);
        bank.addBankEffect(filters[1]);
        channel.looks.get(2).addEffect(filters[2]);
        channel.addEffect(filters[3]);
        String[] paths = {"/bank/2/pattern/active/effect/1", "/bank/2/effect/2", "/look/active/effect/1", "/effect/2"};
        for (int count : new int[] {4, 1, 0, 9, 4}) {
            lx.setModelImmediate(strip(count), null);
            for (int i = 0; i < filters.length; i++) {
                assertSame(lx.model, filters[i].getModel());
                send(paths[i] + "/enabled", 1);
                assertTrue(paths[i], filters[i].isEnabled());
                channel.loop(200);
                assertEquals(count, channel.getColors().length);
                for (int color : channel.getColors()) assertEquals(paths[i], 0, color >>> 24);
                if (count > 0) {
                    String selector = paths[i] + String.format("/S%02d", count - 1);
                    send(selector, 1);
                    channel.loop(200);
                    for (int j = 0; j < count; j++) {
                        assertEquals(paths[i], j == count - 1 ? 255 : 0, channel.getColors()[j] >>> 24);
                    }
                    send(selector, 0);
                }
                send(paths[i] + "/enabled", 0);
                channel.loop(200);
                for (int color : channel.getColors()) assertEquals(paths[i], 0xffff0000, color);
                assertFalse(paths[i], PatternErrorGuard.isQuarantined(filters[i]));
            }
        }
    }

    @Test public void aHeldOutgoingBankRepaintsAfterAModelSwap() {
        ((Solid) channel.banks.get(0).patterns.get(0)).color = 0xff000000;
        group.enable();
        channel.loop(200);
        channel.transitionEnabled.setValue(true);
        channel.goPattern(target);
        channel.loop(10);
        assertEquals(0xff00ff00, channel.getColors()[0]);
        lx.setModelImmediate(strip(7), null);
        channel.loop(10);
        assertEquals(7, channel.getColors().length);
        assertEquals(0xff00ff00, channel.getColors()[0]);
        assertEquals(0xffff0000, channel.getColors()[6]);
    }

    @Test public void transmitsExistingAndNewEffectsOnDistinctAddresses() throws Exception {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        try (DatagramSocket socket = new DatagramSocket(0, loopback)) {
            socket.setSoTimeout(2000);
            LXOscEngine osc = lx.engine.osc;
            osc.transmitHost.setValue(loopback.getHostAddress());
            osc.transmitActive.setValue(true);
            // The UI port parameter is capped at 9998, below ephemeral ports.
            Field field = LXOscEngine.class.getDeclaredField("engineTransmitter");
            field.setAccessible(true);
            ((LXOscEngine.Transmitter) field.get(osc)).setPort(socket.getLocalPort());
            Probe added = new Probe(lx);
            bank.addBankEffect(added);
            Probe row = new Probe(lx);
            channel.looks.get(1).addEffect(row);
            for (Probe probe : new Probe[] { local, group, global, added, row }) {
                probe.enable();
                DatagramPacket packet = new DatagramPacket(new byte[1024], 1024);
                socket.receive(packet);
                OscMessage message = (OscMessage) OscPacket.parse(packet);
                assertEquals(probe.getOscAddress() + "/enabled", message.getAddressPattern().getValue());
                assertTrue(message.getBoolean());
            }
            SquareSelectorEffect selector = new SquareSelectorEffect(lx);
            bank.addBankEffect(selector);
            lx.setModelImmediate(strip(4), null);
            selector.getParameter("S03").setValue(1);
            DatagramPacket packet = new DatagramPacket(new byte[1024], 1024);
            socket.receive(packet);
            OscMessage changed = (OscMessage) OscPacket.parse(packet);
            assertEquals(selector.getOscAddress() + "/S03", changed.getAddressPattern().getValue());
            assertTrue(changed.getBoolean());
            osc.transmitActive.setValue(false);
        }
    }

    @Test public void flatControllerSelectsWholeLookAndSkipsMissingCells() {
        channel.focusedPattern.setValue(0);
        assertSame(channel.banks.get(0), channel.getFocusedBank());
        channel.focusedPattern.setValue(2);
        assertSame(target, channel.getFocusedPattern());
        channel.transitionEnabled.setValue(true);
        local.enable();
        channel.goIndex(2);
        channel.loop(200);
        assertSame(target, bank.getNextPattern());
        assertNotSame(target, bank.getActivePattern());
        assertEquals(1, local.calls);
        assertNull(channel.banks.get(0).getNextPattern());
    }

    @Test public void rendersPatternThenBankThenChannel() {
        local.enable();
        group.enable();
        global.enable();
        channel.loop(200);
        assertEquals(0, local.calls);
        assertEquals(0xffff0000, group.input);
        assertEquals(0xffffff00, global.input);
        channel.goPattern(target);
        channel.loop(200);
        assertEquals(1, local.calls);
        assertEquals(0xff00ff00, group.input);
        assertEquals(2, global.calls);
        assertNull(channel.banks.get(0).getActivePattern());
        assertEquals(0xff00ff00, global.input);
    }

    @Test public void blendsAcrossBanksBeforeRunningLookEffects() {
        ((Solid) bank.patterns.get(0)).color = 0xff0000ff;
        Probe row = new Probe(lx);
        channel.looks.get(0).addEffect(row);
        send("/look/1/effect/1/enabled", 1);
        global.enable();
        channel.loop(200);
        assertEquals(0xffff00ff, row.input);
        assertEquals(0xff00ff00, global.input);
        bank.blendMode.setValue(1); // Multiply
        channel.loop(200);
        assertEquals(0xff000000, row.input);
        send("/activeLook", 1);
        channel.loop(200);
        assertEquals(2, row.calls);
        assertEquals(0xffff0000, global.input);
        assertSame(target, bank.getActivePattern());
    }

    @Test public void firstBankCanBlendOverAnotherLayer() {
        ((Solid) bank.patterns.get(0)).color = 0xff0000ff;
        LXPatternBank first = channel.banks.get(0);
        first.blendMode.setValue(2); // Blue minus red, not red minus blue
        channel.loop(200);
        assertEquals(0xff0000ff, channel.getColors()[0]);
        first.blendMode.setValue(1); // Multiply
        channel.loop(200);
        assertEquals(0xff000000, channel.getColors()[0]);
        channel.removeBank(bank);
        channel.loop(200);
        assertEquals(0xffff0000, channel.getColors()[0]);
    }

    @Test public void dissolvesCompletedRowsAndCyclesEligibleLooks() {
        Solid second = new Solid(lx);
        second.color = 0xff0000ff;
        channel.banks.get(0).addPattern(second);
        target.color = 0xff0000ff;
        channel.transitionEnabled.setValue(true);
        channel.transitionTimeSecs.setValue(1);
        channel.loop(200);
        bank.goIndex(1);
        lx.engine.nowMillis += 500;
        channel.loop(500);
        assertEquals(.5, channel.getTransitionProgress(), .001);
        int color = ((int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.RGB8))[0];
        assertEquals(127, (color >> 16) & 255, 2);
        assertEquals(127, color & 255, 2);
        lx.engine.nowMillis += 500;
        channel.loop(500);
        assertSame(second, channel.banks.get(0).getActivePattern());
        assertSame(target, bank.getActivePattern());
        channel.transitionEnabled.setValue(false);
        channel.autoCycleTimeSecs.setValue(1);
        channel.autoCycleEnabled.setValue(true);
        channel.looks.get(0).autoCycleEligible.setValue(false);
        lx.engine.nowMillis += 1100;
        channel.loop(1100);
        assertEquals(1, channel.getActiveLookIndex());
        channel.looks.get(0).autoCycleEligible.setValue(true);
        lx.engine.nowMillis += 1100;
        channel.loop(1100);
        assertEquals(0, channel.getActiveLookIndex());
    }

    @Test public void savesRenamedLookBlendAndEffectScope() {
        LXPatternLook look = channel.getFocusedLook();
        look.label.setValue("Finale");
        look.autoCycleEligible.setValue(false);
        look.addEffect(new Probe(lx));
        bank.blendMode.setValue(2);
        channel.goLook(1);
        JsonObject saved = new JsonObject();
        channel.save(lx, saved);
        channel.load(lx, saved);
        assertEquals(1, channel.getActiveLookIndex());
        assertEquals("Finale", channel.looks.get(1).getLabel());
        assertFalse(channel.looks.get(1).autoCycleEligible.isOn());
        assertEquals(2, channel.banks.get(1).blendMode.getValuei());
        send("/look/Finale/effect/Probe/enabled", 1);
        assertTrue(channel.looks.get(1).getEffect(0).isEnabled());
        assertFalse(channel.getEffect(0).isEnabled());
        channel.banks.get(1).removePattern(channel.getPattern(2));
        assertEquals(1, channel.looks.size());
        assertEquals(0, channel.getActiveLookIndex());
    }

    @Test public void routesLocalAndFlatOscWithoutChangingOtherChains() {
        assertSame(target, channel.getFocusedPattern());
        send("/bank/2/pattern/2/effect/1/enabled", 1);
        assertTrue(local.isEnabled());
        assertFalse(group.isEnabled());
        assertFalse(global.isEnabled());
        send("/bank/2/effect/Probe/enabled", 1);
        assertTrue(group.isEnabled());
        assertFalse(global.isEnabled());
        send("/pattern/3/effect/1/enabled", 0);
        assertFalse(local.isEnabled());
        send("/effect/1/enabled", 1);
        assertTrue(global.isEnabled());
        bank.movePattern(target, 0);
        assertSame(target, channel.getFocusedPattern());
        assertEquals(channel.getOscAddress() + "/pattern/2/effect/1/enabled", LXOscEngine.getOscAddress(local.enabled));
        assertEquals(channel.getOscAddress() + "/bank/2/effect/1/enabled", LXOscEngine.getOscAddress(group.enabled));
        send("/bank/2/activePattern", 0);
        send("/bank/2/pattern/active/effect/1/enabled", 1);
        assertTrue(local.isEnabled());
        channel.removeBank(bank);
        assertEquals(1, channel.patterns.size());
        assertFalse(channel.allComponents().contains(local));
        assertFalse(channel.allComponents().contains(group));
    }

    @Test public void reloadKeepsChainsSeparate() {
        channel.goPattern(target);
        JsonObject saved = new JsonObject();
        channel.save(lx, saved);
        channel.load(lx, saved);
        LXPatternBank restored = channel.banks.get(1);
        assertEquals(1, channel.getEffects().size());
        assertEquals(1, restored.bankEffects.size());
        assertSame(channel.getPattern(2), restored.getActivePattern());
        assertEquals(1, restored.getPatternEffects(restored.getActivePattern()).size());
        send("/bank/2/pattern/active/effect/1/enabled", 1);
        assertTrue(channel.getPatternEffects(restored.getActivePattern()).get(0).isEnabled());
        assertFalse(restored.bankEffects.get(0).isEnabled());
        assertFalse(channel.getEffects().get(0).isEnabled());
    }

    @Test public void recoversFlatOnlyChainByIdAfterReorder() {
        JsonObject obj = new JsonObject();
        channel.save(lx, obj);
        JsonObject saved = new JsonParser().parse(obj.toString()).getAsJsonObject();
        saved.getAsJsonArray("banks").get(1).getAsJsonObject().getAsJsonArray("patterns")
            .get(1).getAsJsonObject().remove("patternEffects");
        JsonArray flat = saved.getAsJsonArray("patterns");
        flat.add(flat.remove(0));
        channel.load(lx, saved);
        assertEquals(1, channel.getPatternEffects(channel.getPattern(2)).size());
        assertTrue(channel.getPatternEffects(channel.getPattern(1)).isEmpty());
        assertEquals(1, channel.getEffects().size());
    }

    @Test public void legacyChannelLoadsIntoFirstBank() {
        JsonObject saved = new JsonObject();
        channel.save(lx, saved);
        saved.remove("banks");
        saved.addProperty("patternIndex", 2);
        channel.load(lx, saved);
        assertEquals(1, channel.banks.size());
        assertSame(channel.getPattern(2), channel.getActivePattern());
        send("/pattern/active/effect/1/enabled", 1);
        assertTrue(channel.getPatternEffects(channel.getActivePattern()).get(0).isEnabled());
        assertFalse(channel.getEffects().get(0).isEnabled());
    }
}
