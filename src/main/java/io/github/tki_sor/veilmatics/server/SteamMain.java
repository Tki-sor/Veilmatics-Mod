package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock.Phase;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// An on-demand search. An open shared header finishes any ready fire
/// before lighting a second boiler. The next engine sees the first valve's
/// real cooldown; it can use a different boiler, never the same charge twice.
public final class SteamMain {
    private SteamMain() {}

    @FunctionalInterface public interface Receiver {
        void stroke(net.minecraft.world.level.Level world, BlockPos end, long path, long tick);
    }

    private static @Nullable Receiver visuals;

    public static void listen(Receiver listener) { visuals=listener; }

    static void show(net.minecraft.world.level.Level world, BlockPos end, long path, long tick) {
        if (visuals!=null && SteamCourse.valid(path)) visuals.stroke(world,end,path,tick);
    }

    private record Hop(BlockPos pipe, long path, int depth) {}

    /// Keep origin on the individual stroke, not on the present fuel slot.
    /// A shared main may alternate a closed boiler and a water-fed one.
    enum Admission {
        NONE(0), LOW(Expansion.STANDARD_J), CLOSED(Expansion.EXPANDED_J), WET(Expansion.EXPANDED_J);

        final int joules;
        Admission(int joules) { this.joules = joules; }

        static Admission of(int joules, boolean wet) {
            if (joules == Expansion.EXPANDED_J) return wet ? WET : CLOSED;
            return joules == Expansion.STANDARD_J ? LOW : NONE;
        }
    }

    record Feed(BlockPos pos, Direction output, long path, Phase phase) {
        private boolean ready() { return phase==Phase.CHARGED || phase==Phase.TRANSITION || phase==Phase.STORED; }

        boolean lit(ServerLevel level) {
            var state=PowerCableBlock.loaded(level,pos);
            return state!=null && state.getBlock() instanceof SteamGeneratorBlock
                    && state.getValue(SteamGeneratorBlock.CHARGE)>0;
        }

        int take(ServerLevel level, boolean commit) {
            return stroke(level,commit).joules;
        }

        Admission stroke(ServerLevel level, boolean commit) {
            if (phase==Phase.STORED) {
                boolean wet=commit && SteamDrumBlock.reserve(level,pos).canCondense();
                return Admission.of(SteamDrumBlock.discharge(level,pos,output,commit),wet);
            }
            if (!ready() && !(commit && phase==Phase.EMPTY)) return Admission.NONE;
            return SteamGeneratorBlock.stroke(level,pos,output,commit);
        }
    }

    record Count(int sources, int ready, int uses) {}

    private @Nullable Feed best;
    private boolean finish;
    private boolean secondary;
    private boolean charging;
    private int sources, ready, uses;
    private Phase reason = Phase.DETACHED;

    private static Phase check(ServerLevel level, BlockPos pos, BlockState state, Direction output) {
        if (!PowerDispatch.terminalOpen(level,pos)) return Phase.LOCKED;
        if (level.getBlockTicks().hasScheduledTick(pos,state.getBlock())) return Phase.STROKE;
        if (SteamGeneratorBlock.admit(level,pos,output,false)==0) return Phase.EMPTY;
        var casing = ProcessBuffer.get(level,pos,false);
        if (state.getValue(SteamGeneratorBlock.CHARGE)>0 && casing!=null && !casing.highSteam())
            return Phase.TRANSITION;
        return Phase.CHARGED;
    }

    static Feed select(ServerLevel level, BlockPos receiver, Direction from) {
        var first = receiver.relative(from);
        var output = from.getOpposite();
        var block = PowerCableBlock.loaded(level,first);
        if (block==null || !PowerCableBlock.activePosition(level,first)) return new Feed(first,output,0,Phase.DETACHED);
        if (block.getBlock() instanceof SteamGeneratorBlock) {
            return new Feed(first,output,0,SteamDuctBlock.socket(level,first,block,output)
                    ? check(level,first,block,output) : Phase.BACKWARDS);
        }
        if (!SteamDuctBlock.fits(block,output))
            return new Feed(first,output,0,block.getBlock() instanceof SteamDuctBlock ? Phase.SHUT : Phase.DETACHED);
        var main = new SteamMain();
        main.scan(level,first,SteamCourse.extend(0,from.ordinal()),false);
        return main.best == null ? new Feed(first,output,0,main.reason) : main.best;
    }

    /// A bank can only recharge from real boiler strokes. Never
    /// relay between banks, including when two inlets face the same tee.
    static @Nullable Feed charge(ServerLevel level, BlockPos receiver, Direction from) {
        var main=new SteamMain();
        main.charging=true;
        main.scan(level,receiver.relative(from),SteamCourse.extend(0,from.ordinal()),false);
        return main.best!=null && main.best.ready() ? main.best : null;
    }

    static Count inspect(ServerLevel level, BlockPos pipe) {
        var main = new SteamMain();
        main.scan(level,pipe,0,true);
        return new Count(main.sources,main.ready,main.uses);
    }

    private void candidate(ServerLevel level, BlockPos pos, BlockState state, long path, Direction side) {
        var end = new Feed(pos,side.getOpposite(),SteamCourse.extend(path,side.ordinal()),
                check(level,pos,state,side.getOpposite()));
        sources++;
        if (!end.ready()) {
            if (best==null || !best.ready() && best.phase()==Phase.LOCKED) best = end;
            return;
        }
        ready++;
        // Avoid exhausting both seats of a drum before we light a fire:
        // an empty drum cannot cover a second engine during the boiler's cooldown.
        boolean burning = state.getValue(SteamGeneratorBlock.CHARGE)>0;
        if (best==null || !best.ready() || secondary || !finish && burning) {
            best = end;
            secondary = false;
            finish = burning;
        }
    }

    private void reserve(ServerLevel level, BlockPos pos, long path, Direction side) {
        sources++;
        if (SteamDrumBlock.discharge(level,pos,side.getOpposite(),false)<=0) {
            if (best==null && reason==Phase.DETACHED) reason=Phase.EMPTY;
            return;
        }
        ready++;
        // A single engine takes already-paid steam before burning coal. If a
        // second engine needs a stroke in the same window, prefer the boiler.
        // The second drum valve remains available when the boiler is dry or shut.
        boolean spare = SteamDrumBlock.reserve(level,pos).secondValve(level.getGameTime());
        if (best==null || !best.ready() || !finish && !spare && (secondary || best.phase()!=Phase.STORED)) {
            secondary = spare;
            best = new Feed(pos,side.getOpposite(),SteamCourse.extend(path,side.ordinal()),Phase.STORED);
        }
    }

    private void scan(ServerLevel level, BlockPos first, long path, boolean countAll) {
        var seen = new LongOpenHashSet(16);
        var queue = new ArrayDeque<Hop>();
        queue.add(new Hop(first,path,1));
        seen.add(first.asLong());
        while (!queue.isEmpty()) {
            var hop = queue.removeFirst();
            var state = PowerCableBlock.loaded(level,hop.pipe());
            if (state==null) continue;
            for (var side : SteamDuctBlock.SIDES) {
                if (!SteamDuctBlock.fits(state,side)) continue;
                var pos = hop.pipe().relative(side);
                if (seen.contains(pos.asLong()) || !PowerCableBlock.activePosition(level,pos)) continue;
                var next = PowerCableBlock.loaded(level,pos);
                if (next==null || !SteamDuctBlock.socket(level,pos,next,side.getOpposite())) continue;
                if (next.getBlock() instanceof SteamDuctBlock) {
                    if (!SteamDuctBlock.fits(next,side.getOpposite())) {
                        if (reason!=Phase.LIMIT) reason=Phase.SHUT;
                    } else if (hop.depth()>=SteamCourse.REACH || seen.size()>=SteamCourse.SEARCH) {
                        reason=Phase.LIMIT;
                    } else {
                        seen.add(pos.asLong());
                        queue.addLast(new Hop(pos,SteamCourse.extend(hop.path(),side.ordinal()),hop.depth()+1));
                    }
                } else if (next.getBlock() instanceof SteamGeneratorBlock) {
                    candidate(level,pos,next,hop.path(),side);
                    if (!countAll && finish) return;
                } else if (!charging && next.getBlock() instanceof SteamDrumBlock) {
                    reserve(level,pos,hop.path(),side);
                } else if (next.getBlock() instanceof ImpulseTurbineBlock || next.getBlock() instanceof SteamEngineBlock) {
                    uses++;
                }
            }
        }
    }
}
