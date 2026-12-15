package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeDescription;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeStack;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

final class MachineRecipes {
    private MachineRecipes() {}

    static List<MachineRecipe> forMachine(Machine machine) {
        return switch (machine) {
            case ELECTROLYSIS -> workshop(machine, ContentRegistry.ELECTROLYSIS_CELL.get());
            case ASSEMBLY -> workshop(machine, ContentRegistry.ARCANE_ASSEMBLER.get());
            case PRESS -> pressing();
            case ALLOYING -> alloying();
            case WASHING -> UtilityMachineRecipes.washing();
            case PUMPING -> UtilityMachineRecipes.pumping();
            case INFUSION -> UtilityMachineRecipes.infusion();
            case RESONANCE -> UtilityMachineRecipes.resonance();
            case CELL_POWER -> UtilityMachineRecipes.cellPower();
            case STEAM_POWER -> UtilityMachineRecipes.steamPower();
            case LAVA_BUCKETING -> UtilityMachineRecipes.lavaBucketing();
        };
    }

    private static List<MachineRecipe> workshop(Machine machine, ElectricWorkshopBlock block) {
        return block.recipeDescriptions().stream().map(entry -> workshopRecipe(machine, entry)).toList();
    }

    private static MachineRecipe workshopRecipe(Machine machine, RecipeDescription entry) {
        Component title = Component.translatable(entry.titleKey());
        var conditions = new ArrayList<Component>();
        if (entry.lockSample() != null)
            conditions.add(text(entry.offhandSample() ? "lock_offhand" : "lock",
                    entry.lockSample().getDefaultInstance().getHoverName()));
        switch (entry.variant()) {
            case CELL -> {
                title = text("quad_assembly");
                conditions.add(text("quad_barrels"));
                conditions.add(text("no_grid_ticks", entry.baseInterval()));
            }
            case FLUX -> {
                title = text("flux_refining", title);
                conditions.add(text("pulse_water"));
                conditions.add(text("flux_full"));
            }
            case SALVAGE -> {
                conditions.add(text("pulse_water"));
                conditions.add(text("salvage"));
            }
            case STANDARD -> conditions.add(entry.needsWater() ? text("pulse_water") : text("pulse", entry.baseInterval()));
        }
        return new MachineRecipe(machine.recipeId(entry.id()), title, workshopSlots(entry.consumed()),
                workshopSlots(entry.retained()), workshopSlots(entry.produced()), conditions);
    }

    private static List<Stack> workshopSlots(List<RecipeStack> slots) {
        return slots.stream().map(slot -> new Stack(switch (slot.port()) {
            case REAR -> REAR;
            case TOP -> TOP;
            case LEFT -> LEFT;
            case FRONT -> FRONT;
            case RIGHT -> RIGHT;
        }, slot.alternatives(), slot.count())).toList();
    }

    private static List<MachineRecipe> pressing() {
        var plate = stack(FRONT, ContentRegistry.IRON_PLATE.get(), 1);
        return List.of(
                card(Machine.PRESS, "iron_ingot", "press.ingot", List.of(stack(REAR, Items.IRON_INGOT, 1)),
                        List.of(), List.of(plate), text("press.drive", PressRule.READY)),
                card(Machine.PRESS, "hot_raw_iron", "press.raw", List.of(stack(REAR, Items.RAW_IRON, 1)),
                        List.of(), List.of(plate), text("press.drive", PressRule.READY), text("press.raw_conditions")),
                card(Machine.PRESS, "cold_nuggets", "press.nuggets",
                        List.of(stack(REAR, Items.IRON_NUGGET, MechanicalPressBlock.NUGGETS_PER_BILLET)),
                        List.of(), List.of(plate), text("press.drive", PressRule.READY),
                        text("press.nuggets_upgrade", ContentRegistry.MOON_STEEL.get().getDefaultInstance().getHoverName()),
                        text("press.nuggets_barrel"))
        );
    }

    private static List<MachineRecipe> alloying() {
        var ironPlate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        var chip = ContentRegistry.ARCANE_CHIP.get();
        var time = text("alloy.steps", AlloyFurnaceRule.STEPS, AlloyFurnaceRule.STEP_TICKS);
        int capacity = AlloyFurnaceRule.PLATES_PER_FUEL;
        return List.of(
                card(Machine.ALLOYING, "solid_fuel", "alloy.fuel",
                        List.of(stack(REAR, ironPlate, capacity), new Stack(TOP, List.of(Items.COAL, Items.CHARCOAL), 1)),
                        List.of(), List.of(stack(FRONT, steel, capacity)), text("alloy.sequence", capacity), time),
                card(Machine.ALLOYING, "electric_heat", "alloy.electric",
                        List.of(stack(REAR, ironPlate, 1)), List.of(stack(TOP, chip, 1)),
                        List.of(stack(FRONT, steel, 1)), text("alloy.electric_heat"), time),
                card(Machine.ALLOYING, "water_quench", "alloy.quench",
                        List.of(stack(REAR, ironPlate, 1), stack(BOTTOM, Items.WATER_BUCKET, 1)),
                        List.of(stack(BOTTOM, chip, 1)),
                        List.of(stack(FRONT, steel, 1), stack(BOTTOM, Items.BUCKET, 1)),
                        text("alloy.quench_heat", AlloyFurnaceRule.STEPS / 2), text("alloy.quench_bottom"))
        );
    }

    static Stack stack(Port port, ItemLike item, int count) {
        return new Stack(port, item, count);
    }

    static MachineRecipe card(Machine machine, String id, String title, List<Stack> inputs, List<Stack> kept,
                                      List<Stack> outputs, Component... conditions) {
        return new MachineRecipe(machine.recipeId(id), text(title), inputs, kept, outputs, List.of(conditions));
    }
}
