package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;

/// A JEI description, not a crafting recipe. Keep conditions separate from item slots.
record MachineRecipe(Identifier id, Component title, List<Stack> inputs, List<Stack> kept,
                     List<Stack> outputs, List<Component> conditions, ProcessStats stats, List<Liquid> liquids) {
    MachineRecipe {
        inputs = List.copyOf(inputs);
        kept = List.copyOf(kept);
        outputs = List.copyOf(outputs);
        conditions = List.copyOf(conditions);
        liquids = List.copyOf(liquids);
    }

    enum Machine {
        ELECTROLYSIS("electrolysis", ContentRegistry.ELECTROLYSIS_CELL_ITEM::get),
        ASSEMBLY("assembly", ContentRegistry.ARCANE_ASSEMBLER_ITEM::get),
        PRESS("press", ContentRegistry.MECHANICAL_PRESS_ITEM::get),
        ALLOYING("alloying", ContentRegistry.ALLOY_FURNACE_ITEM::get),
        WASHING("washing", ContentRegistry.SLUICE_ITEM::get),
        PUMPING("pumping", ContentRegistry.RIVER_PUMP_ITEM::get),
        INFUSION("moon_infusion", ContentRegistry.MOON_INFUSER_ITEM::get),
        RESONANCE("resonance", ContentRegistry.MOON_RESONATOR_ITEM::get),
        CELL_POWER("cell_power", ContentRegistry.MOON_CELL_GENERATOR_ITEM::get),
        STEAM_POWER("steam_power", ContentRegistry.STEAM_GENERATOR_ITEM::get),
        LAVA_BUCKETING("lava_bucketing", ContentRegistry.METERED_FEEDER_ITEM::get),
        CRYSTALLIZING("crystallizing", ContentRegistry.CRYSTAL_RETORT_ITEM::get),
        FORESTRY("forestry", ContentRegistry.COPPICE_MILL_ITEM::get),
        WATER_EXCHANGE("water_exchange", ContentRegistry.BUCKET_DOCK_ITEM::get),
        POLISHING("polishing", ContentRegistry.OPTICAL_POLISHER_ITEM::get),
        PLATING("plating", ContentRegistry.PLATING_BATH_ITEM::get),
        GLASSWORKS("glassworks", ContentRegistry.GLASS_KILN_ITEM::get),
        REFLUX("reflux", ContentRegistry.REFLUX_STILL_ITEM::get),
        CONDENSING("condensing", ContentRegistry.ROCK_CONDENSER_ITEM::get),
        MINING("mining", ContentRegistry.POWERED_MINE_ITEM::get),
        CONVEYING("conveying", ContentRegistry.BELT_ITEM::get),
        ANALYSIS("analysis", ContentRegistry.INDUSTRIAL_ANALYZER_ITEM::get),
        KITTING("kitting", ContentRegistry.ASSEMBLY_GANTRY_ITEM::get),
        WAREHOUSING("warehousing", ContentRegistry.STACKER_ITEM::get),
        THERMAL("thermoelectric", ContentRegistry.THERMOPILE_ITEM::get),
        LUNAR("moon_room", ContentRegistry.MOON_LENS_ITEM::get),
        POWER_GRID("power_grid", ContentRegistry.SUNWELL_ITEM::get),
        INTERLOCK("interlock", ContentRegistry.CAM_DRUM_ITEM::get),
        ROLLING("rolling", ContentRegistry.ROLL_STAND_ITEM::get),
        BLAST("blast", ContentRegistry.BLAST_FOUNDRY_ITEM::get),
        STONE_WIRE("stone_wire",ContentRegistry.WIRE_SAW_DRIVE_ITEM::get),
        CLAY_WASH("clay_floor",ContentRegistry.CLAY_WASHER_ITEM::get),
        SHAFT_FIRING("shaft_firing",ContentRegistry.CALCINING_FIREBOX_ITEM::get),
        CARBONIZATION("carbonization", ContentRegistry.CHARCOAL_KILN_ITEM::get),
        CASTING("casting", ContentRegistry.CONTINUOUS_CASTER_ITEM::get),
        GEARWORK("gearwork", ContentRegistry.GEAR_LATHE_ITEM::get),
        RESAW("resaw", ContentRegistry.TIMBER_MILL_ITEM::get),
        WIREWORK("wirework", ContentRegistry.WIRE_MILL_ITEM::get),
        SALVAGE("salvage", ContentRegistry.SALVAGE_BENCH_ITEM::get);

        private final String path;
        private final Supplier<? extends ItemLike> blockItem;
        final IRecipeType<MachineRecipe> type;

        Machine(String path, Supplier<? extends ItemLike> blockItem) {
            this.path = path;
            this.blockItem = blockItem;
            this.type = IRecipeType.create(Veilmatics.MOD_ID, path, MachineRecipe.class);
        }

        ItemLike blockItem() {
            return blockItem.get();
        }

        Identifier recipeId(String recipe) {
            return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path + "/" + recipe);
        }
    }

    record Liquid(RecipeIngredientRole role, Fluid fluid, int millibuckets) {}

    enum Port {
        REAR, TOP, LEFT, FRONT, RIGHT, BOTTOM;

        Component label() {
            return text("port." + name().toLowerCase(Locale.ROOT));
        }
    }

    record Stack(Port port, List<? extends ItemLike> alternatives, int count) {
        Stack {
            alternatives = List.copyOf(alternatives);
        }

        Stack(Port port, ItemLike item, int count) {
            this(port, List.of(item), count);
        }

        List<ItemStack> displayStacks() {
            return alternatives.stream().map(item -> new ItemStack(item, count)).toList();
        }
    }

    static Component text(String key, Object... args) {
        return Component.translatable("jei.veilmatics." + key, args);
    }
}
