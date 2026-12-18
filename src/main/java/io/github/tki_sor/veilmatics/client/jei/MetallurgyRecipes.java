package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.jei.ProcessStats.Power;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import java.util.List;
import net.minecraft.world.item.Items;

final class MetallurgyRecipes {
    private MetallurgyRecipes() {}

    static List<MachineRecipe> press() {
        var plate = stack(FRONT, ContentRegistry.IRON_PLATE.get(), 1);
        var ingot = stack(REAR, Items.IRON_INGOT, 1);
        var drive = pressCycle(PressRule.READY);
        return List.of(
                ReheatPlate.recipe(false),ReheatPlate.recipe(true),ReheatPlate.recipe(true,true),
                QuenchPlate.recipe(false), QuenchPlate.recipe(true), QuenchPlate.recipe(false,true),
                DropForgePlate.recipe(false), DropForgePlate.recipe(true), DropForgePlate.reeved(),
                card(Machine.PRESS, "iron_ingot", "press.ingot", List.of(ingot), List.of(), List.of(plate), drive),
                card(Machine.PRESS, "hot_iron_ingot", "press.preheat", List.of(ingot), List.of(), List.of(plate),
                        pressCycle(PressRule.READY + 1 - PressRule.HOT_FIRST_STROKE), text("press.preheat_source")),
                card(Machine.PRESS, "hot_raw_iron", "press.raw", List.of(stack(REAR, Items.RAW_IRON, 1)),
                        List.of(), List.of(plate), drive, text("press.raw_conditions")),
                card(Machine.PRESS, "cold_nuggets", "press.nuggets",
                        List.of(stack(REAR, Items.IRON_NUGGET, MechanicalPressBlock.NUGGETS_PER_BILLET)),
                        List.of(stack(TOP, ContentRegistry.MOON_STEEL.get(), 1)), List.of(plate),
                        new ProcessStats(Power.PRESS, PressRule.READY, drive.fasterTicks(), 0),
                        text("press.nuggets_barrel"))
        );
    }

    private static ProcessStats pressCycle(int strokes) {
        return new ProcessStats(Power.PRESS, strokes, PressRule.cycleTicks(strokes, false),
                PressRule.cycleTicks(strokes, true));
    }

    static List<MachineRecipe> alloy() {
        var ironPlate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        var chip = ContentRegistry.ARCANE_CHIP.get();
        int ticks = AlloyFurnaceRule.STEPS * AlloyFurnaceRule.STEP_TICKS;
        int capacity = AlloyFurnaceRule.PLATES_PER_FUEL;
        return List.of(
                card(Machine.ALLOYING, "solid_fuel", "alloy.fuel",
                        List.of(stack(REAR, ironPlate, capacity), new Stack(TOP, List.of(Items.COAL, Items.CHARCOAL), 1)),
                        List.of(), List.of(stack(FRONT, steel, capacity)),
                        new ProcessStats(Power.FUEL, 1, ticks * capacity, 0), text("alloy.sequence", capacity)),
                card(Machine.ALLOYING, "electric_heat", "alloy.electric",
                        List.of(stack(REAR, ironPlate, 1)), List.of(stack(TOP, chip, 1)), List.of(stack(FRONT, steel, 1)),
                        new ProcessStats(Power.GRID_IN, Electrical.HEATING_J, ticks, 0)),
                card(Machine.ALLOYING, "water_quench", "alloy.quench",
                        List.of(stack(REAR, ironPlate, 1)),
                        List.of(stack(BOTTOM, chip, 1)),
                        List.of(stack(FRONT, steel, 1)),
                        new ProcessStats(Power.WATER, 1, ticks / 2, 0), List.of(MachineRecipes.waterInput(1000)),
                        text("alloy.quench_heat", AlloyFurnaceRule.STEPS / 2))
        );
    }
}
