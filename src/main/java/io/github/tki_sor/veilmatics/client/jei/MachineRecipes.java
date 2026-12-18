package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;

import io.github.tki_sor.veilmatics.server.OpticalPolisherBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeDescription;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeStack;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Liquid;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.ItemLike;

final class MachineRecipes {
    private MachineRecipes() {}

    static List<MachineRecipe> forMachine(Machine machine) {
        return switch (machine) {
            case ELECTROLYSIS -> java.util.stream.Stream.concat(workshop(machine,ContentRegistry.ELECTROLYSIS_CELL.get()).stream(),
                    java.util.stream.Stream.of(hallEtching(machine,true),hallEtching(machine,false),hallLamination(machine))).toList();
            case ASSEMBLY -> java.util.stream.Stream.concat(workshop(machine, ContentRegistry.ARCANE_ASSEMBLER.get()).stream(),
                    java.util.stream.Stream.of(IndexingProcessPlate.card(true),IndexingProcessPlate.card(false))).toList();
            case PRESS -> java.util.stream.Stream.concat(MetallurgyRecipes.press().stream(),PressHallPlate.cards().stream()).toList();
            case ROLLING -> RollPlate.recipes();
            case ALLOYING -> MetallurgyRecipes.alloy();
            case CASTING -> CastingPlate.recipes();
            case GEARWORK -> IndexedPlate.gearwork(List.of(LathePlate.recipe(),BoringPlate.recipe(),ProfilePlate.recipe(),RotaryPlate.recipe(),JacketPlate.recipe(),PalletPlate.recipe(false),PalletPlate.recipe(true),DrillPlate.recipe(false),DrillPlate.recipe(true),CenterPlate.card(false),CenterPlate.card(true),DeepBorePlate.card(),StockRoomPlate.card(),CopyPassPlate.tool(false),CopyPassPlate.tool(true)));
            case WIREWORK -> WirePlate.recipes();
            case SALVAGE -> SalvagePlate.jobs();
            case RESAW -> TimberPlate.recipes();
            case STONE_WIRE -> QuarryStonePlate.recipes();
            case SHAFT_FIRING -> ShaftFiringPlate.recipes();
            case CLAY_WASH -> java.util.stream.Stream.concat(ClayFloorPlate.recipes().stream(),PaperFormingPlate.recipes().stream()).toList();
            case CARBONIZATION -> KilnPlate.recipes();
            case BLAST -> java.util.stream.Stream.concat(BlastPlate.recipes().stream(), VolumeMeltPlate.recipes().stream()).toList();
            case WASHING -> WashPlate.recipes();
            case PUMPING -> UtilityMachineRecipes.pumping();
            case INFUSION -> UtilityMachineRecipes.infusion();
            case RESONANCE -> UtilityMachineRecipes.resonance();
            case CELL_POWER -> UtilityMachineRecipes.cellPower();
            case STEAM_POWER -> UtilityMachineRecipes.steamPower();
            case CRYSTALLIZING -> CrystallizationPlate.recipes();
            case FORESTRY -> List.of(CoppicePlate.card(), CoppicePlate.moon(),ReedFieldPlate.card(),NurseryPlate.card(false),NurseryPlate.card(true),
                    KelpLinePlate.card(false),KelpLinePlate.card(true));
            case WATER_EXCHANGE -> List.of(BucketPlate.card(true, false), BucketPlate.card(false, false),
                    BucketPlate.card(true, true), BucketPlate.card(false, true),
                    CanalFreightPlate.card(false), CanalFreightPlate.card(true));
            case POLISHING -> List.of(PolishingPlate.card(OpticalPolisherBlock.CROWN),
                    PolishingPlate.card(OpticalPolisherBlock.QUARTZ),PolishingPlate.ganged());
            case PLATING -> List.of(PlatingPlate.card());
            case GLASSWORKS -> GlassPlate.cards();
            case REFLUX -> RefluxPlate.cards();
            case CONDENSING -> UtilityMachineRecipes.condensing();
            case MINING -> UtilityMachineRecipes.mining();
            case CONVEYING -> UtilityMachineRecipes.conveying();
            case ANALYSIS -> AnalysisPlate.recipes();
            case KITTING -> KittingPlate.recipes();
            case WAREHOUSING -> WarehousePlate.recipes();
            case THERMAL -> ThermalPlate.recipes();
            case LUNAR -> List.of(LensPlate.card(), CarouselPlate.card(), PhasePlate.card(),
                    CellBankPlate.card(), CellDockPlate.card(),SpringCascadePlate.card(1),SpringCascadePlate.card(4),ResonantEngravingPlate.card());
            case POWER_GRID -> SolarPlate.recipes();
            case INTERLOCK -> InterlockPlate.recipes();
            case LAVA_BUCKETING -> UtilityMachineRecipes.lavaBucketing();
        };
    }

    private static MachineRecipe hallEtching(Machine machine,boolean grains){
        var copper=grains?net.minecraft.world.item.Items.COPPER_NUGGET:net.minecraft.world.item.Items.COPPER_INGOT;
        return card(machine,grains?"hall_grains":"hall_ingot",grains?"etching_hall.grains":"etching_hall.ingot",
                List.of(stack(REAR,copper,grains?9:1),stack(TOP,net.minecraft.world.item.Items.AMETHYST_SHARD,1)),
                List.of(stack(LEFT,ContentRegistry.ETCHING_BATH_ITEM.get(),1),stack(RIGHT,ContentRegistry.ETCHING_ELECTRODE_ITEM.get(),1)),
                List.of(stack(FRONT,ContentRegistry.ETCHED_CRYSTAL.get(),1),stack(BOTTOM,net.minecraft.world.item.Items.COPPER_NUGGET,1)),
                new ProcessStats(ProcessStats.Power.GRID_IN,Electrical.ELECTROLYSIS_J,Electrical.workshopTicks(false),0),
                List.of(waterInput(ProcessWater.ELECTROLYSIS_MB)),Component.translatable("status.veilmatics.etching_hall.form"));
    }

    private static MachineRecipe hallLamination(Machine machine){
        return card(machine,"hall_laminated_boards","etching_hall.lamination",
                List.of(stack(REAR,ContentRegistry.ETCHED_CRYSTAL.get(),1),
                        stack(TOP,ContentRegistry.SILICA_PLATE.get(),1),stack(LEFT,ContentRegistry.COPPER_STRIP.get(),2)),
                List.of(stack(RIGHT,ContentRegistry.ETCHING_LAMINATOR_ITEM.get(),1),stack(BOTTOM,ContentRegistry.ETCHING_PLATEN_ITEM.get(),1)),
                List.of(stack(FRONT,ContentRegistry.CONTROL_CIRCUIT.get(),2)),
                new ProcessStats(ProcessStats.Power.GRID_IN,Electrical.ASSEMBLY_J,Electrical.workshopTicks(false),0),
                text("etching_hall.dry_layout"),text("etching_hall.internal_layout"));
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
        boolean stored = entry.variant() == ElectricWorkshopBlock.RecipeVariant.CELL;
        boolean bath = machine == Machine.ELECTROLYSIS;
        switch (entry.variant()) {
            case CELL -> {
                title = text("quad_assembly");
                conditions.add(text("quad_barrels"));
            }
            case FLUX -> {
                title = text("flux_refining", title);
                conditions.add(text("flux_full"));
            }
            case SALVAGE -> conditions.add(text("salvage"));
            case STANDARD -> { }
        }
        int joules = bath ? Electrical.ELECTROLYSIS_J : Electrical.ASSEMBLY_J;
        int normal = entry.baseInterval();
        var stats = new ProcessStats(stored ? ProcessStats.Power.CELL : ProcessStats.Power.GRID_IN,
                stored ? 1 : joules, normal, stored ? 0 : normal / 2);
        return new MachineRecipe(machine.recipeId(entry.id()), title, workshopSlots(entry.consumed()),
                workshopSlots(entry.retained()), workshopSlots(entry.produced()), conditions, stats,
                bath ? List.of(waterInput(ProcessWater.ELECTROLYSIS_MB)) : List.of());
    }

    static Liquid waterInput(int amount) {
        return new Liquid(RecipeIngredientRole.INPUT, Fluids.WATER, amount);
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

    static Stack stack(Port port, ItemLike item, int count) {
        return new Stack(port, item, count);
    }

    static MachineRecipe card(Machine machine, String id, String title, List<Stack> inputs, List<Stack> kept,
                              List<Stack> outputs, ProcessStats stats, Component... conditions) {
        return card(machine, id, title, inputs, kept, outputs, stats, List.of(), conditions);
    }

    static MachineRecipe card(Machine machine, String id, String title, List<Stack> inputs, List<Stack> kept,
                              List<Stack> outputs, ProcessStats stats, List<Liquid> liquids, Component... conditions) {
        return new MachineRecipe(machine.recipeId(id), text(title), inputs, kept, outputs, List.of(conditions), stats, liquids);
    }
}
