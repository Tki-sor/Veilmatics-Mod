package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;

import io.github.tki_sor.veilmatics.simulation.BranchBeam;
import io.github.tki_sor.veilmatics.simulation.DoseRegister;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// A plant drawing is a bill of fittings and their setpoints. Water, heat,
/// in-flight doses, pilot signals and machinery work never leave the old plant.
final class WaterModules implements ModuleRule {
    @Override public boolean matches(BlockState live) {
        var b = live.getBlock();
        return PipeCut.pipe(live) || b instanceof PenstockBlock || b instanceof PipeStandBlock
                || b instanceof SurgeTankBlock || b instanceof RiserGlassBlock || b instanceof CisternBlock || b instanceof CisternValveBlock
                || b instanceof RainTroughBlock || b instanceof RainCrownBlock
                || b instanceof FinBankBlock || b instanceof WetTowerBlock
                || b instanceof RiverPumpBlock || b instanceof RelayPumpBlock || b instanceof LavaLadleBlock
                || b instanceof RefluxStillBlock || b instanceof WashGalleryBlock || b instanceof MakeupValveBlock
                || b instanceof HeadRunnerBlock || b instanceof WeirBlock
                || b instanceof EqualizingValveBlock || b instanceof FloatSwitchBlock || b instanceof DoseMeterBlock
                || b instanceof PipePickupBlock;
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        return RailSleeper.cost(shell);
    }

    @Override public BlockState shell(BlockState live) {
        var b = live.getBlock();
        if (b instanceof FluidPipeBlock) return keep(live, FluidPipeBlock.JOINT, RailSleeper.PLATED);
        if (b instanceof SaddlePipeBlock) return keep(live, SaddlePipeBlock.OVER);
        if (b instanceof ShuttleValveBlock) return keep(live, ShuttleValveBlock.COMMON,
                ShuttleValveBlock.REST, ShuttleValveBlock.SHIFT);
        if (b instanceof PenstockBlock) return keep(live, PenstockBlock.SHUT);
        if (b instanceof CisternValveBlock) return keep(live, CisternValveBlock.FACING, CisternValveBlock.OUTLET);
        if (b instanceof MakeupValveBlock) return keep(live, MakeupValveBlock.FACING, MakeupValveBlock.MARK);
        if (b instanceof EqualizingValveBlock) return EqualizingValveBlock.dry(
                keep(live, EqualizingValveBlock.FACING, EqualizingValveBlock.MODE));
        if (b instanceof RainCrownBlock && live.getValue(RainCrownBlock.PHASE) == RainCrownBlock.Phase.SHUT)
            return keep(live, RainCrownBlock.PHASE); // manual isolation, not rain or a transient pilot signal
        if (b instanceof WetTowerBlock) return keep(live, WetTowerBlock.FACING, WetTowerBlock.FLUSH);
        if (b instanceof RelayPumpBlock) return keep(live, RelayPumpBlock.FACING, RelayPumpBlock.GEAR);
        if (b instanceof WeirBlock) return keep(live, WeirBlock.FACING, WeirBlock.MARK);
        return keep(live, BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public BlockState rotate(BlockState shell, Rotation turn) {
        if (shell.getBlock() instanceof FluidPipeBlock)
            return shell.setValue(FluidPipeBlock.JOINT, shell.getValue(FluidPipeBlock.JOINT).turn(turn::rotate));
        return ModuleRule.turn(shell, turn);
    }

    /// A loose piece of roof can be kept for extension. A tower course or
    /// funnel cannot be bought and installed on air or on someone else's tank.
    private static boolean supported(BlockState state, BlockPos here,
                                     Function<BlockPos, @Nullable BlockState> included,
                                     Function<BlockPos, List<LoomPart>> lanes) {
        if (state.getBlock() instanceof CisternValveBlock)
            return CisternValveBlock.wall(included.apply(here.relative(state.getValue(CisternValveBlock.FACING).getOpposite())));
        boolean crown = state.getBlock() instanceof RainCrownBlock;
        if (state.getBlock() instanceof EqualizingValveBlock || state.getBlock() instanceof MakeupValveBlock) {
            var direction = state.getValue(BlockStateProperties.FACING);
            var mount = here.relative(direction);
            var backing = included.apply(mount);
            return backing != null && (backing.getBlock() instanceof FluidPipeBlock
                    || Conduits.is(backing)
                    && LoomGauge.exposed(backing, direction.getOpposite())
                    && LoomGauge.pick(lanes.apply(mount), direction.getOpposite()) >= 0);
        }
        if (!crown && !(state.getBlock() instanceof RiserGlassBlock)) return true;
        for (int i = 1; i <= TowerHead.COURSES + (crown ? 1 : 0); i++) {
            var below = included.apply(here.below(i));
            if (below == null) return false;
            if (below.getBlock() instanceof SurgeTankBlock) return true;
            if (!(below.getBlock() instanceof RiserGlassBlock)) return false;
        }
        return false;
    }

    @Override public boolean complete(Source s) {
        boolean reflux = s.live().getBlock() instanceof RefluxStillBlock || s.live().getBlock() instanceof WashGalleryBlock;
        if (reflux || s.live().getBlock() instanceof CisternBlock || s.live().getBlock() instanceof SurgeTankBlock) {
            var bank = (reflux ? RefluxStillBlock.TOWER : CisternBlock.BANK).read(s.level(), s.pos());
            if (bank.status() == PlantShape.Status.EMPTY) return true;
            if (!bank.active() || bank.owner() == null || !s.inside(bank.owner())) return false;
            return !bank.owner().equals(s.pos()) || bank.parts().stream().allMatch(s::inside);
        }
        return supported(s.live(), s.pos(), p -> s.inside(p) ? PowerCableBlock.loaded(s.level(), p) : null,
                p -> Conduits.at(s.level(), p));
    }

    @Override public boolean removable(Source source) {
        return PipeCut.isolated(source);
    }

    @Override public ModuleIssue readiness(Site site) {
        return valid(site) ? WetBlueprint.readiness(site) : ModuleIssue.SUPPORT;
    }

    @Override public boolean valid(Site s) {
        return supported(s.state(), s.pos(), s::planned,
                p -> ConduitModules.preview(s.plannedNote(p), s.rotation()));
    }

    /// Positive demand and negative supply remain separate. The runner's
    /// value is a maximum at four blocks of head, never a stored charge.
    static int rating(BlockState shell, Note note) {
        var block = shell.getBlock();
        if (block instanceof RiverPumpBlock) return note.number(0) == 1 ? 0 : Electrical.PUMP_W;
        if (block instanceof RelayPumpBlock) return RelayGear.at(shell.getValue(RelayPumpBlock.GEAR)).powerW;
        if (block instanceof RefluxStillBlock) return Reflux.POWER_W;
        if (block instanceof HeadRunnerBlock) return -HeadDrop.RATED_W;
        return 0;
    }

    @Override public Note read(Source s) {
        var b = s.live().getBlock();
        if (PipeCut.pipe(s.live())) return PipeCut.read(s);
        if (b instanceof RiverPumpBlock && PowerModules.wheelOnly(s)) return Note.of(1);
        if (b instanceof PenstockBlock) return Note.of(PipeCut.links(s.live()));
        if (b instanceof SurgeTankBlock) {
            int floor = ProcessBuffer.valve(s.level(), s.pos()).floorBuckets();
            int cells = CisternBlock.BANK.read(s.level(), s.pos()).parts().size();
            return cells == 0 ? Note.of(floor) : Note.of(floor, cells);
        }
        if (!(b instanceof DoseMeterBlock || b instanceof FloatSwitchBlock || b instanceof PipePickupBlock))
            return Note.EMPTY;
        var entity = TransportBlockEntity.present(s.level(), s.pos());
        if (entity instanceof DoseMeter dose) return Note.of(dose.stepMb());
        if (entity instanceof FloatSwitch contact) return Note.of(contact.setting().code());
        if (entity instanceof FlowVane vane) return Note.of(vane.throat(), vane.trip().ordinal());
        if (entity instanceof SplitYoke yoke) return Note.of(yoke.choice(), yoke.ratio().ordinal());
        return Note.EMPTY; // a plotter has no setpoints, only a trace of the old line
    }

    @Override public int sockets(BlockState shell, Note note) {
        var b = shell.getBlock();
        if (PipeCut.pipe(shell) || b instanceof PenstockBlock) return note.number(0) & 63;
        if (b instanceof CisternValveBlock) return bit(shell.getValue(CisternValveBlock.FACING));
        if (b instanceof RainTroughBlock) return bit(shell.getValue(RainTroughBlock.FACING));
        if (b instanceof WetTowerBlock) return bit(shell.getValue(WetTowerBlock.FACING));
        if (b instanceof DoseMeterBlock || b instanceof FloatSwitchBlock || b instanceof PipePickupBlock
                || b instanceof EqualizingValveBlock || b instanceof MakeupValveBlock || b instanceof PipeStandBlock || b instanceof FinBankBlock) return bit(shell.getValue(BlockStateProperties.FACING));
        return 0;
    }

    @Override public BlockState place(Site s) {
        if (s.state().getBlock() instanceof WashGalleryBlock)
            return WashGalleryBlock.fitted(s.state(), s::planned, s.pos());
        return PipeCut.place(s);
    }

    private static int drainConflict(Site s) {
        int blocked = 0;
        var unit = s.state().getBlock();
        if (unit instanceof RefluxStillBlock || unit instanceof WashGalleryBlock || WashGalleryBlock.drains(s.state())) {
            // A paste must not take over the drain or the controller of an existing workshop.
            for (var side : FluidPipeBlock.SIDES) {
                var next = s.pos().relative(side);
                if (s.inside(next) || s.level().isOutsideBuildHeight(next)) continue;
                var adjacent = PowerCableBlock.loaded(s.level(), next);
                if (adjacent == null || adjacent.getBlock() instanceof WashGalleryBlock
                        && (unit instanceof WashGalleryBlock || unit instanceof RefluxStillBlock
                        || WashGalleryBlock.drains(s.state(), side))
                        || unit instanceof WashGalleryBlock && (adjacent.getBlock() instanceof RefluxStillBlock
                        || WashGalleryBlock.drains(adjacent, side.getOpposite()))) blocked |= bit(side);
            }
        }
        return blocked;
    }

    @Override public int conflict(Site s) {
        int blocked = PipeCut.conflict(s) | drainConflict(s);
        var unit = s.state().getBlock();
        if (unit instanceof CisternBlock || unit instanceof SurgeTankBlock) {
            for (var side : FluidPipeBlock.SIDES) {
                var next = s.pos().relative(side);
                if (s.inside(next) || s.level().isOutsideBuildHeight(next)) continue;
                var adjacent = PowerCableBlock.loaded(s.level(), next);
                if (adjacent == null || adjacent.getBlock() instanceof CisternBlock
                        || unit instanceof CisternBlock && adjacent.getBlock() instanceof SurgeTankBlock)
                    blocked |= bit(side);
            }
        }
        if (unit instanceof RainTroughBlock || unit instanceof RainCrownBlock) return blocked | spill(s);
        if (!(unit instanceof SurgeTankBlock || unit instanceof RiserGlassBlock)) return blocked;
        // An orphaned upper course keeps its contents after losing its foot.
        // Restoring that stack must be deliberate, never a side effect of
        // buying a new dry module in the vacant space under a high walkway.
        var cap = s.pos().above();
        if (s.inside(cap) || s.level().isOutsideBuildHeight(cap)) return blocked;
        var overhead = PowerCableBlock.loaded(s.level(), cap);
        if (overhead == null || overhead.getBlock() instanceof RiserGlassBlock
                || overhead.getBlock() instanceof RainCrownBlock) blocked |= bit(Direction.UP);
        return blocked;
    }

    /// A sheet beside another sheet does not share rain. Only an arrow
    /// crossing the edge joins them. Check both ends: adding a plain crown
    /// can silently divert an existing elbow even though the crown has no
    /// outlet of its own. Let the player turn the last gutter by hand.
    private static int spill(Site s) {
        int blocked = 0;
        var outlet = s.state().getBlock() instanceof RainTroughBlock ? s.state().getValue(RainTroughBlock.FACING) : null;
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = s.pos().relative(side);
            if (s.inside(next)) continue;
            var adjacent = PowerCableBlock.loaded(s.level(), next);
            if (adjacent == null) {
                blocked |= bit(side);
                continue;
            }
            boolean trough = adjacent.getBlock() instanceof RainTroughBlock;
            if (outlet == side && (trough || adjacent.getBlock() instanceof RainCrownBlock)
                    || trough && adjacent.getValue(RainTroughBlock.FACING) == side.getOpposite())
                blocked |= bit(side);
        }
        return blocked;
    }

    /// Also checked on process machines handled by the assembly and power rules.
    static int terminalConflict(Site s) { return PipeCut.terminalConflict(s) | drainConflict(s); }

    private static int turn(int side, Rotation rotation) {
        return side < 0 || side >= 6 ? -1 : rotation.rotate(FluidPipeBlock.SIDES[side]).ordinal();
    }

    private static int turnPair(int pair, Rotation rotation) {
        if (pair < 0) return -1;
        int a = turn(pair & 7, rotation), b = turn(pair >>> 3, rotation);
        return a < 0 || b < 0 || a == b ? -1 : a | b << 3;
    }

    @Override public boolean install(Site s) {
        var level = s.level();
        var b = s.state().getBlock();
        var note = s.note();
        if (b instanceof SurgeTankBlock) return ProcessBuffer.adjustValve(level, s.pos(), note.number(0));
        if (!(b instanceof DoseMeterBlock || b instanceof FloatSwitchBlock || b instanceof FlowVaneBlock
                || b instanceof SplitYokeBlock)) return true;
        var entity = level.getBlockEntity(s.pos());
        if (entity instanceof DoseMeter dose) dose.setScale(level, DoseRegister.Scale.of(note.number(0)));
        else if (entity instanceof FloatSwitch contact)
            contact.fitStops(level, FloatContact.decode(note.number(0, FloatContact.FACTORY.code())));
        else if (entity instanceof FlowVane vane)
            vane.setThroat(level, turn(note.number(0, -1), s.rotation()), VaneWindow.Trip.of(note.number(1)));
        else if (entity instanceof SplitYoke yoke)
            yoke.setChoice(level, turnPair(note.number(0, -1), s.rotation()), BranchBeam.Ratio.read(note.number(1)));
        else return false;
        return true;
    }

    @Override public void ready(Site s) {
        var server = s.level();
        var state = server.getBlockState(s.pos());
        var b = state.getBlock();
        if (b != s.state().getBlock()) return;
        if (b instanceof SurgeTankBlock || b instanceof CisternBlock) CisternBlock.changed(server, s.pos());
        var next = state;
        if (b instanceof FluidPipeBlock) next = FluidPipeBlock.connections(server, s.pos(), state, Set.of());
        else if (b instanceof SaddlePipeBlock) next = SaddlePipeBlock.connect(server, s.pos(), state);
        else if (b instanceof PenstockBlock) next = PenstockBlock.connect(server, s.pos(), state);
        else if (b instanceof PipeStandBlock || b instanceof DoseMeterBlock || b instanceof PipePickupBlock
                || b instanceof EqualizingValveBlock || b instanceof MakeupValveBlock || b instanceof CisternValveBlock)
            server.scheduleTick(s.pos(), b, 1);
        if (state != next) server.setBlock(s.pos(), next, Block.UPDATE_CLIENTS);
        if (PipeCut.pipe(state) || b instanceof PenstockBlock || FluidPipeBlock.hasTerminal(state))
            FluidPipeBlock.refreshMachinePorts(server, s.pos(), next);
    }
}
