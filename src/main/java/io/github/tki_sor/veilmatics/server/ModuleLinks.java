package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import java.util.HashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Survey the *seams*, not the contents. An output touching the flank of a
/// straight belt is a real merge in this factory, not cosmetic adjacency.
/// Do not create that junction at a new location unless the old line had it.
final class ModuleLinks {
    private ModuleLinks() {}
    private static final Direction[] FACES = Direction.values();

    static BlockPos neighbor(BlockPos p, BlockState state, Direction side) {
        var next = p.relative(side);
        return ConveyorGeometry.raisedEnd(state) == side ? next.above() : next;
    }

    private record Contact(BlockPos pos, BlockState state) {}

    /// Match lip to lip, not block to block. As in TransportBlockEntity.offer,
    /// a lower ramp is a candidate only through an empty cell. Never see a
    /// belt through a crate or across an unloaded chunk.
    private static @Nullable Contact contact(ServerLevel level, BlockPos lip, Direction side,
                                             Predicate<BlockPos> inside) {
        if (inside.test(lip)) return null;
        var other = PowerCableBlock.loaded(level, lip);
        if (other == null) return null;
        var back = side.getOpposite();
        if (!other.isAir())
            return ConveyorGeometry.raisedEnd(other) == back ? null : new Contact(lip, other);
        if (!side.getAxis().isHorizontal()) return null;
        var low = lip.below();
        if (inside.test(low)) return null;
        var ramp = PowerCableBlock.loaded(level, low);
        return ramp != null && ConveyorGeometry.raisedEnd(ramp) == back ? new Contact(low, ramp) : null;
    }

    static boolean mandatory(MachinePorts ports, Role role) {
        return switch (role) {
            case FEED, PRODUCT, POWER_OUT, BYPRODUCT -> true;
            case POWER -> ports.type() != PortStencil.PUMP;
            case WATER -> ports.type() != PortStencil.FURNACE;
            case FUEL -> ports.type() == PortStencil.BLAST;
            case SHAFT -> ports.type() == PortStencil.HOIST || ports.type() == PortStencil.PAN;
            case MEDIUM -> ports.type() == PortStencil.ELECTROLYSIS;
            default -> false;
        };
    }

    private static boolean warehouse(BlockState state) {
        return WorksCrateBlock.accepts(state) || state.is(Blocks.CHEST) || state.is(Blocks.HOPPER)
                || state.is(Blocks.CRAFTER) || state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE)
                || state.getBlock() instanceof TransferTrayBlock || state.getBlock() instanceof JigTableBlock
                || state.getBlock() instanceof BandingBlock || state.getBlock() instanceof StackerBlock
                || state.getBlock() instanceof StockGateBlock;
    }

    private static boolean exits(BlockState state, @Nullable MachinePorts ports, Direction face) {
        return exits(state, face, terminal(ports, Role.PRODUCT, face) || terminal(ports, Role.BYPRODUCT, face));
    }

    private static boolean exits(BlockState state, Direction face, boolean product) {
        var b = state.getBlock();
        if (b instanceof TransportBlock) return BeltSeam.sends(state, face);
        if (b instanceof MeteredFeederBlock) return state.getValue(MeteredFeederBlock.FACING) == face;
        if (BeltSeam.nozzle(state)) return BeltSeam.pointsAt(state, face);
        return product && !(b instanceof ShuttleValveBlock || b instanceof WeirBlock
                || b instanceof RefluxStillBlock || b instanceof RelayPumpBlock || b instanceof HeadRunnerBlock || b instanceof LavaLadleBlock);
    }

    /// One face mask per cell: inputs on a flat belt, battery sockets on a
    /// lunar rack or terminal. Share the same spatial index at capture and
    /// recall; neither placement rotation nor drawing needs another search.
    static byte[] deckContacts(ModuleNet.Report drawing) {
        var cells = drawing.cells();
        var in = new byte[cells.size()];
        var at = HashMap.<BlockPos, ModuleNet.Ink>newHashMap(cells.size());
        for (var ink : cells) at.put(ink.offset(drawing.span(), Rotation.NONE), ink);
        int products = (1 << Role.PRODUCT.ordinal()) | (1 << Role.BYPRODUCT.ordinal());
        for (int i = 0; i < cells.size(); i++) {
            var belt = cells.get(i);
            if (CellRackBlock.hardware(belt.shape())) {
                var pos = belt.offset(drawing.span(), Rotation.NONE);
                for (var side : FACES) {
                    var peer = at.get(pos.relative(side));
                    if (peer != null && CellRackBlock.joint(belt.shape(), peer.shape())) in[i] |= bit(side);
                }
                continue;
            }
            if (!(belt.shape().getBlock() instanceof TransportBlock.Belt)
                    || ConveyorGeometry.slope(belt.shape()) != TransportBlock.Slope.FLAT) continue;
            var pos = belt.offset(drawing.span(), Rotation.NONE);
            var exit = TransportBlock.output(belt.shape());
            for (var face : Direction.Plane.HORIZONTAL) {
                if (face == exit) continue;
                var toward = face.getOpposite();
                var lip = pos.relative(face);
                var from = at.get(lip);
                if (from == null) {
                    from = at.get(lip.below());
                    if (from == null || ConveyorGeometry.raisedEnd(from.shape()) != toward) continue;
                } else if (ConveyorGeometry.raisedEnd(from.shape()) == toward) continue;
                int roles = from.rolesOn(toward, Rotation.NONE);
                var shape = from.shape();
                if (shape.getBlock() instanceof TransportBlock && BeltSeam.sends(shape, toward)
                        || BeltSeam.pointsAt(shape, toward) || BeltSeam.dispenses(shape, toward, belt.shape())
                        || shape.getBlock() instanceof RopeLoaderBlock && shape.getValue(RopeLoaderBlock.FACING) == toward
                        && deliversFromAbove(at.get(lip.above()))
                        || (roles & products) != 0 && BeltSeam.supported(shape)
                        && !(shape.getBlock() instanceof LocatorTableBlock)
                        || toward == exit && pullsFrom(shape, toward)) in[i] |= bit(face);
            }
        }
        return in;
    }

    private static boolean deliversFromAbove(ModuleNet.@Nullable Ink ink) {
        return ink != null && ink.shape().getBlock() instanceof RopewayStationBlock;
    }

    /// Only a real store or dispenser can be tapped by a belt. In
    /// particular both assembly beds inherit TransferTrayBlock, but they
    /// explicitly opt out of TransportBlockEntity.storage.
    private static boolean pullsFrom(BlockState source, Direction toward) {
        var b = source.getBlock();
        if (b instanceof StockGateBlock) return source.getValue(StockGateBlock.SOURCE) != toward;
        return WorksCrateBlock.accepts(source) || source.is(Blocks.CHEST) || b instanceof WeighPanBlock
                || b instanceof BandingBlock || b instanceof StackerBlock
                || b instanceof TransferTrayBlock && !(b instanceof JigTableBlock || b instanceof LocatorTableBlock);
    }

    private static boolean enters(BlockState state, @Nullable MachinePorts ports, Direction face) {
        if (state.getBlock() instanceof TransportBlock) {
            var entering = face.getOpposite();
            return ConveyorGeometry.admits(state, entering,
                    ConveyorGeometry.slope(state) == TransportBlock.Slope.DOWN, entering == Direction.UP);
        }
        if (state.getBlock() instanceof MeteredFeederBlock)
            return state.getValue(MeteredFeederBlock.FACING) == face.getOpposite();
        if (ports != null && ports.type() != null) for (var role : ports.type().roles()) {
            if (ports.side(role) != face) continue;
            if (role == Role.FEED || role == Role.FUEL || role == Role.REAGENT || role == Role.CELL
                    || role == Role.MEDIUM && (ports.type() == PortStencil.ASSEMBLER || ports.type() == PortStencil.LOCATOR)
                    || role == Role.COOLING && ports.type() == PortStencil.FURNACE) return true;
        }
        return false;
    }

    private static boolean reaches(BlockState state, @Nullable MachinePorts ports, Direction face) {
        if (state.getBlock() instanceof TransportBlock) {
            if (state.getBlock() instanceof LandingHeadBlock || state.getBlock() instanceof PairingDrumBlock) return false;
            return face.getOpposite() == TransportBlock.output(state);
        }
        return enters(state, ports, face);
    }

    /// Exchange is not an item conveyor. Survey the copper contact and
    /// actual changer sockets, not any face of a neighboring machine.
    private static boolean wheelSocket(BlockState machine, @Nullable MachinePorts ports, Direction side) {
        var b = machine.getBlock();
        if (b instanceof MoonResonatorBlock) return machine.getValue(MoonResonatorBlock.FACING).getOpposite() == side;
        if (b instanceof MoonCellGeneratorBlock) return terminal(ports, Role.CELL, side);
        if (!(b instanceof MoonInfuserBlock)) return false;
        return terminal(ports, Role.CELL, side) && MoonInfuserBlock.inlet(machine, MoonCarouselBlock.cartridge(true)) == Role.CELL
                || terminal(ports, Role.FEED, side) && MoonInfuserBlock.inlet(machine, MoonCarouselBlock.cartridge(false)) == Role.FEED;
    }

    /// The same fitting on a bed is passive; only the cutter seat accepts power.
    private static boolean canopy(BlockState hood, Direction side, BlockState other, @Nullable MachinePorts ports) {
        if (!hood.getValue(CanopyOpticBlock.HUB))
            return side == Direction.DOWN && other.getBlock() instanceof CoppiceBedBlock;
        return side == Direction.DOWN ? other.getBlock() instanceof CoppiceMillBlock
                : side.getAxis().isHorizontal() && other.getBlock() instanceof MoonCellGeneratorBlock
                && terminal(ports, Role.POWER_OUT, side.getOpposite());
    }

    private static boolean optics(Direction side, BlockState neighbor, @Nullable MachinePorts ports) {
        return side == Direction.DOWN ? neighbor.getBlock() instanceof IndustrialAnalyzerBlock
                : side.getAxis().isHorizontal() && neighbor.getBlock() instanceof MoonCellGeneratorBlock
                && terminal(ports, Role.POWER_OUT, side.getOpposite());
    }

    /// Mirror FreightBay's physical storage contacts. No lock, inventory or
    /// current order is read while rotating a survey or estimating a paste.
    private static boolean stockBay(BlockState state) {
        return WorksCrateBlock.dock(state) || state.getBlock() instanceof PalletRackBlock;
    }

    static boolean dispatch(BlockState head, Direction side, BlockState other) {
        return head.getValue(FreightDispatcherBlock.FACING) == side
                ? other.getBlock() instanceof RopewayStationBlock && other.getValue(RopewayStationBlock.FACING) == side
                : stockBay(other) || other.getBlock() instanceof WeighPanBlock;
    }

    private static boolean draws(BlockState head, Direction side, BlockState other) {
        var out = head.getValue(DemandFeederBlock.FACING);
        if (out == side) return other.getBlock() instanceof TransportBlock.Belt
                && ConveyorGeometry.admits(other, side, false, false);
        return out.getOpposite() == side && (stockBay(other) || other.getBlock() instanceof StockCarouselBlock
                && other.getValue(StockCarouselBlock.FACING) == out);
    }

    private static boolean bay(BlockState arm, Direction side, BlockState other) {
        return side.getAxis().isHorizontal() && arm.getValue(StockCarouselBlock.FACING) != side && stockBay(other);
    }

    private static boolean exchange(BlockState dock, Direction side, BlockState other) {
        if (!side.getAxis().isHorizontal()) return false;
        var back = side.getOpposite();
        return BeltSeam.dispenses(dock, side, other) || BeltSeam.levelTrack(other, back)
                || other.getBlock() instanceof FreightHubBlock
                || other.getBlock() instanceof FreightGateBlock && other.getValue(FreightGateBlock.FACING) == back
                || other.getBlock() instanceof RopeLoaderBlock && other.getValue(RopeLoaderBlock.FACING) == back;
    }

    private static boolean pours(BlockState from, @Nullable MachinePorts origin, Direction side,
                                 BlockState to, @Nullable MachinePorts target) {
        if (!side.getAxis().isHorizontal()) return false;
        if (from.getBlock() instanceof CastingDiverterBlock && CastingDiverterBlock.branch(from) == side)
            return WorksCrateBlock.accepts(to) || to.is(Blocks.CHEST) || to.getBlock() instanceof TransferTrayBlock
                    || to.getBlock() instanceof WeighPanBlock || to.getBlock() instanceof TransportBlock.Belt
                    && ConveyorGeometry.admits(to, side, false, false);
        if (to.getBlock() instanceof CastingDiverterBlock)
            return from.getBlock() instanceof BlastFoundryBlock && terminal(origin, Role.PRODUCT, side)
                    && to.getValue(CastingTroughBlock.FACING) == side;
        if (from.getBlock() instanceof CastingTroughBlock || from.getBlock() instanceof CastingDiverterBlock) {
            if (from.getValue(CastingTroughBlock.FACING) != side) return false;
        } else if (!(from.getBlock() instanceof BlastFoundryBlock) || !terminal(origin, Role.PRODUCT, side)) return false;
        if (to.getBlock() instanceof CastingTroughBlock)
            return to.getValue(CastingTroughBlock.FACING) != side.getOpposite();
        return to.getBlock() instanceof ContinuousCasterBlock && terminal(target, Role.FEED, side.getOpposite());
    }

    static boolean goods(BlockState a, @Nullable MachinePorts aPorts, Direction side,
                                 BlockState b, @Nullable MachinePorts bPorts) {
        var back = side.getOpposite();
        if (a.getBlock() instanceof CastingTroughBlock || b.getBlock() instanceof CastingTroughBlock
                || a.getBlock() instanceof CastingDiverterBlock || b.getBlock() instanceof CastingDiverterBlock)
            return pours(a, aPorts, side, b, bPorts) || pours(b, bPorts, back, a, aPorts);
        if (a.getBlock() instanceof RestockGaugeBlock)
            return WorksCrateBlock.accepts(b) && a.getValue(RestockGaugeBlock.FACING) == side;
        if (b.getBlock() instanceof RestockGaugeBlock)
            return WorksCrateBlock.accepts(a) && b.getValue(RestockGaugeBlock.FACING) == back;
        if (a.getBlock() instanceof FreightDispatcherBlock) return dispatch(a, side, b);
        if (b.getBlock() instanceof FreightDispatcherBlock) return dispatch(b, back, a);
        // Only a mounted mine head can feed a lift. A side pan has its own
        // inlet: rotating its shell must not silently steal another well's brine.
        if (a.getBlock() instanceof HydroHoistBlock && b.getBlock() instanceof PoweredMineBlock)
            return terminal(aPorts, Role.SHAFT, side);
        if (b.getBlock() instanceof HydroHoistBlock && a.getBlock() instanceof PoweredMineBlock)
            return terminal(bPorts, Role.SHAFT, back);
        if (a.getBlock() instanceof CrystalPanBlock && b.getBlock() instanceof HydroHoistBlock)
            return terminal(aPorts, Role.SHAFT, side);
        if (b.getBlock() instanceof CrystalPanBlock && a.getBlock() instanceof HydroHoistBlock)
            return terminal(bPorts, Role.SHAFT, back);
        if (a.getBlock() instanceof CanopyOpticBlock) return canopy(a, side, b, bPorts);
        if (b.getBlock() instanceof CanopyOpticBlock) return canopy(b, back, a, aPorts);
        if (a.getBlock() instanceof PhaseLensBlock) return optics(side, b, bPorts);
        if (b.getBlock() instanceof PhaseLensBlock) return optics(back, a, aPorts);
        if (a.getBlock() instanceof CellRackBlock || b.getBlock() instanceof CellRackBlock)
            return CellRackBlock.joint(a, b);
        if (a.getBlock() instanceof CellDockBlock) return exchange(a, side, b);
        if (b.getBlock() instanceof CellDockBlock) return exchange(b, back, a);
        if (a.getBlock() instanceof MoonCarouselBlock) return wheelSocket(b, bPorts, back);
        if (b.getBlock() instanceof MoonCarouselBlock) return wheelSocket(a, aPorts, side);
        if (a.getBlock() instanceof DemandFeederBlock) return draws(a, side, b);
        if (b.getBlock() instanceof DemandFeederBlock) return draws(b, back, a);
        if (a.getBlock() instanceof StockCarouselBlock) return bay(a, side, b);
        if (b.getBlock() instanceof StockCarouselBlock) return bay(b, back, a);
        if (a.getBlock() instanceof SampleTrackBlock) return SampleTrackBlock.joint(side, b);
        if (b.getBlock() instanceof SampleTrackBlock) return SampleTrackBlock.joint(back, a);
        if (BeltSeam.sample(a)) {
            if (BeltSeam.sample(b)) return side.getAxis().isHorizontal()
                    && (a.getBlock() instanceof SampleCarouselBlock) != (b.getBlock() instanceof SampleCarouselBlock);
            if (b.getBlock() instanceof TransportBlock) return BeltSeam.sends(b, back)
                    || a.getBlock() instanceof SampleCarouselBlock && BeltSeam.levelTrack(b, side);
            if (b.getBlock() instanceof FreightGateBlock) return b.getValue(FreightGateBlock.FACING) == back;
            return b.getBlock() instanceof PickerArmBlock && exits(b, bPorts, back);
        }
        if (BeltSeam.sample(b)) return goods(b, bPorts, back, a, aPorts);
        if (a.getBlock() instanceof FreightHubBlock) return side.getAxis().isHorizontal()
                && b.getBlock() instanceof TransportBlock.Belt && ConveyorGeometry.slope(b) == TransportBlock.Slope.FLAT
                && TransportBlock.output(b) == back;
        if (b.getBlock() instanceof FreightHubBlock) return goods(b, bPorts, back, a, aPorts);
        if (a.getBlock() instanceof FreightGateBlock) return a.getValue(FreightGateBlock.FACING) == side
                && (b.getBlock() instanceof TransportBlock.Belt && ConveyorGeometry.admits(b, side, false, false)
                || stockBay(b)
                || bPorts != null && enters(b, bPorts, back));
        if (b.getBlock() instanceof FreightGateBlock) return goods(b, bPorts, back, a, aPorts);
        if (a.getBlock() instanceof TransportBlock && bPorts != null)
            return BeltSeam.meets(bPorts, back, a);
        if (b.getBlock() instanceof TransportBlock && aPorts != null)
            return BeltSeam.meets(aPorts, side, b);
        if (a.getBlock() instanceof LocatorTableBlock) {
            if (b.getBlock() instanceof LocatorTableBlock) return false;
            if (b.getBlock() instanceof JigTableBlock && terminal(aPorts, Role.PRODUCT, side)
                    && terminal(bPorts, Role.FEED, back)) return true;
            return (b.getBlock() instanceof PickerArmBlock || b.getBlock() instanceof TwinOutfeedBlock
                    || b.getBlock() instanceof JigTableBlock) && exits(b, bPorts, back)
                    && aPorts != null && (BeltSeam.socket(aPorts, side) & BeltSeam.IN) != 0;
        }
        if (b.getBlock() instanceof LocatorTableBlock) return goods(b, bPorts, back, a, aPorts);
        // An outfeed bolts directly to a die, not to an arbitrary goods
        // source. Do not treat a store abutting its input as an active pull.
        if (a.getBlock() instanceof TwinOutfeedBlock) {
            if (aPorts == null || b.getBlock() instanceof TwinOutfeedBlock) return false;
            if (aPorts.side(Role.FEED) == side) return b.getBlock() instanceof JigTableBlock && exits(b, bPorts, back);
            return exits(a, aPorts, side) && (enters(b, bPorts, back) || warehouse(b));
        }
        if (b.getBlock() instanceof TwinOutfeedBlock) return goods(b, bPorts, back, a, aPorts);
        return exits(a, aPorts, side) && (enters(b, bPorts, back) || warehouse(b))
                || exits(b, bPorts, back) && (enters(a, aPorts, side) || warehouse(a))
                || warehouse(a) && reaches(b, bPorts, back) || warehouse(b) && reaches(a, aPorts, side);
    }

    private static @Nullable MachinePorts ports(ServerLevel level, BlockPos p, BlockState state) {
        return PortStencil.of(state) == null ? null : MachinePorts.resolve(level, p, state);
    }

    /// The two identical trays on a cable line face away from the station.
    /// Only one discharges onto this belt. Survey its actual backstop without
    /// binding a copied station to a warehouse or querying any inventory.
    private static boolean ropeContact(ServerLevel level, BlockPos pos, BlockState state,
                                       Direction side, Contact next) {
        if (!(next.state.getBlock() instanceof RopeLoaderBlock)
                || !(state.getBlock() instanceof TransportBlock.Belt)
                || pos.getY() != next.pos.getY() || !side.getAxis().isHorizontal()) return false;
        var flow = TransportBlock.output(state);
        return switch (LiftModules.mouth(level, next.pos, next.state, side.getOpposite())) {
            case BeltSeam.IN -> flow == side && ConveyorGeometry.slope(state) == TransportBlock.Slope.FLAT;
            case BeltSeam.OUT -> ConveyorGeometry.takesFromMachine(state, pos, next.pos, flow.getOpposite());
            default -> false;
        };
    }

    static int contacts(Source source) {
        var state = source.live();
        if (!(state.getBlock() instanceof TransportBlock || state.getBlock() instanceof MeteredFeederBlock
                || state.getBlock() instanceof CastingTroughBlock
                || BeltSeam.sample(state) || state.getBlock() instanceof CellDockBlock
                || state.getBlock() instanceof FreightDispatcherBlock || state.getBlock() instanceof RestockGaugeBlock
                || state.getBlock() instanceof FreightHubBlock || BeltSeam.nozzle(state)
                || state.getBlock() instanceof PhaseLensBlock || state.getBlock() instanceof CanopyOpticBlock
                || state.getBlock() instanceof StockCarouselBlock || stockBay(state)
                || state.getBlock() instanceof CellRackBlock || state.getBlock() instanceof MoonCarouselBlock
                || state.getBlock() instanceof MoonResonatorBlock || warehouse(state) || source.ports() != null)) return 0;
        int result = 0;
        for (var side : FACES) {
            var next = contact(source.level(), neighbor(source.pos(), state, side), side, source.included());
            if (next != null && (goods(state, source.ports(), side,
                    next.state, ports(source.level(), next.pos, next.state))
                    || ropeContact(source.level(), source.pos(), state, side, next))) result |= bit(side);
        }
        return result;
    }

    static boolean joined(Source src, Direction face) {
        var next = src.pos().relative(face);
        if (src.inside(next)) return false;
        var state = PowerCableBlock.loaded(src.level(), next);
        return state != null && (PowerCableBlock.isConductor(state) || PipeCut.pipe(state)
                || state.getBlock() instanceof SteamDuctBlock || state.getBlock() instanceof HeatBridgeBlock);
    }

    /// Return the positions of the *actual compatible* connections, for the
    /// reveal after a move. Inventory contents never influence a boundary.
    static int joined(Site s, int sockets) {
        int connected = 0;
        for (var side : FACES) {
            if ((sockets & bit(side)) == 0) continue;
            var next = contact(s.level(), neighbor(s.pos(), s.state(), side), side, s::inside);
            if (next == null) continue;
            var to = next.pos;
            var other = next.state;
            var ports = s.ports();
            var b = s.state().getBlock();
            var neighborPorts = ports(s.level(), to, other);
            if (goods(s.state(), ports, side, other, neighborPorts)
                    || ropeContact(s.level(), s.pos(), s.state(), side, next)
                    || (PipeCut.pipe(s.state()) || ports != null && FluidPipeBlock.hasTerminal(s.state())
                    && FluidPipeBlock.terminal(s.state(), side, ports))
                    && FluidPipeBlock.inlet(s.level(), to, other, side.getOpposite())
                    || feeds(s.level(), to, s.state(), ports, side, other, neighborPorts)
                    || feeds(s.level(), s.pos(), other, neighborPorts, side.getOpposite(), s.state(), ports)
                    || b instanceof SteamDuctBlock && SteamDuctBlock.socket(s.level(), to, other, side.getOpposite())
                    || b instanceof CraneRailBlock && other.getBlock() instanceof CraneRailBlock)
                connected |= bit(side);
        }
        return connected;
    }

    /// A sleeve can touch two sources or two consumers, but the receipt must
    /// not claim a connection. Compare the faces only; an idle or open switch
    /// remains wired. No circuit walk, energy draw or search beyond one cell.
    private static boolean feeds(ServerLevel level, BlockPos target, BlockState from, @Nullable MachinePorts outlet, Direction face,
                                 BlockState to, @Nullable MachinePorts inlet) {
        var direction = face.getOpposite();
        if (from.getBlock() instanceof FlywheelStarterBlock)
            return to.getBlock() instanceof ElectricMotorBlock && from.getValue(FlywheelStarterBlock.FACING) == face
                    && PowerCableBlock.consumerPort(to, direction);
        if (PowerCableBlock.isConductor(from)) {
            if (!PowerCableBlock.supplyPort(from, direction)
                    || PowerDisconnectBlock.gate(from) && !PowerDisconnectBlock.allowsSearch(from, direction)) return false;
        } else {
            if (!PowerCableBlock.isSource(from)) return false;
            if (outlet != null ? !terminal(outlet, Role.POWER_OUT, face)
                    : !PowerCableBlock.supplyPort(from, direction)) return false;
            if (SurplusCoilBlock.host(to)) {
                if (SurplusCoilBlock.mounts(level, target) != 0) {
                    if (!SurplusCoilBlock.accepts(from)) return false;
                } else if (to.getBlock() instanceof PowerAccumulatorBlock && !PowerCableBlock.chargingSource(from)) return false;
            }
            if (from.getBlock() instanceof SpanMastBlock && to.getBlock() instanceof SpanMastBlock) return false;
        }
        if (to.getBlock() instanceof SupplyYokeBlock)
            return SupplyYokeBlock.port(to, direction) && to.getValue(SupplyYokeBlock.FACING) != direction;
        if (PowerDisconnectBlock.gate(to)) return PowerDisconnectBlock.allowsSearch(to, face);
        if (PowerCableBlock.isConductor(to)) return PowerCableBlock.supplyPort(to, face);
        if (to.getBlock() instanceof RockCondenserBlock && !(from.getBlock() instanceof PowerCableBlock)) return false;
        return inlet != null ? terminal(inlet, Role.POWER, direction) : PowerCableBlock.consumerPort(to, direction);
    }

    private static boolean terminal(@Nullable MachinePorts ports, Role role, Direction side) {
        return ports != null && ports.type() != null && ports.type().roles().contains(role) && ports.side(role) == side;
    }

    static int conflict(Site site, int seam) {
        var state = site.state();
        if (!(state.getBlock() instanceof TransportBlock || state.getBlock() instanceof MeteredFeederBlock
                || state.getBlock() instanceof CastingTroughBlock
                || BeltSeam.sample(state) || state.getBlock() instanceof CellDockBlock
                || state.getBlock() instanceof FreightDispatcherBlock || state.getBlock() instanceof RestockGaugeBlock
                || state.getBlock() instanceof FreightHubBlock || BeltSeam.nozzle(state)
                || state.getBlock() instanceof StockCarouselBlock || stockBay(state)
                || warehouse(state) || site.ports() != null)) return 0;
        int bad = 0;
        for (var side : FACES) {
            var next = contact(site.level(), neighbor(site.pos(), state, side), side, site::inside);
            if (next == null) continue;
            var far = next.state;
            var farPorts = ports(site.level(), next.pos, far);
            boolean output = exits(state, site.ports(), side) || BeltSeam.dispenses(state, side, far);
            boolean foreign = exits(far, farPorts, side.getOpposite()) || BeltSeam.dispenses(far, side.getOpposite(), state);
            if (!goods(state, site.ports(), side, far, farPorts)) {
                if (output && foreign && (state.getBlock() instanceof TransportBlock
                        && far.getBlock() instanceof TransportBlock
                        || state.getBlock() instanceof TransportBlock.Belt && BeltSeam.nozzle(far)
                        || far.getBlock() instanceof TransportBlock.Belt && BeltSeam.nozzle(state))) bad |= bit(side);
                continue;
            }
            if ((seam & bit(side)) != 0) continue; // Recreate a surveyed junction, never a new lateral tap.
            if (warehouse(state)
                    || state.getBlock() instanceof CastingDiverterBlock && CastingDiverterBlock.branch(state) == side
                    || far.getBlock() instanceof CastingDiverterBlock && CastingDiverterBlock.branch(far) == side.getOpposite()
                    || state.getBlock() instanceof CastingTroughBlock && state.getValue(CastingTroughBlock.FACING).getAxis() != side.getAxis()
                    || far.getBlock() instanceof CastingTroughBlock && far.getValue(CastingTroughBlock.FACING).getAxis() != side.getAxis()
                    || foreign && state.getBlock() instanceof TransportBlock.Belt && TransportBlock.output(state) != side.getOpposite()
                    || output && far.getBlock() instanceof TransportBlock.Belt && TransportBlock.output(far) != side)
                bad |= bit(side);
        }
        return bad;
    }
}
