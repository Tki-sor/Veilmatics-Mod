package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.LotTicket;
import io.github.tki_sor.veilmatics.simulation.PairIndex;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/// Ordinary machines and loose conveyor fittings. Never copy an existing
/// state wholesale: a single live block state can embody a whole batch.
/// Barrel contents, cell charge, fuel, work in progress and in-flight
/// parcels aren't even queried by this adapter.
final class FactoryModules implements ModuleRule {
    @Override public boolean matches(BlockState live) {
        var b = live.getBlock();
        return b instanceof AqueductBlock || b instanceof AqueductBlock.Divider || b instanceof AqueductBlock.Pier || b instanceof VoxelPlantBlock || b instanceof CellDockBlock || b instanceof CellRackBlock || b instanceof MoonCarouselBlock
                || b instanceof IndustrialAnalyzerBlock || b instanceof SampleCarouselBlock || b instanceof PhaseLensBlock
                || b instanceof SampleTrackBlock
                || b instanceof CanopyOpticBlock
                || b instanceof MechanicalPressBlock || b instanceof ElectricWorkshopBlock
                || b instanceof AlloyFurnaceBlock || b instanceof MoonInfuserBlock
                || b instanceof MoonResonatorBlock || b instanceof SteamGeneratorBlock
                || b instanceof CrystalRetortBlock || b instanceof CrystalBedBlock
                || b instanceof PulpScreenBlock
                || b instanceof CoppiceMillBlock || b instanceof CoppiceBedBlock
                || b instanceof RockCondenserBlock || b instanceof MeteredFeederBlock
                || b instanceof SluiceBlock || b instanceof PoweredMineBlock || b instanceof LodeGaugeBlock
                || b instanceof AmethystCollectorBlock || b instanceof MineralMillBlock
                || b instanceof AnnealingRollBlock || b instanceof CoolingHoodBlock || b instanceof DraughtDuctBlock || b instanceof OpticalSpindleBlock
                || b instanceof AlternatorBlock || b instanceof RotorBedBlock || b instanceof RotorTakeoffBlock || b instanceof FieldCoilBlock
                || b instanceof WireMillBlock || b instanceof StripPayoffBlock || b instanceof WindingHeadBlock || b instanceof ToolRackBlock
                || b instanceof CarbonHeadBlock || b instanceof CastingTroughBlock || b instanceof CastingDiverterBlock
                || b instanceof FormingDieBlock || b instanceof SwageBlock || b instanceof ThermopileBlock
                || b instanceof RecoverySluiceBlock || b instanceof HeatBridgeBlock || b instanceof RecuperatorBlock
                || b instanceof ImpulseTurbineBlock || b instanceof ExhaustTurbineBlock || b instanceof SteamDrumBlock
                || b instanceof SteamDuctBlock || b instanceof ReturnCasingBlock || b instanceof DraftStackBlock
                || b instanceof TransportBlock.Belt
                || b instanceof TransportBlock.Splitter || b instanceof PairingDrumBlock
                || b instanceof LotGateBlock || b instanceof MergeGateBlock || b instanceof SpurArmBlock || b instanceof RollStandBlock
                || live.is(ContentRegistry.CHUTE.get())
                || live.is(Blocks.BARREL);
    }

    @Override public BlockState shell(BlockState live) {
        if(live.getBlock() instanceof AqueductBlock)return AqueductBlock.plan(live);
        if(live.getBlock() instanceof AqueductBlock.Divider)return keep(live,HORIZONTAL_FACING);
        var b = live.getBlock();
        if (b instanceof VoxelPlantBlock part) return part.planState(live);
        if (b instanceof OpticalSpindleBlock) return keep(live,OpticalSpindleBlock.IN,OpticalSpindleBlock.OUT);
        if (b instanceof MergeGateBlock) return keep(live, HORIZONTAL_FACING, MergeGateBlock.MODE);
        if (b instanceof SpurArmBlock) return keep(live, HORIZONTAL_FACING, SpurArmBlock.CAM);
        if (b instanceof RollStandBlock) return keep(live, HORIZONTAL_FACING, RollStandBlock.FINISH);
        if (b instanceof TransportBlock)
            return keep(live, HORIZONTAL_FACING, TransportBlock.UPGRADED, TransportBlock.SLOPE);
        if (b instanceof MechanicalPressBlock)
            return keep(live, HORIZONTAL_FACING, MechanicalPressBlock.UPGRADED);
        if (b instanceof ElectricWorkshopBlock)
            return keep(live, HORIZONTAL_FACING, ElectricWorkshopBlock.RECIPE, ElectricWorkshopBlock.ASSEMBLY_RECIPE);
        if (b instanceof MoonInfuserBlock)
            return keep(live, HORIZONTAL_FACING, MoonInfuserBlock.UPGRADED, property(live,"role"));
        if (b instanceof SteamGeneratorBlock)
            return keep(live, HORIZONTAL_FACING, property(live,"charcoal_first"), property(live,"drain_only"));
        if (b instanceof MeteredFeederBlock)
            return keep(live, HORIZONTAL_FACING, MeteredFeederBlock.BATCH, property(live,"filter"), property(live,"restock"));
        if (b instanceof SluiceBlock) return keep(live, SluiceBlock.UNPACK, property(live,"sift"));
        if (b instanceof LodeGaugeBlock) return keep(live, LodeGaugeBlock.FACING);
        if (b instanceof PoweredMineBlock)
            return keep(live, HORIZONTAL_FACING, PoweredMineBlock.REAR_BORE, PoweredMineBlock.SORTING, PoweredMineBlock.SORTING_ROUTE);
        if (b instanceof RiffleBlock) return keep(live, HORIZONTAL_FACING, PoweredMineBlock.SORTING_ROUTE);
        if (b instanceof RecoverySluiceBlock)
            return keep(live,HORIZONTAL_FACING,RecoverySluiceBlock.OUTLET);
        if (b instanceof AmethystCollectorBlock) return keep(live, AmethystCollectorBlock.INTAKE);
        if (b instanceof SteamDrumBlock) return keep(live, HORIZONTAL_FACING, SteamDrumBlock.POLICY);
        if (b instanceof CellRackBlock || b instanceof MoonCarouselBlock || b instanceof DraftStackBlock)
            return b.defaultBlockState();
        if (b instanceof CanopyOpticBlock) return keep(live, CanopyOpticBlock.HUB);
        if (b instanceof CellDockBlock || b instanceof ReturnCasingBlock || b instanceof SampleCarouselBlock || b instanceof PhaseLensBlock) return live;
        if (b instanceof SteamDuctBlock) return keep(live, SteamDuctBlock.CLOSED);
        if (b instanceof CrystalBedBlock || b instanceof CoppiceBedBlock || b instanceof PulpScreenBlock
                || b instanceof SampleTrackBlock)
            return keep(live, BlockStateProperties.UP, BlockStateProperties.DOWN,
                BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST);
        if (b instanceof RotorTakeoffBlock || b instanceof FieldCoilBlock || live.is(Blocks.BARREL) || b instanceof StripPayoffBlock || b instanceof WindingHeadBlock) return keep(live, BlockStateProperties.FACING);
        return keep(live, HORIZONTAL_FACING);
    }

    private static net.minecraft.world.level.block.state.properties.Property<?> property(BlockState live, String key) {
        return java.util.Objects.requireNonNull(live.getBlock().getStateDefinition().getProperty(key), key);
    }

    private static boolean sample(BlockState state) {
        return state.getBlock() instanceof TransportBlock.Belt
                || state.getBlock() instanceof TransportBlock.Splitter || state.getBlock() instanceof LotGateBlock
                || state.is(ContentRegistry.CHUTE.get());
    }

    @Override public boolean complete(Source source) {
        if (source.live().getBlock() instanceof SalvageBenchBlock)
            return SalvageBenchBlock.valid(SalvageBenchBlock.selection(source.level(), source.pos()));
        var element = source.live().getBlock();
        if (element instanceof SwageBlock) {
            var ports = MachinePorts.resolve(source.level(),source.pos(),source.live());
            for (var die : SwageBlock.Die.values()) {
                var face = ports.side(die.output);
                if (!face.getAxis().isHorizontal()) continue;
                var position = source.pos().relative(face);
                var tool = PowerCableBlock.loaded(source.level(),position);
                if (tool == null || FormingDieBlock.attached(tool,face) && !source.inside(position)) return false;
            }
        } else if (element instanceof FormingDieBlock) {
            var inward = source.live().getValue(FormingDieBlock.FACING);
            var position = source.pos().relative(inward);
            var press = PowerCableBlock.loaded(source.level(),position);
            if (press == null) return false;
            if (press.getBlock() instanceof SwageBlock) {
                var ports = MachinePorts.resolve(source.level(),position,press);
                if ((ports.side(MachinePorts.Role.PRODUCT) == inward.getOpposite() || ports.side(MachinePorts.Role.BYPRODUCT) == inward.getOpposite())
                        && !source.inside(position)) return false;
            }
        }
        if (element instanceof VoxelPlantBlock) {
            var shape = VoxelPlant.read(source.level(),source.pos());
            if (!shape.formed()) return shape.phase() == VoxelPlant.Phase.NO_CORE;
            return shape.core() != null && source.inside(shape.core())
                    && (!source.pos().equals(shape.core()) || shape.parts().keySet().stream().allMatch(source::inside));
        }
        boolean paper = element instanceof TimberMillBlock || element instanceof PulpScreenBlock;
        boolean crusher = element instanceof OreCrusherBlock;
        boolean sluice = element instanceof RiffleBlock || element instanceof RecoverySluiceBlock;
        boolean orchard = element instanceof CoppiceMillBlock || element instanceof CoppiceBedBlock;
        boolean bank = element instanceof SampleCarouselBlock || element instanceof SampleTrackBlock;
        if (bank || paper || crusher || sluice || orchard || element instanceof CrystalRetortBlock || element instanceof CrystalBedBlock) {
            var shape = sluice ? RecoverySluiceBlock.LINE : crusher ? CrusherRollBlock.TRAIN : bank ? SampleTrackBlock.BANK : paper ? TimberMillBlock.CROWN
                    : orchard ? CoppiceBedBlock.ORCHARD : CrystalBedBlock.GARDEN;
            var garden = shape.read(source.level(), source.pos());
            if (garden.status() == PlantShape.Status.EMPTY) return true;
            if (sluice && RecoverySluiceBlock.length(garden, p -> PowerCableBlock.loaded(source.level(), p)) < 0) return false;
            if (!garden.active() || garden.owner() == null || !source.inside(garden.owner())) return false;
            return !garden.owner().equals(source.pos()) || garden.parts().stream().allMatch(source::inside);
        }
        if (!(source.live().getBlock() instanceof TransportBlock)) return true;
        return TransportBlockEntity.present(source.level(), source.pos()) instanceof TransportBlockEntity t
                && t.getBlockState() == source.live() && t.parcelSize() >= 0 && t.parcelSize() <= 64
                && t.parcelSize() != 1 && (t.parcelSize() == 0 || t.filterKey() != null);
    }

    /// Recovery never opens a container (including an unrolled vanilla loot
    /// table) and never unwraps a named, locked or mod-decorated crate.
    static boolean plainBarrel(Source source) {
        if (!clearHoist(source) || source.live().getValueOrElse(BlockStateProperties.OPEN, false)
                || !(TransportBlockEntity.present(source.level(), source.pos()) instanceof BarrelBlockEntity barrel)
                || barrel.getBlockState() != source.live() || barrel.getLootTable() != null
                || barrel.isLocked() || barrel.hasCustomName() || !barrel.isEmpty()) return false;
        if (!barrel.components().isEmpty()) return false;
        // 26.4 also writes an empty components map for a completely
        // plain barrel. Reading getPersistentData() can leave a second
        // empty map. Neither can carry interesting data or be guessed
        // from the inventory; reject every unknown or nonempty value.
        var fields = barrel.saveWithoutMetadata(source.level().registryAccess());
        for (String key : fields.keySet()) {
            var value = fields.get(key);
            if ("Items".equals(key) && value instanceof ListTag items && items.isEmpty()) continue;
            if (("components".equals(key) || "NeoForgeData".equals(key))
                    && value instanceof CompoundTag tags && tags.isEmpty()) continue;
            return false;
        }
        return true;
    }

    /// Empty hooks can still be out on the approach to a warehouse. Only
    /// dismantle a berth with the corresponding idle head in the work order.
    static boolean clearHoist(Source source) {
        var world = source.level();
        var bay = source.pos();
        // The original one-cell clearance is always protected. Also
        // include deeper berths while a runway crosses the selection.
        for (int i = HoistChain.SHALLOW + 1; i <= HoistChain.DEEP; i++) {
            var high = bay.above(i);
            if (source.inside(high) || !world.isInWorldBounds(high)) continue;
            if (world.getBlockState(high).getBlock() instanceof CraneRailBlock
                    && CraneStopBlock.depth(world.getBlockState(high.above())) == i) return false;
        }
        var rail = bay.above(2);
        if (!source.inside(rail)) {
            var lift = world.getBlockState(rail).getBlock();
            if (lift instanceof BridgeCraneBlock || lift instanceof CraneRailBlock) return false;
        }
        if (!source.inside(bay.above())
                && world.getBlockState(bay.above()).getBlock() instanceof RopewayStationBlock) return false;
        for (var side : Direction.Plane.HORIZONTAL) {
            var position = bay.relative(side);
            if (source.inside(position)) continue;
            var station = PowerCableBlock.loaded(world, position);
            if (station == null || station.getBlock() instanceof RopewayStationBlock
                    && station.getValue(RopewayStationBlock.FACING) == side) return false;
        }
        return true;
    }

    @Override public boolean removable(Source source) {
        var part=source.level().getBlockState(source.pos()).getBlock();
        if(part instanceof AqueductBlock)return source.level().getBlockEntity(source.pos()) instanceof AqueductCell c && c.stored()==0;
        if(part instanceof AqueductBlock.Pier||part instanceof AqueductBlock.Divider)return true;
        var state = source.live();
        if (state.is(Blocks.BARREL)) return plainBarrel(source);
        if (state.getBlock() instanceof FormingDieBlock) return !state.getValue(FormingDieBlock.ACTIVE) && complete(source);
        if (state.getBlock() instanceof CellDockBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof CellDockEntity dock
                    && dock.getBlockState() == state && dock.clearForRemoval();
        if (state.getBlock() instanceof CellRackBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof CellRackBlock.Shelf shelf
                    && shelf.getBlockState() == state && shelf.seats() == 0;
        if (state.getBlock() instanceof MoonCarouselBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof MoonCarouselBlock.Rotor wheel
                    && wheel.getBlockState() == state && wheel.seats() == 0
                    && wheel.progress(source.level().getGameTime(), 0) == 1;
        if (state.getBlock() instanceof SampleCarouselBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof SampleCarouselEntity table
                    && table.getBlockState() == state && table.clearForRemoval();
        if (state.getBlock() instanceof IndustrialAnalyzerBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof AnalyzerEntity lab
                    && lab.getBlockState() == state && lab.clearForRemoval();
        if (state.getBlock() instanceof RollStandBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof RollStandBlock.Spindle spindle
                    && spindle.getBlockState() == state && spindle.joules() == 0
                    && TransportBlockEntity.present(source.level(), source.pos().below()) instanceof TransportBlockEntity tray
                    && !tray.loadedTray();
        if (state.getBlock() instanceof MergeGateBlock) return true;
        if (state.getBlock() instanceof SpurArmBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof SpurArmEntity arm
                    && arm.getBlockState() == state;
        if (state.getBlock() instanceof TransportBlock.Belt && !source.inside(source.pos().above())
                && BeltCrown.fits(source.level().getBlockState(source.pos().above()), state)) return false;
        if (state.getBlock() instanceof MechanicalPressBlock)
            return state.getValue(MechanicalPressBlock.PROGRESS) == PressRule.EMPTY;
        if (state.getBlock() instanceof TransportBlock.Belt || state.getBlock() instanceof TransportBlock.Splitter
                || state.is(ContentRegistry.CHUTE.get()))
            return !state.getValue(TransportBlock.OCCUPIED)
                    && TransportBlockEntity.present(source.level(), source.pos()) instanceof TransportBlockEntity tray
                    && tray.getBlockState() == state && !tray.loadedTray();
        return false;
    }

    @Override public Note read(Source source) {
        if(source.live().getBlock() instanceof VoxelPlantBlock){
            var body=VoxelPlant.read(source.level(),source.pos()).formed()?List.of(1):List.<Integer>of();
            if(source.live().getBlock() instanceof WarehouseBlock.Port
                    &&TransportBlockEntity.present(source.level(),source.pos()) instanceof WarehouseGate gate
                    &&gate.sample()!=Items.AIR)
                return new Note(body,List.of(BuiltInRegistries.ITEM.getKey(gate.sample())));
            return body.isEmpty()?Note.EMPTY:new Note(body,List.of());
        }

        if (source.live().getBlock() instanceof SalvageBenchBlock) {
            int order = SalvageBenchBlock.selection(source.level(), source.pos());
            return order == 0 ? Note.EMPTY : Note.of(order);
        }
        if (source.live().getBlock() instanceof TimberMillBlock) {
            int screens = TimberMillBlock.screens(source.level(), source.pos());
            return screens <= 0 ? Note.EMPTY : Note.of(screens);
        }
        if (source.live().getBlock() instanceof CrystalRetortBlock || source.live().getBlock() instanceof CoppiceMillBlock) {
            var shape = source.live().getBlock() instanceof CoppiceMillBlock ? CoppiceBedBlock.ORCHARD : CrystalBedBlock.GARDEN;
            var grove = shape.read(source.level(), source.pos());
            int beds = source.live().getBlock() instanceof CoppiceMillBlock
                    ? CoppiceMillBlock.canopies(grove) : grove.parts().size();
            return beds == 0 ? Note.EMPTY : Note.of(beds);
        }
        var live = source.live();
        var b = live.getBlock();
        if (b instanceof BucketDockBlock) {
            return source.level().getBlockEntity(source.pos()) instanceof ProcessBuffer buffer
                    ? Note.of(buffer.recipe() & BucketDockBlock.PROGRAM) : Note.EMPTY;
        }
        if (b instanceof OpticalPolisherBlock && source.ports()!=null) return OpticalLine.sketch(source);
        if (b instanceof GlassKilnBlock || b instanceof AnnealingRollBlock || b instanceof CoolingHoodBlock || b instanceof DraughtDuctBlock || b instanceof WindingHeadBlock)
            return WetBlueprint.rolls(source);
        if (b instanceof ContinuousCasterBlock) {
            int rack = ChillRollBlock.rack(source.level(), source.pos(), source::inside);
            boolean cap = source.inside(source.pos().above()) && ContinuousCasterBlock.carbon(source.level(), source.pos());
            return Note.of(ChillRollBlock.size(rack), cap ? 1 : 0);
        }
        if (b instanceof GearLatheBlock) {
            int rack = IndexingHeadBlock.rack(source.level(), source.pos(), source::inside);
            return Note.of(IndexingHeadBlock.size(rack));
        }
        if (b instanceof WireMillBlock) {
            int heads = WindingHeadBlock.sockets(source.level(), source.pos());
            int count = 0, payoffs = 0;
            for (var side : Direction.values()) {
                if ((heads & 1 << side.ordinal()) == 0 || !source.inside(source.pos().relative(side))) continue;
                count++;
                if (source.inside(source.pos().relative(side, 2)) && StripPayoffBlock.fitted(source.level(),source.pos(),side)) payoffs++;
            }
            return Note.of(count, PowerModules.wheelOnly(source) ? 1 : 0, payoffs);
        }
        if (b instanceof RollStandBlock) {
            var bed = source.pos().below();
            return Note.of(source.inside(bed) && source.level().getBlockState(bed).getValueOrElse(TransportBlock.UPGRADED, false) ? 1 : 0);
        }
        if (b instanceof MechanicalPressBlock)
            return Note.of(0, live.getValue(MechanicalPressBlock.UPGRADED) ? 1 : 0, PowerModules.pressWatts(source));
        if (b instanceof ElectricWorkshopBlock) {
            int locked = live.getValueOrElse(ElectricWorkshopBlock.RECIPE, live.getValueOrElse(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 0));
            return Note.of(locked, 0);
        }
        if (sample(live) || b instanceof PairingDrumBlock) {
            var node = (TransportBlockEntity) TransportBlockEntity.present(source.level(), source.pos());
            if (node == null) throw new IllegalArgumentException("Missing conveyor");
            if (b instanceof PairingDrumBlock) {
                var ratio = node.indexPlate();
                return Note.of(ratio.brass(), ratio.enamel());
            }
            var key = node.filterKey();
            if (key == null && b instanceof TransportBlock.Belt) return Note.EMPTY;
            return new Note(List.of(node.parcelSize(), b instanceof LotGateBlock ? node.ticket().goal() : node.indexMask()),
                    key == null ? List.of() : List.of(key));
        }
        if (b instanceof ReturnCasingBlock) {
            return Note.of(ReturnCasingBlock.external(source.level(),source.pos(),live,source::inside));
        }
        if (b instanceof SteamDuctBlock) {
            int ends = 0;
            for (var side : Direction.values()) {
                var p = source.pos().relative(side);
                if (source.inside(p)) continue;
                var adjacent = PowerCableBlock.loaded(source.level(), p);
                if (adjacent != null && SteamDuctBlock.socket(source.level(), p, adjacent, side.getOpposite()))
                    ends |= bit(side);
            }
            return Note.of(ends);
        }
        return Note.EMPTY;
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        if (shell.getBlock() instanceof MechanicalPressBlock && shell.getValue(MechanicalPressBlock.UPGRADED))
            return List.of(new Cost(ContentRegistry.MOON_STEEL.get()));
        if (shell.getValueOrElse(TransportBlock.UPGRADED, false) || shell.getValueOrElse(MoonInfuserBlock.UPGRADED, false))
            return List.of(new Cost(ContentRegistry.MOON_DRIVE.get()));
        return List.of();
    }

    @Override public int sockets(BlockState shell, Note note) {
        var b = shell.getBlock();
        if (b instanceof ReturnCasingBlock) return note.number(0);
        if (b instanceof SteamDuctBlock) return note.number(0);
        if (b instanceof SpurArmBlock || b instanceof MergeGateBlock || b instanceof PhaseLensBlock
                || b instanceof CanopyOpticBlock)
            return bit(Direction.DOWN);
        if (b instanceof RollStandBlock) {
            var front = shell.getValue(HORIZONTAL_FACING);
            return bit(Direction.UP) | bit(Direction.DOWN) | bit(front.getClockWise()) | bit(front.getCounterClockWise());
        }
        if (b instanceof TransportBlock) {
            var front = TransportBlock.output(shell);
            if (b instanceof TransportBlock.Splitter && SplitIndex.valid(note.number(1))) {
                int exits = bit(front.getOpposite());
                for (int i = 0; i < 3; i++)
                    if ((note.number(1) & (1 << i)) != 0) exits |= bit(SplitIndex.side(front, i));
                return exits;
            }
            int mask = bit(front);
            if (!(b instanceof PairingDrumBlock)) mask |= bit(front.getOpposite());
            if (b instanceof PairingDrumBlock || b instanceof TransportBlock.Splitter)
                mask |= bit(front.getClockWise()) | bit(front.getCounterClockWise());
            return mask;
        }
        if (b instanceof FormingDieBlock) {
            var face = shell.getValue(FormingDieBlock.FACING);
            return bit(face) | bit(face.getOpposite());
        }
        if (b instanceof MeteredFeederBlock) {
            var front = shell.getValue(HORIZONTAL_FACING);
            return bit(front) | bit(front.getOpposite());
        }
        return 0;
    }

    @Override public BlockState place(Site site) {
        var state = site.state();
        if(state.getBlock() instanceof RollStandBlock)
            return state.setValue(RollStandBlock.FITTED,true);
        // A plan buys a bare rope. The destination, never the blueprint,
        // supplies the actual water the installed rope may contain.
        if(state.getBlock() instanceof KelpFarm.Line)
            state=state.setValue(KelpFarm.WET,KelpFarm.Line.sourceAt(site.level(),site.pos()));
        if (state.getBlock() instanceof OpticalSpindleBlock) {
            var out=state.getValue(OpticalSpindleBlock.OUT);
            var next=site.pos().relative(out);
            var mate=site.planned(next);
            if (mate==null && !site.inside(next)) mate=PowerCableBlock.loaded(site.level(),next);
            return state.setValue(OpticalSpindleBlock.COUPLED,OpticalSpindleBlock.takes(mate,out));
        }
        if (state.getBlock() instanceof VoxelPlantBlock && site.note().number(0) == 1) {
            int joined = 0;
            for (var side : Direction.values()) {
                var other = site.planned(site.pos().relative(side));
                if (VoxelPlantBlock.structuralJoint(state,side,other)) joined |= bit(side);
            }
            var formed=VoxelPlantBlock.shell(state,true,joined);
            return ((VoxelPlantBlock)state.getBlock()).formSurface(formed,site.pos(),site::planned);
        }

        if (state.getBlock() instanceof DraftStackBlock)
            return DraftStackBlock.fitted(state,site.pos(),p -> {
                var part = site.planned(p);
                return part == null ? PowerCableBlock.loaded(site.level(),p) : part;
            });
        if (state.getBlock() instanceof GlassKilnBlock && site.ports()!=null)
            return GlassKilnBlock.fitted(state,site.ports());
        if (state.getBlock() instanceof PulpScreenBlock)
            return PulpScreenBlock.fitted(state, site::planned, site.pos());
        if (state.getBlock() instanceof CastingDiverterBlock)
            return state.setValue(CastingDiverterBlock.POWERED, false);
        if (state.getBlock() instanceof CastingTroughBlock)
            return CastingTroughBlock.connected(site.level(), site.pos(), state, site::planned);
        if (!(state.getBlock() instanceof SteamDuctBlock)) return state;
        for (var side : Direction.values()) {
            var p = site.pos().relative(side);
            var other = site.planned(p);
            boolean joined;
            if (other == null) {
                var old = PowerCableBlock.loaded(site.level(), p);
                joined = old != null && SteamDuctBlock.socket(site.level(), p, old, side.getOpposite());
            } else {
                var ports = site.plannedPorts(p);
                joined = other.getBlock() instanceof SteamDuctBlock
                        || ports != null && (other.getBlock() instanceof SteamGeneratorBlock
                        && ports.side(MachinePorts.Role.POWER_OUT) == side.getOpposite()
                        || (other.getBlock() instanceof ImpulseTurbineBlock || other.getBlock() instanceof SteamDrumBlock)
                        && ports.side(MachinePorts.Role.HEAT_IN) == side.getOpposite());
            }
            state = state.setValue(SteamDuctBlock.PROPERTY_BY_DIRECTION.get(side), joined);
        }
        return state;
    }

    @Override public ModuleIssue readiness(Site site) {
        return valid(site) ? WetBlueprint.readiness(site) : ModuleIssue.SUPPORT;
    }

    @Override public boolean valid(Site site) {
        if(site.state().getBlock() instanceof WarehouseBlock.Port){
            var note=site.note();
            return note.numbers().size()<=1 && (note.number(0)==0||note.number(0)==1) && note.ids().size()<=1
                    && (note.ids().isEmpty()||BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR)!=Items.AIR);
        }
        if (site.state().getBlock() instanceof SalvageBenchBlock)
            return site.note().ids().isEmpty() && site.note().numbers().size() <= 1
                    && SalvageBenchBlock.valid(site.note().number(0));
        if (site.state().getBlock() instanceof RecoverySluiceBlock)
            return RecoverySluiceBlock.length(RecoverySluiceBlock.LINE.plan(site.pos(), site::planned), site::planned) > 0;
        if (site.state().getBlock() instanceof CrusherRollBlock)
            return CrusherRollBlock.TRAIN.plan(site.pos(), site::planned).active();
        if (site.state().getBlock() instanceof CoolingHoodBlock) {
            var seat = site.pos().below();
            var support = site.planned(seat);
            if (support == null) support = PowerCableBlock.loaded(site.level(), seat);
            return support != null && support.getBlock() instanceof AnnealingRollBlock;
        }
        if (site.state().getBlock() instanceof CanopyOpticBlock) {
            var seat = site.pos().below();
            var support = site.planned(seat);
            if (support == null) support = PowerCableBlock.loaded(site.level(), seat);
            return support != null && (site.state().getValue(CanopyOpticBlock.HUB)
                    ? support.getBlock() instanceof CoppiceMillBlock
                    : support.getBlock() instanceof CoppiceBedBlock);
        }
        if (ConveyorRoute.overhead(site.state())) {
            var bed = site.pos().below();
            var support = site.planned(bed);
            return !BeltLayout.inHoistWay(site.level(), site.pos()) && BeltCrown.fits(site.state(),
                    support != null ? support : PowerCableBlock.loaded(site.level(), bed));
        }
        return true;
    }

    @Override public int conflict(Site site) {
        var block = site.state().getBlock();
        if (block instanceof VoxelPlantBlock) {
            int blocked = 0;
            for (var side : Direction.values()) {
                var neighbor = site.pos().relative(side);
                if (site.inside(neighbor) || site.level().isOutsideBuildHeight(neighbor)) continue;
                var old = PowerCableBlock.loaded(site.level(),neighbor);
                if (old == null || old.getBlock() instanceof VoxelPlantBlock) blocked |= bit(side);
            }
            return blocked;
        }
        if (block instanceof ReturnCasingBlock)
            return ReturnCasingBlock.external(site.level(),site.pos(),site.state(),site::inside)
                    & ~ModuleRule.turn(site.note().number(0),site.rotation());
        if (block instanceof GlassKilnBlock || block instanceof AnnealingRollBlock || block instanceof CoolingHoodBlock
                || block instanceof DraughtDuctBlock || block instanceof DraftStackBlock || block instanceof WindingHeadBlock)
            return WetBlueprint.crossings(site.level(), site.pos(), site.state(), site.ports(), site::inside);
        if (block instanceof SampleTrackBlock || block instanceof SampleCarouselBlock) {
            int blocked = 0;
            for (var side : Direction.values()) {
                if (block instanceof SampleCarouselBlock && !side.getAxis().isHorizontal()) continue;
                var adjacent = site.pos().relative(side);
                if (site.inside(adjacent) || !site.level().isInWorldBounds(adjacent)) continue;
                var old = PowerCableBlock.loaded(site.level(), adjacent);
                if (old == null || old.getBlock() instanceof SampleTrackBlock
                        || block instanceof SampleTrackBlock && side.getAxis().isHorizontal()
                            && old.getBlock() instanceof SampleCarouselBlock) blocked |= bit(side);
            }
            return blocked;
        }
        if (block instanceof PulpScreenBlock || block instanceof TimberMillBlock) {
            int blocked = 0;
            for (var side : Direction.values()) {
                if (block instanceof TimberMillBlock && side != Direction.UP) continue;
                var near = site.pos().relative(side);
                if (site.inside(near) || !site.level().isInWorldBounds(near)) continue;
                var old = PowerCableBlock.loaded(site.level(), near);
                if (old == null || PulpScreenBlock.joins(old, side)) blocked |= bit(side);
            }
            return blocked;
        }
        boolean orchard = block instanceof CoppiceMillBlock || block instanceof CoppiceBedBlock;
        boolean rack = block instanceof CrystalBedBlock || block instanceof CoppiceBedBlock;
        if (orchard || rack || block instanceof CrystalRetortBlock) {
            int joins = 0;
            for (var side : Direction.values()) {
                var next = site.pos().relative(side);
                if (site.inside(next) || !site.level().isInWorldBounds(next)) continue;
                var old = PowerCableBlock.loaded(site.level(), next);
                if (old == null || (orchard
                        ? old.getBlock() instanceof CoppiceBedBlock || rack && old.getBlock() instanceof CoppiceMillBlock
                        : old.getBlock() instanceof CrystalBedBlock || rack && old.getBlock() instanceof CrystalRetortBlock))
                    joins |= bit(side);
            }
            return joins;
        }
        if (!(site.state().getBlock() instanceof SteamDuctBlock)) return 0;
        int allowed = ModuleRule.turn(site.note().number(0), site.rotation());
        int conflict = 0;
        for (var side : Direction.values()) {
            var p = site.pos().relative(side);
            if (site.inside(p) || (allowed & bit(side)) != 0) continue;
            var neighbor = PowerCableBlock.loaded(site.level(), p);
            if (neighbor != null && SteamDuctBlock.socket(site.level(), p, neighbor, side.getOpposite()))
                conflict |= bit(side);
        }
        return conflict;
    }

    @Override public boolean install(Site site) {
        if(site.state().getBlock() instanceof WarehouseBlock.Port){
            var note=site.note();
            if(!valid(site)||!(TransportBlockEntity.present(site.level(),site.pos()) instanceof WarehouseGate gate)||!gate.empty())return false;
            if(!note.ids().isEmpty())gate.sample(BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElseThrow());
            return true;
        }
        if (site.state().getBlock() instanceof SalvageBenchBlock) {
            int order = site.note().number(0);
            return order == 0 || SalvageBenchBlock.change(site.level(), site.pos(), order);
        }
        var state = site.state();
        var note = site.note();
        if (state.getBlock() instanceof TransportBlock.Belt && note.ids().isEmpty()) return true;
        if (!sample(state) && !(state.getBlock() instanceof PairingDrumBlock)) return true;
        if (!(TransportBlockEntity.present(site.level(), site.pos()) instanceof TransportBlockEntity node)
                || node.loadedTray()) return false;
        if (state.getBlock() instanceof PairingDrumBlock) {
            var setting = new PairIndex(note.number(0), note.number(1), 0);
            node.indexPlate(site.level(), setting);
            return node.indexPlate().equals(setting);
        }
        if (state.getBlock() instanceof TransportBlock.Splitter && note.number(1) != 0) {
            return note.ids().isEmpty() && note.number(0) == 0 && node.indexOutlets(site.level(), note.number(1));
        }
        if (!node.restoreFilter(note.id(0), note.number(0))) return false;
        if (state.getBlock() instanceof LotGateBlock) {
            var ticket = LotTicket.PARKED.preset(note.number(1));
            node.program(site.level(), ticket, note.id(0));
            return node.ticket().equals(ticket);
        }
        return true;
    }

    @Override public void ready(Site site) {
        var server = site.level();
        var p = site.pos();
        var state = server.getBlockState(p);
        if (state.getBlock() instanceof SampleTrackBlock || BeltSeam.sample(state)) {
            SampleTrackBlock.BANK.changed(server, p);
            if (state.getBlock() instanceof SampleTrackBlock) {
                var connected = SampleTrackBlock.connect(server, p, state);
                if (connected != state) server.setBlock(p, connected, net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
        }
        if (state.getBlock() instanceof CrystalBedBlock || state.getBlock() instanceof CrystalRetortBlock)
            CrystalBedBlock.GARDEN.changed(server, p);
        if (state.getBlock() instanceof CoppiceBedBlock || state.getBlock() instanceof CoppiceMillBlock)
            CoppiceBedBlock.ORCHARD.changed(server, p);
        if (state.getBlock() instanceof PulpScreenBlock || state.getBlock() instanceof TimberMillBlock)
            TimberMillBlock.CROWN.changed(server, p);
        if (site.ports() == null) return;
        PowerCableBlock.refreshMachinePorts(server, p, state);
        FluidPipeBlock.refreshMachinePorts(server, p, state);
        SteamDuctBlock.renew(server, p, state);
    }
}
