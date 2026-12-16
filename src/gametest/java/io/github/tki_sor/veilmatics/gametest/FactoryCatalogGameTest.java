package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Check the actual registered creative output, not a second hand-maintained list.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class FactoryCatalogGameTest {
    private static final Identifier INDEX = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "creative_catalog");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(INDEX, FactoryCatalogGameTest::catalog));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var test = new TestData<>(event.registerEnvironment(INDEX),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test"), 40, 0, true);
        event.registerTest(INDEX, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, INDEX), test));
    }

    private static void catalog(GameTestHelper t) {
        var world = t.getLevel();
        var flags = new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), false, world.registryAccess());
        var items = BuiltInRegistries.ITEM;
        var tabs = BuiltInRegistries.CREATIVE_MODE_TAB;
        var expected = new HashSet<Item>();
        for (var item : items)
            if (items.getKey(item).getNamespace().equals(Veilmatics.MOD_ID) && item.isEnabled(flags.enabledFeatures()))
                expected.add(item);
        expected.remove(PARCEL.get()); // Invalid until a bander attaches an actual lot.
        var homes = new HashMap<Item, String>();
        for (var page : tabs) {
            var id = tabs.getKey(page);
            if (!id.getNamespace().equals(Veilmatics.MOD_ID)) continue;
            page.buildContents(flags);
            int count = 0;
            for (var stack : page.getDisplayItems()) {
                var item = stack.getItem();
                if (!items.getKey(item).getNamespace().equals(Veilmatics.MOD_ID)) continue;
                String other = homes.put(item, id.getPath());
                t.assertTrue(other == null, "Two homes: " + stack + " in " + other + ", " + id);
                t.assertTrue(expected.remove(item), "Unexpected item " + stack);
                t.assertTrue(page.getSearchTabDisplayItems().stream().anyMatch(s -> s.is(item)), "Not searchable: " + item);
                count++;
            }
            t.assertTrue(count > 0 && count <= 45, "Keep the whole family visible: " + id);
            t.assertValueEqual(homes.get(page.getIconItem().getItem()), id.getPath(), "Icon belongs on " + id);
        }
        t.assertTrue(expected.isEmpty(), "Missing creative items: " + expected);
        t.assertValueEqual(homes.get(RIVER_PUMP_ITEM.get()), "fluids", "Start at the water source");
        t.assertValueEqual(homes.get(FLUID_PIPE_ITEM.get()), "fluids", "Pick up pipe on the same page");
        t.assertValueEqual(homes.get(ELECTROLYSIS_CELL_ITEM.get()), "main", "Retain the old manufacturing tab ID");
        t.assertValueEqual(homes.get(BELT_ITEM.get()), "logistics", "Select a belt");
        t.assertValueEqual(homes.get(WORKS_CRATE_ITEM.get()), "logistics", "Find storage beside transport");
        t.succeed();
    }
}
