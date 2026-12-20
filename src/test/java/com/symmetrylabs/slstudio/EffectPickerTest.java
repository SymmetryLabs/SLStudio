package com.symmetrylabs.slstudio;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.symmetrylabs.LXClassLoader;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicGroupStripFilter;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripsModel;
import com.symmetrylabs.slstudio.effect.BoxBlur;
import com.symmetrylabs.slstudio.effect.SLDesaturation;
import com.symmetrylabs.slstudio.effect.Strobe;
import com.symmetrylabs.slstudio.ui.WEPGrouping;
import heronarts.lx.LX;
import heronarts.lx.LXEffect;
import heronarts.lx.data.LXVersion;
import heronarts.lx.effect.BlurEffect;
import heronarts.lx.effect.DesaturationEffect;
import heronarts.lx.effect.FlashEffect;
import heronarts.lx.effect.StrobeEffect;
import heronarts.lx.model.LXModel;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.*;

public class EffectPickerTest {
    private LX lx;

    @Before
    public void setUp() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
        lx = new LX(LXVersion.SLSTUDIO_ORIG, new LXModel("test"));
    }

    @After
    public void tearDown() {
        lx.dispose();
    }

    @Test
    public void registeringBuiltInsAfterDiscoveryDoesNotDuplicateOrReorderThem() {
        LXClassLoader.findEffects(DynamicStripsModel.class).forEach(lx::registerEffect);
        List<Class<? extends LXEffect>> discovered = new ArrayList<>(lx.getRegisteredEffects());
        assertTrue(discovered.containsAll(Arrays.asList(BlurEffect.class, FlashEffect.class,
            DesaturationEffect.class, DynamicGroupStripFilter.class)));
        lx.registerEffect(FlashEffect.class).registerEffect(BlurEffect.class).registerEffect(DesaturationEffect.class);
        assertEquals(discovered, lx.getRegisteredEffects());
    }

    @Test
    public void pickerKeepsDistinctVariantsAndOnlyTheSharedGroupFilter() {
        LXClassLoader.findEffects().forEach(lx::registerEffect);
        Map<String, Class<? extends LXEffect>> entries = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (WEPGrouping.EffectItem item : new WEPGrouping(lx, null).effects) {
            assertNull("Duplicate effect: " + item.label, entries.put(item.label, item.effect));
        }
        assertSame(BlurEffect.class, entries.get("Blur"));
        assertSame(BoxBlur.class, entries.get("BoxBlur"));
        assertSame(FlashEffect.class, entries.get("Flash"));
        assertSame(DesaturationEffect.class, entries.get("Desaturation"));
        assertSame(SLDesaturation.class, entries.get("SLDesaturation"));
        assertSame(Strobe.class, entries.get("Strobe (Alpha)"));
        assertSame(StrobeEffect.class, entries.get("Strobe (Depth)"));
        assertSame(DynamicGroupStripFilter.class, entries.get("Group Strip Filter"));
        assertEquals(1, entries.values().stream().filter(DynamicGroupStripFilter.class::isAssignableFrom).count());
    }

    @Test
    public void savedChainsStillLoadLegacyFiltersCustomLabelsAndRepeatedEffects() {
        List<String> types = Arrays.asList(
            "com.symmetrylabs.shows.cuddlefish.GroupStripFilter",
            "com.symmetrylabs.shows.flash.GroupStripFilter",
            "com.symmetrylabs.shows.mikey.GroupStripFilter",
            "com.symmetrylabs.slstudio.effect.Strobe",
            "heronarts.lx.effect.StrobeEffect",
            "heronarts.lx.effect.BlurEffect",
            "heronarts.lx.effect.BlurEffect");
        JsonObject bus = new JsonObject();
        JsonArray chain = new JsonArray();
        bus.add("effects", chain);
        for (String type : types) {
            JsonObject effect = new JsonObject();
            effect.addProperty("class", LXClassLoader.guessExistingEffectClassName(type));
            chain.add(effect);
        }
        JsonObject parameters = new JsonObject();
        parameters.addProperty("label", "My second blur");
        parameters.addProperty("amount", .75);
        chain.get(6).getAsJsonObject().add("parameters", parameters);

        lx.engine.masterChannel.load(lx, bus);
        List<LXEffect> loaded = lx.engine.masterChannel.getEffects();
        assertEquals(types.size(), loaded.size());
        for (int i = 0; i < types.size(); ++i) assertEquals(types.get(i), loaded.get(i).getClass().getName());
        assertEquals("Strobe (Alpha)", loaded.get(3).getLabel());
        assertEquals("Strobe (Depth)", loaded.get(4).getLabel());
        assertEquals("Blur", loaded.get(5).getLabel());
        assertEquals("My second blur", loaded.get(6).getLabel());
        assertEquals(.75, loaded.get(6).getParameter("amount").getValue(), 1e-6);
    }
}
