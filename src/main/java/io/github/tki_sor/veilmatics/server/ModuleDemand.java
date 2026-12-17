package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.state.BlockState;

/// A single *installed* nameplate. Unknown/automatic products do not become
/// iron or copper merely because those happened to be in a source buffer.
/// Positive watts are demand; negative watts are generation capacity, never
/// stored joules. The two must be summed into separate totals by the reader.
record ModuleDemand(int watts, int milliItemsPerMinute, int itemId) {
    static final ModuleDemand NONE = new ModuleDemand(0, 0, 0);

    static int pressTicks(boolean fast) {
        return PressRule.cycleTicks(fast);
    }

    private static ModuleDemand power(int watts) {
        return watts == 0 ? NONE : new ModuleDemand(watts, 0, 0);
    }

    private static ModuleDemand batch(int watts, ItemLike product, int count, int ticks) {
        int raw = Item.getId(product.asItem());
        if (raw <= 0 || count <= 0 || ticks <= 0) return power(watts);
        long perMinute = (60_000L * Electrical.TICKS_PER_SECOND * count + ticks / 2) / ticks;
        return new ModuleDemand(watts, Math.toIntExact(perMinute), raw);
    }

    static ModuleDemand roll(ModuleRule.Note note, ItemLike product) {
        boolean fast = note.number(0) == 1;
        return batch(RollPass.ratedW(fast), product, 1, RollPass.ticks(fast));
    }

    static ModuleDemand read(BlockState shell, ModuleRule.Note note) {
        var block = shell.getBlock();
        if (block instanceof ShuttleDockBlock)
            return power(RailBill.JOULES * Electrical.TICKS_PER_SECOND / RailBill.PERIOD);
        if (block instanceof CharcoalKilnBlock) {
            int chambers = Integer.bitCount(KilnCycle.sockets(note.number(0)));
            return batch(0, net.minecraft.world.item.Items.CHARCOAL, 1 + chambers, KilnCycle.TICKS);
        }
        if (block instanceof CoppiceMillBlock) {
            int beds = Math.clamp(note.number(0), 0, Coppice.LIMIT);
            return beds == 0 ? power(0) : batch(Coppice.watts(beds),
                    net.minecraft.world.item.Items.OAK_LOG, 1, Coppice.cycle(beds));
        }
        if (block instanceof GlassKilnBlock)
            return note.number(1) == 1
                    ? batch(GlassRun.WATTS, ContentRegistry.FLUID_PIPE_ITEM.get(), GlassRun.PIPES, GlassRun.CYCLE)
                    : note.number(0) == 0 ? batch(GlassRun.WATTS, net.minecraft.world.item.Items.GLASS, GlassRun.BLOCKS, GlassRun.CYCLE)
                    : batch(GlassRun.WATTS, ContentRegistry.SILICA_PLATE.get(), GlassRun.PLATES, GlassRun.CYCLE);
        if (block instanceof TimberMillBlock saw) {
            // The wood species is determined by the delivered billet, not by the blueprint.
            int yield = TimberMillBlock.sheets(note.number(0));
            return yield == 0 ? power(saw.ratedWatts())
                    : batch(saw.ratedWatts(), net.minecraft.world.item.Items.PAPER, yield, TimberMillBlock.CYCLE);
        }
        if (block instanceof BucketDockBlock) {
            int job = note.number(0);
            if ((job & (BucketDockBlock.FILL | BucketDockBlock.POUR)) == 0) return power(BucketDockBlock.WATTS);
            return batch(BucketDockBlock.WATTS, BucketDockBlock.vessel(job, (job & BucketDockBlock.FILL) != 0),
                    1, BucketDockBlock.cycleTicks(job));
        }
        if (block instanceof OpticalPolisherBlock)
            return batch(OpticalPolisherBlock.WATTS*(1+Math.clamp(note.number(1),0,OpticalLine.MAX_SPINDLES)), ContentRegistry.LENS_BLANK.get(),
                    note.number(1)==0?OpticalPolisherBlock.blanks(note.number(0)):Math.clamp(note.number(2),0,4*(1+OpticalLine.MAX_SPINDLES)), OpticalPolisherBlock.CYCLE);
        if (block instanceof PlatingBathBlock)
            return batch(PlatingBathBlock.WATTS, ContentRegistry.ETCHED_CRYSTAL.get(), 1, PlatingBathBlock.CYCLE);
        if (block instanceof CrystalRetortBlock) {
            int beds = note.number(0);
            int ticks = CrystalRetortBlock.cycle(beds);
            return batch(CrystalRetortBlock.WORK_J * Electrical.TICKS_PER_SECOND / ticks,
                    beds == 0 ? ContentRegistry.SILICA_PLATE.get() : net.minecraft.world.item.Items.AMETHYST_SHARD,
                    beds == 0 ? CrystalRetortBlock.PLATES : beds, ticks);
        }
        if (block instanceof BlastFoundryBlock) return power(BlastModules.power(shell, note));
        if (block instanceof PhaseLensBlock) return power(PhaseLensBlock.WATTS);
        if (block instanceof IndustrialAnalyzerBlock) return power(AnalyzerEntity.RATED_W);
        if (block instanceof FreightHubBlock) return power(FreightHubEntity.RATED_W);
        if (block instanceof CasingPressBlock) {
            var product = CasingModules.target(note);
            return product == net.minecraft.world.item.Items.AIR ? NONE : roll(note, product);
        }
        if (block instanceof RollStandBlock) {
            return shell.getValue(RollStandBlock.FINISH)
                    ? roll(note, ContentRegistry.IRON_PLATE.get()) : power(RollPass.ratedW(note.number(0) == 1));
        }
        if (block instanceof MechanicalPressBlock) {
            boolean fast = shell.getValue(MechanicalPressBlock.UPGRADED);
            return batch(note.number(2), ContentRegistry.IRON_PLATE.get(), 1, pressTicks(fast));
        }
        if (block instanceof ElectricWorkshopBlock workshop) {
            // A cold copy does not include the neighbour's coolant or cell.
            int watts = Electrical.workshopWatts(false);
            var output = workshop.fixedOutput(note.number(0));
            if (output == null) return power(watts);
            return batch(watts, output.alternatives().getFirst(), output.count(), Electrical.workshopTicks(false));
        }
        if (block instanceof JigTableBlock) {
            // A paired table spends two work beats instead of four per jig.
            // The locator spends the other two in parallel on the next kit.
            int watts = (int) Electrical.watts(JigTableEntity.STEP_J, JigTableEntity.STEP);
            int ticks = JigTableEntity.STEP * (AssemblyModules.paired(note) ? 2 : 4);
            return batch(watts, AssemblyModules.item(note, 0), AssemblyModules.batchSize(note), ticks);
        }
        // The bed passes a clamped kit to the jig; it is a second load, not a second output.
        if (block instanceof LocatorTableBlock)
            return power((int) Electrical.watts(JigTableEntity.STEP_J, JigTableEntity.STEP));
        if (block instanceof PickerArmBlock)
            return power(AssemblyClock.armWatts(AssemblyModules.fastGrip(note)));
        if (block instanceof SunwellBlock) return power(-SolarModules.rating(note));
        if (block instanceof SteamGeneratorBlock)
            return SteamGeneratorBlock.maintenance(shell) ? NONE : power(-Electrical.STEAM_W);
        if (block instanceof MoonCellGeneratorBlock) return power(-Electrical.CELL_W);
        if (block instanceof RockCondenserBlock) return power(Electrical.ROCK_W);
        if (block instanceof CrystalPanBlock) return power(CrystalPanBlock.WATTS);
        if (block instanceof HydroHoistBlock) return power(HoistModules.plan(note).watts());
        if (block instanceof MagneticSeparatorBlock separator) {
            return batch(separator.ratedWatts(), net.minecraft.world.item.Items.REDSTONE, 1, MagneticSeparatorBlock.CYCLE);
        }
        if (block instanceof ContinuousCasterBlock caster) {
            // Dimension for the cold start; only a working adjacent foundry
            // can bring the draw below this figure. Copper may also pass.
            return power(Math.clamp(note.number(0), 1, ChillRollBlock.MAX) * caster.ratedWatts());
        }
        if (block instanceof GearLatheBlock lathe) {
            int width = Math.clamp(note.number(0), 1, IndexingHeadBlock.MAX);
            return batch(width * lathe.ratedWatts(), ContentRegistry.STEEL_GEAR.get(),
                    width * GearLatheBlock.PAIR, GearLatheBlock.CYCLE);
        }
        if (block instanceof MineralMillBlock mill) return power(mill.ratedWatts());
        if (block instanceof WireMillBlock) {
            int heads = note.number(0);
            // Captured outer stands promise coils from strips, not the faster
            // loose-wire rate. Drawing and winding share the same spindle time.
            int payoffs = Math.clamp(note.number(2), 0, heads);
            if (payoffs > 0) {
                boolean shaft = note.number(1) == 1;
                int lanes = shaft ? 1 : payoffs;
                int drawW = (int) Electrical.watts(WireMillBlock.WORK_J, WireMillBlock.CYCLE);
                return batch(shaft ? 0 : drawW * lanes, ContentRegistry.MOTOR_COIL.get(), lanes, 2 * WireMillBlock.CYCLE);
            }
            // A captured water-only shaft drives one lane, not the entire head bank.
            if (note.number(1) == 1)
                return heads == 0 ? NONE : batch(0, ContentRegistry.MOTOR_COIL.get(), 1, WireMillBlock.CYCLE);
            int watts = (int) Electrical.watts(WireMillBlock.WORK_J, WireMillBlock.CYCLE);
            return heads > 0 ? batch(heads * watts, ContentRegistry.MOTOR_COIL.get(), heads, WireMillBlock.CYCLE)
                    : power(watts);
        }
        if (block instanceof SwageBlock) return power((int) Electrical.watts(SwageBlock.WORK_J, SwageBlock.CYCLE));
        if (block instanceof PoweredMineBlock) return power(Electrical.MINE_W);
        if (block instanceof AmethystCollectorBlock) return power(Electrical.GROWTH_W);
        return power(WaterModules.rating(shell, note));
    }
}
