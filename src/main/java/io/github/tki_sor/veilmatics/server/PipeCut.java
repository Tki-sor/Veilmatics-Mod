package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static io.github.tki_sor.veilmatics.server.ModuleRule.turn;

import io.github.tki_sor.veilmatics.server.FluidPipeBlock.Joint;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import java.util.ArrayDeque;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// What can actually touch the perimeter of a copied pipe rack? A plain
/// pipe has six *potential* fittings but usually only two designed sockets.
/// An idle pipe is still connected. Never use a transient stroke, a rendered
/// water column, a container's contents or inventory NBT as a blueprint.
final class PipeCut {
    private static final int CLOSED = -1, EMPTY = 0, WATER = 1, LAVA = 2, UNSAFE = WATER | LAVA;
    private static final Joint[] JOINTS = Joint.values();

    private PipeCut() {}

    static boolean pipe(BlockState state) {
        return state.getBlock() instanceof FluidPipeBlock || state.getBlock() instanceof SaddlePipeBlock
                || state.getBlock() instanceof ShuttleValveBlock;
    }

    private static boolean bare(BlockState state) {
        return state.getBlock() instanceof FluidPipeBlock || state.getBlock() instanceof SaddlePipeBlock;
    }

    /// Recover only a disconnected rack. Each candidate cell checks its
    /// immediate fittings; the caller requires consent from *every* cell
    /// before changing any block. This proves a closed boundary in six
    /// lookups per cell, without walking a live network or draining a tank.
    static boolean isolated(Source s) {
        var live = s.live();
        if (live.hasBlockEntity() || !live.getFluidState().isEmpty()
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
        if (live.getBlock() instanceof PipeStandBlock) return wholeStand(s);
        if (!bare(live)) return false;
        int linked = links(live);
        int allowed = openings(live);
        for (var side : FluidPipeBlock.SIDES) {
            var pos = s.pos().relative(side);
            var other = PowerCableBlock.loaded(s.level(), pos);
            if (other == null) return false;
            Direction back = side.getOpposite();
            if (other.getBlock() instanceof PipeFitting.Support && other.hasProperty(BlockStateProperties.FACING)
                    && other.getValue(BlockStateProperties.FACING) == back
                    && (!(other.getBlock() instanceof PipeStandBlock) || !s.inside(pos))) return false;
            // Never trust transient end caps while a neighbour notification
            // is still pending. A sealed joint, in contrast, is intentional.
            boolean joins = (allowed & bit(side)) != 0 && FluidPipeBlock.inlet(s.level(), pos, other, back);
            if (joins != ((linked & bit(side)) != 0)) return false;
            if (joins && (!s.inside(pos) || !bare(other) || !FluidPipeBlock.coupled(other, back))) return false;
        }
        return true;
    }

    /// A support can also be a signal-mast stem. Never detach an outside
    /// clamp, split a column, or lift a bracket off someone else's tube.
    /// Every included bracket or tube has to pass its own check as well.
    private static boolean wholeStand(Source s) {
        var facing = s.live().getValue(PipeStandBlock.FACING);
        for (var side : FluidPipeBlock.SIDES) {
            var at = s.pos().relative(side);
            var other = PowerCableBlock.loaded(s.level(), at);
            if (other == null) return false;
            var neighbour = other.getBlock();
            if (neighbour instanceof PipeStandBlock) {
                var along = other.getValue(PipeStandBlock.FACING);
                if ((along.getAxis() == side.getAxis() || facing.getAxis() == side.getAxis())
                        && !s.inside(at)) return false;
            } else if ((neighbour instanceof LineSemaphoreBlock || neighbour instanceof PipeFitting.Support)
                    && other.hasProperty(BlockStateProperties.FACING)
                    && other.getValue(BlockStateProperties.FACING) == side.getOpposite()) {
                return false;
            }
            if (side != facing) continue;
            boolean composite = Conduits.is(other) && LoomBrace.grips(s.level(),at,other,side.getOpposite());
            if (!other.isAir() && (!(bare(other) || neighbour instanceof PipeStandBlock || composite) || !s.inside(at)))
                return false;
            // A delayed support tick may still owe the player a change.
            if (s.live().getValue(PipeStandBlock.SEAT) != PipeStandBlock.support(s.level(), at, other, facing))
                return false;
        }
        return true;
    }

    static int links(BlockState state) {
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.sockets(state);
        if (state.getBlock() instanceof SaddlePipeBlock) return SaddlePipeBlock.sockets(state);
        int linked = 0;
        for (var side : FluidPipeBlock.SIDES)
            if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) linked |= bit(side);
        return linked;
    }

    private static int openings(BlockState state) {
        if (state.getBlock() instanceof FluidPipeBlock) return state.getValue(FluidPipeBlock.JOINT).mask();
        if (state.getBlock() instanceof SaddlePipeBlock) return SaddlePipeBlock.X | SaddlePipeBlock.Z;
        return ShuttleValveBlock.sockets(state);
    }

    /// The water port wins when someone deliberately stacks both ports on
    /// the same face, just as in FluidLine.offer. An empty tank has a medium.
    private static int terminal(BlockState state, @Nullable MachinePorts ports, Direction face) {
        // A wall flange has a physical face but no configurable PortStencil.
        if (state.getBlock() instanceof CisternValveBlock)
            return state.getValue(CisternValveBlock.FACING) == face ? WATER : CLOSED;
        if (ports == null || !FluidPipeBlock.terminal(state, face, ports)) return CLOSED;
        if (state.getBlock() instanceof LavaLadleBlock) return LAVA;
        if (state.getBlock() instanceof ProcessBuffer.Host tank && tank.hasCore()
                && ports.side(tank.tankPort()) != face) return LAVA;
        return WATER;
    }

    /// A bare return bend can touch both sides of the prospective machine.
    /// Surveying only what is already built would see two "empty" ports,
    /// then silently bridge a cold main to its lava feed when we place it.
    /// Include future cuts in the current bore, without entering the plan or
    /// following the physically separate bore of a crossing.
    private static int pending(Site site, BlockPos at, Direction back) {
        var state = site.planned(at);
        if (state == null) return CLOSED;
        if (pipe(state)) {
            var note = site.plannedNote(at);
            int face = bit(back);
            if ((turn(note.number(0), site.rotation()) & face) == 0) return CLOSED;
            return ((turn(note.number(1), site.rotation()) & face) != 0 ? WATER : 0)
                    | ((turn(note.number(2), site.rotation()) & face) != 0 ? LAVA : 0);
        }
        if (!FluidPipeBlock.hasTerminal(state)) return CLOSED;
        var ports = site.plannedPorts(at);
        return terminal(state, ports, back);
    }

    private record Leg(BlockPos pos, int lane) {}

    /// Bounded fitting survey at a cut only. Both throws of a shuttle count:
    /// switching its pilot later must not turn a cold connection into a lava
    /// short. The two bores of an arch are deliberately *not* adjacent.
    private static int medium(ServerLevel level, BlockPos first, Direction face, @Nullable Site site) {
        var state = PowerCableBlock.loaded(level, first);
        if (state == null) return UNSAFE;
        if (!pipe(state)) return FluidPipeBlock.hasTerminal(state)
                ? terminal(state, MachinePorts.resolve(level, first, state), face) : CLOSED;
        if ((openings(state) & bit(face)) == 0) return CLOSED;
        var todo = new ArrayDeque<Leg>();
        var seen = new HashSet<Leg>();
        int lane = state.getBlock() instanceof SaddlePipeBlock ? SaddlePipeBlock.passage(face) : 63;
        todo.add(new Leg(first, lane));
        int result = EMPTY;
        while (!todo.isEmpty()) {
            Leg leg = todo.removeFirst();
            if (!seen.add(leg)) continue;
            if (seen.size() > FluidLine.MAX_PIPES) return UNSAFE;
            var piece = PowerCableBlock.loaded(level, leg.pos);
            if (piece == null || !pipe(piece)) return UNSAFE;
            if (site != null) {
                int potential = openings(piece) & leg.lane;
                for (; potential != 0; potential &= potential - 1) {
                    var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(potential)];
                    int proposal = pending(site, leg.pos.relative(side), side.getOpposite());
                    if (proposal != CLOSED) result |= proposal;
                    if (result == UNSAFE) return result;
                }
            }
            int mouths = links(piece) & leg.lane;
            for (; mouths != 0; mouths &= mouths - 1) {
                var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mouths)];
                var other = leg.pos.relative(side);
                var back = side.getOpposite();
                var next = PowerCableBlock.loaded(level, other);
                if (next == null) return UNSAFE;
                if (pipe(next)) {
                    if ((openings(next) & bit(back)) == 0) continue;
                    int bore = next.getBlock() instanceof SaddlePipeBlock ? SaddlePipeBlock.passage(back) : 63;
                    todo.add(new Leg(other, bore));
                } else if (FluidPipeBlock.hasTerminal(next)) {
                    int profile = terminal(next, MachinePorts.resolve(level, other, next), back);
                    if (profile != CLOSED) result |= profile;
                    if (result == UNSAFE) return result;
                }
            }
        }
        return result;
    }

    static Note read(Source s) {
        int linked = links(s.live()), cold = 0, hot = 0;
        int common = CLOSED, cross = CLOSED;
        for (var side : FluidPipeBlock.SIDES) {
            int bit = bit(side);
            if ((linked & bit) == 0 || s.inside(s.pos().relative(side))) continue;
            boolean second = s.live().getBlock() instanceof SaddlePipeBlock && side.getAxis() == Direction.Axis.Z;
            if (second && cross == CLOSED) cross = medium(s.level(), s.pos(), side, null);
            if (!second && common == CLOSED) common = medium(s.level(), s.pos(), side, null);
            int profile = second ? cross : common;
            if ((profile & WATER) != 0) cold |= bit;
            if ((profile & LAVA) != 0) hot |= bit;
        }
        return Note.of(linked, cold, hot);
    }

    /// Restrict only the new fitting. Never relax a chosen stop, close an
    /// intended mouth, or edit the player's existing line across the gap.
    static @Nullable Joint restrict(Joint old, int keep, int unwanted) {
        if ((old.mask() & unwanted) == 0) return old;
        Joint best = null;
        for (var joint : JOINTS) {
            int mask = joint.mask();
            if ((mask & ~old.mask()) != 0 || (mask & unwanted) != 0 || (mask & keep) != keep) continue;
            if (best == null || Integer.bitCount(mask) > Integer.bitCount(best.mask())) best = joint;
        }
        return best;
    }

    private static int extra(Site s, int keep) {
        int mask = openings(s.state()) & ~keep;
        int stray = 0;
        for (; mask != 0; mask &= mask - 1) {
            var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mask)];
            var at = s.pos().relative(side);
            if (s.inside(at)) continue;
            var other = PowerCableBlock.loaded(s.level(), at);
            if (other == null || FluidPipeBlock.inlet(s.level(), at, other, side.getOpposite())) stray |= bit(side);
        }
        return stray;
    }

    /// Reconstruct the preview's necks from the drawing, not the current
    /// destination (which is air). Mark an external cut without extending
    /// a glass neck into space. ready() rechecks against the installed plant.
    /// Use the captured necks on source paper only. The stored shell remains dry:
    /// site previews and placement still resolve actual neighbors independently.
    static BlockState diagram(ModuleDrawing.Part part) {
        var state = part.shape();
        if (!(bare(state) || state.getBlock() instanceof PenstockBlock)) return state;
        int ends = part.note().number(0);
        for (var side : FluidPipeBlock.SIDES) {
            var property = PipeBlock.PROPERTY_BY_DIRECTION.get(side);
            if (state.hasProperty(property)) state = state.setValue(property, (ends & bit(side)) != 0);
        }
        return state;
    }

    static BlockState place(Site s) {
        var shell = s.state();
        boolean straight = shell.getBlock() instanceof FluidPipeBlock;
        boolean fall = shell.getBlock() instanceof PenstockBlock;
        if (!straight && !fall && !(shell.getBlock() instanceof SaddlePipeBlock)) return shell;
        int keep = turn(s.note().number(0), s.rotation());
        if (straight) {
            var joint = restrict(shell.getValue(FluidPipeBlock.JOINT), keep, extra(s, keep));
            if (joint != null) shell = shell.setValue(FluidPipeBlock.JOINT, joint);
        }
        int attached = 0, tubes = 0;
        for (var side : FluidPipeBlock.SIDES) {
            if ((keep & bit(side)) == 0) continue;
            var at = s.pos().relative(side);
            var other = s.planned(at);
            if (other == null) {
                other = PowerCableBlock.loaded(s.level(), at);
                if (other == null || !(fall ? PenstockBlock.joins(s.level(), at, other, side)
                        : FluidPipeBlock.inlet(s.level(), at, other, side.getOpposite()))) continue;
            }
            shell = shell.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
            attached |= bit(side);
            if (other.getBlock() instanceof FluidPipeBlock) tubes |= bit(side);
        }
        if (straight && attached == tubes && (tubes == SaddlePipeBlock.X || tubes == SaddlePipeBlock.Z
                || tubes == (bit(Direction.UP) | bit(Direction.DOWN)))) shell = shell.setValue(FluidPipeBlock.SPAN, true);
        return shell;
    }

    private static boolean clashes(int expected, int found) {
        if (found == CLOSED) return false;
        if (found == UNSAFE || expected == UNSAFE) return true;
        return found != EMPTY && found != expected;
    }

    static int conflict(Site s) {
        if (s.state().getBlock() instanceof PenstockBlock) return riserConflict(s);
        if (!pipe(s.state())) return terminalConflict(s);
        int keep = turn(s.note().number(0), s.rotation());
        int stray = extra(s, keep);
        int bad = stray != 0 && (!(s.state().getBlock() instanceof FluidPipeBlock)
                || restrict(s.state().getValue(FluidPipeBlock.JOINT), keep, stray) == null) ? stray : 0;
        int cold = turn(s.note().number(1), s.rotation());
        int hot = turn(s.note().number(2), s.rotation());
        for (var side : FluidPipeBlock.SIDES) {
            var at = s.pos().relative(side);
            int bit = bit(side);
            if ((keep & bit) == 0 || s.inside(at)) continue;
            int expected = ((cold & bit) != 0 ? WATER : 0) | ((hot & bit) != 0 ? LAVA : 0);
            if (clashes(expected, medium(s.level(), at, side.getOpposite(), s))) bad |= bit;
        }
        return bad;
    }

    static int terminalConflict(Site s) {
        if (!FluidPipeBlock.hasTerminal(s.state())) return 0;
        int bad = 0;
        for (var side : FluidPipeBlock.SIDES) {
            int expected = terminal(s.state(), s.ports(), side);
            if (expected == CLOSED) continue;
            var at = s.pos().relative(side);
            if (s.inside(at)) continue;
            var other = PowerCableBlock.loaded(s.level(), at);
            if (other == null || pipe(other) && clashes(expected, medium(s.level(), at, side.getOpposite(), s)))
                bad |= bit(side);
        }
        return bad;
    }

    private static int riserConflict(Site s) {
        int keep = turn(s.note().number(0), s.rotation()), bad = 0;
        for (var side : FluidPipeBlock.SIDES) {
            var at = s.pos().relative(side);
            if ((keep & bit(side)) != 0 || s.inside(at)) continue;
            var other = PowerCableBlock.loaded(s.level(), at);
            if (other == null || PenstockBlock.joins(s.level(), at, other, side)) bad |= bit(side);
        }
        return bad;
    }
}
