package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.server.MoonCellGeneratorBlock;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

final class UtilityMachineRecipes {
    private UtilityMachineRecipes() {}

    static List<MachineRecipe> washing() {
        return List.of(
                unpack("iron", Items.RAW_IRON_BLOCK, Items.RAW_IRON),
                unpack("copper", Items.RAW_COPPER_BLOCK, Items.RAW_COPPER),
                sift("iron", Items.IRON_NUGGET, Items.RAW_IRON),
                sift("copper", Items.COPPER_NUGGET, Items.RAW_COPPER)
        );
    }

    private static MachineRecipe unpack(String metal, Item packed, Item raw) {
        return card(Machine.WASHING, "unpack_" + metal, "sluice.unpack", List.of(stack(TOP, packed, 1)),
                List.of(), List.of(stack(BOTTOM, raw, SluiceBlock.ORE_PER_BLOCK)),
                text("sluice.flow"), text("sluice.unpack_bins"));
    }

    private static MachineRecipe sift(String metal, Item sample, Item raw) {
        return card(Machine.WASHING, "sift_" + metal, "sluice.sift",
                List.of(stack(TOP, Items.COBBLESTONE, SluiceBlock.STONE_PER_SIFT), stack(TOP, Items.CHARCOAL, 1)),
                List.of(), List.of(stack(BOTTOM, raw, 1)),
                text("sluice.sample", sample.getDefaultInstance().getHoverName()),
                text("sluice.flow"), text("sluice.sift_bins"));
    }

    static List<MachineRecipe> pumping() {
        return List.of(card(Machine.PUMPING, "fill_bucket", "pump.fill",
                List.of(stack(REAR, Items.BUCKET, 1)), List.of(), List.of(stack(FRONT, Items.WATER_BUCKET, 1)),
                text("pump.source"), text("pump.drive"), text("pump.bins")));
    }

    static List<MachineRecipe> infusion() {
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.MOON_STEEL.get();
        var cell = ContentRegistry.MOON_CELL.get();
        var fullCell = ContentRegistry.CHARGED_MOON_CELL.get();
        int capacity = MoonInfuserBlock.CHARGE.getPossibleValues().getLast();
        return List.of(
                card(Machine.INFUSION, "moonlight_steel", "infusion.moonlight_steel",
                        List.of(stack(REAR, plate, 1)), List.of(), List.of(stack(FRONT, steel, 1)),
                        text("infusion.night"), text("infusion.steel_charge")),
                card(Machine.INFUSION, "cell_steel", "infusion.cell_steel",
                        List.of(stack(REAR, plate, capacity), stack(LEFT, fullCell, 1)), List.of(),
                        List.of(stack(FRONT, steel, capacity), stack(RIGHT, cell, 1)),
                        text("infusion.cell_yield", capacity), text("infusion.cell_ports")),
                card(Machine.INFUSION, "moonlight_cell", "infusion.moonlight_cell",
                        List.of(stack(REAR, cell, 1)), List.of(), List.of(stack(FRONT, fullCell, 1)),
                        text("infusion.night"), text("infusion.charge_cell", capacity))
        );
    }

    static List<MachineRecipe> resonance() {
        var cell = ContentRegistry.MOON_CELL.get();
        var fullCell = ContentRegistry.CHARGED_MOON_CELL.get();
        var etched = ContentRegistry.ETCHED_CRYSTAL.get();
        int steps = MoonResonatorBlock.PROGRESS.getPossibleValues().getLast() + 1;
        return List.of(
                card(Machine.RESONANCE, "water_cell", "resonance.water",
                        List.of(stack(REAR, cell, 1)), List.of(), List.of(stack(FRONT, fullCell, 1)),
                        text("resonance.water_drive", steps)),
                card(Machine.RESONANCE, "tuned_cell", "resonance.tuned",
                        List.of(stack(REAR, cell, 1)), List.of(stack(TOP, etched, 1)),
                        List.of(stack(FRONT, fullCell, 1)), text("resonance.tuned_drive", steps))
        );
    }

    static List<MachineRecipe> cellPower() {
        var cell = ContentRegistry.MOON_CELL.get();
        var fullCell = ContentRegistry.CHARGED_MOON_CELL.get();
        return List.of(card(Machine.CELL_POWER, "discharge_cell", "cell_power.discharge",
                List.of(stack(REAR, fullCell, 1)), List.of(), List.of(stack(TOP, cell, 1)),
                text("cell_power.pulses", MoonCellGeneratorBlock.PULSES_PER_CELL), text("cell_power.return")));
    }

    static List<MachineRecipe> steamPower() {
        return List.of(card(Machine.STEAM_POWER, "boil_bucket", "steam.boil",
                List.of(new Stack(TOP, List.of(Items.COAL, Items.CHARCOAL), 1), stack(REAR, Items.WATER_BUCKET, 1)),
                List.of(), List.of(stack(REAR, Items.BUCKET, 1)),
                text("steam.on_demand"), text("steam.return")));
    }

    static List<MachineRecipe> lavaBucketing() {
        return List.of(card(Machine.LAVA_BUCKETING, "fill_bucket", "lava.fill",
                List.of(stack(REAR, Items.BUCKET, 1)), List.of(), List.of(stack(FRONT, Items.LAVA_BUCKET, 1)),
                text("lava.select"), text("lava.cauldron"), text("lava.barrels")));
    }
}
