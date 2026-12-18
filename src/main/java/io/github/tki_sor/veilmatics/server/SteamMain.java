package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock.Phase;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.HashSet;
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

    private record Channel(BlockPos pos, int id) {}
    private record Hop(BlockPos pipe, long path, int depth, @Nullable LoomPart lane,
                       @Nullable Direction downstream, @Nullable Hop parent) {}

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

    record Feed(BlockPos pos, Direction output, long path, Phase phase, @Nullable Hop last) {
        Feed(BlockPos pos, Direction output, long path, Phase phase) {
            this(pos, output, path, phase, null);
        }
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
            var delivered = reserve(level, commit);
            // A selected generator is not a stroke. Only a successful, paid
            // admission moves steam, on the exact return path to this consumer.
            if (commit && delivered.joules > 0 && last != null) {
                Direction incoming = output.getOpposite();
                for (var at = last; at != null; at = at.parent()) {
                    if (at.downstream() == null) break;
                    if (at.lane() != null)
                        Conduits.flow(level, at.pipe(), at.lane().id(), delivered.joules, incoming, at.downstream());
                    incoming = at.downstream().getOpposite();
                }
            }
            return delivered;
        }

        private Admission reserve(ServerLevel level, boolean commit) {
            var source=PowerCableBlock.loaded(level,pos);
            if(source!=null && source.getBlock() instanceof GeothermalWell.Valve) return GeothermalWell.offer(level,pos,output,commit);
            if (phase==Phase.STORED) {
                var state=PowerCableBlock.loaded(level,pos);
                if (state!=null && state.getBlock() instanceof SteamReservoirBlock.Port)
                    return SteamGallery.offer(level,pos,output,commit);
                boolean wet=commit && SteamDrumBlock.reserve(level,pos).canCondense();
                return Admission.of(SteamDrumBlock.discharge(level,pos,output,commit),wet);
            }
            if (!ready() && !(commit && phase==Phase.EMPTY)) return Admission.NONE;
            return SteamGeneratorBlock.stroke(level,pos,output,commit);
        }
    }

    record Count(int sources, int ready, int uses, int length, boolean limited) {}

    private @Nullable Feed best;
    private boolean finish;
    private boolean secondary;
    private boolean charging;
    private int sources, ready, uses, explored;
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
        if (block.getBlock() instanceof GeothermalWell.Valve)
            return new Feed(first,output,0,!SteamDuctBlock.socket(level,first,block,output) ? Phase.BACKWARDS : GeothermalWell.offer(level,first,output,false)==Admission.WET ? Phase.CHARGED : Phase.EMPTY);
        if (block.getBlock() instanceof SteamGeneratorBlock) {
            return new Feed(first,output,0,SteamDuctBlock.socket(level,first,block,output)
                    ? check(level,first,block,output) : Phase.BACKWARDS);
        }
        if (block.getBlock() instanceof SteamReservoirBlock.Port port && !port.intake)
            return new Feed(first,output,0,SteamGallery.offer(level,first,output,false)!=Admission.NONE
                    ? Phase.STORED : Phase.EMPTY);
        if (!SteamDuctBlock.fits(block,output) && !Conduits.is(block))
            return new Feed(first,output,0,block.getBlock() instanceof SteamDuctBlock ? Phase.SHUT : Phase.DETACHED);
        var main = new SteamMain();
        main.scan(level, first, SteamCourse.extend(0, from.ordinal()), false, output, 0);
        return main.best == null ? new Feed(first,output,0,main.reason) : main.best;
    }

    /// A bank can only recharge from real boiler strokes. Never
    /// relay between banks, including when two inlets face the same tee.
    static @Nullable Feed charge(ServerLevel level, BlockPos receiver, Direction from) {
        var main=new SteamMain();
        main.charging=true;
        main.scan(level, receiver.relative(from), SteamCourse.extend(0, from.ordinal()), false, from.getOpposite(), 0);
        return main.best!=null && main.best.ready() ? main.best : null;
    }

    static Count inspect(ServerLevel level, BlockPos pipe) {
        return inspect(level, pipe, 0);
    }

    static Count inspect(ServerLevel level, BlockPos pipe, int id) {
        var main = new SteamMain();
        main.inspected = new HashSet<>();
        main.scan(level, pipe, 0, true, null, id);
        if (!main.directed) return new Count(main.sources, main.ready, main.uses, main.explored, main.reason == Phase.LIMIT);

        // Against the steam answers "which sources can feed this fitting?".
        // Follow it once as well to find the consumers beyond a check valve.
        // Only the explicit probe takes both walks; production needs one.
        var sinks = new SteamMain();
        sinks.downstream = true;
        sinks.inspected = main.inspected;
        sinks.scan(level, pipe, 0, true, null, id);
        return new Count(main.sources, main.ready, sinks.uses, main.inspected.size(),
                main.reason == Phase.LIMIT || sinks.reason == Phase.LIMIT);
    }

    private void candidate(ServerLevel level, BlockPos pos, BlockState state, Hop hop, Direction side) {
        var end = new Feed(pos, side.getOpposite(), SteamCourse.extend(hop.path(), side.ordinal()),
                check(level, pos, state, side.getOpposite()), routed ? hop : null);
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

    private void reserve(ServerLevel level, BlockPos pos, Hop hop, Direction side) {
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
            best = new Feed(pos, side.getOpposite(), SteamCourse.extend(hop.path(), side.ordinal()),
                    Phase.STORED, routed ? hop : null);
        }
    }

    private void gallery(ServerLevel level,BlockPos pos,Hop hop,Direction upstream) {
        sources++;
        var output=upstream.getOpposite();
        if (SteamGallery.offer(level,pos,output,false)==Admission.NONE) {
            if (best==null && reason==Phase.DETACHED) reason=Phase.EMPTY;
            return;
        }
        ready++;
        if (best==null || !best.ready() || !finish && best.phase()!=Phase.STORED) {
            best=new Feed(pos,output,SteamCourse.extend(hop.path(),upstream.ordinal()),Phase.STORED,routed?hop:null);
            secondary=false;
        }
    }

    private boolean routed, downstream, directed;
    private @Nullable HashSet<Channel> inspected;

    private boolean passes(LoomPart lane, Direction side, boolean toward) {
        if ((lane.input() & lane.sides()) != (lane.output() & lane.sides())) directed = true;
        return downstream == toward ? LoomLinks.receives(lane, side) : LoomLinks.sends(lane, side);
    }

    private void scan(ServerLevel level, BlockPos first, long path, boolean countAll,
                      @Nullable Direction towards, int id) {
        if (!PowerCableBlock.activePosition(level, first)) return;
        var root = PowerCableBlock.loaded(level, first);
        if (root == null) return;
        var bare = new LongOpenHashSet(16);
        HashSet<Channel> channels = null;
        LoomPart start = null;
        if (Conduits.is(root)) {
            if (towards != null) id = LoomLinks.entry(Conduits.at(level, first), Kind.STEAM, towards);
            start = id > 0 ? Conduits.find(level, first, id) : null;
            if (start == null || start.kind() != Kind.STEAM) return;
            if (towards != null && !LoomLinks.sends(start, towards)) {
                reason = Phase.SHUT;
                return;
            }
            channels = new HashSet<>();
            channels.add(new Channel(first, id));
            routed = true;
        } else {
            if (id != 0 || !(root.getBlock() instanceof SteamDuctBlock)) return;
            if (towards != null && !SteamDuctBlock.fits(root, towards)) {
                reason = Phase.SHUT;
                return;
            }
            bare.add(first.asLong());
        }
        var queue = new ArrayDeque<Hop>();
        queue.add(new Hop(first, path, 1, start, towards, null));
        explored = 1;
        while (!queue.isEmpty()) {
            var hop = queue.removeFirst();
            if (inspected != null) inspected.add(new Channel(hop.pipe(), hop.lane() == null ? 0 : hop.lane().id()));
            var state = PowerCableBlock.loaded(level, hop.pipe());
            if (state == null) continue;
            for (var side : SteamDuctBlock.SIDES) {
                // Trace against the steam. The side of this hop facing the
                // generator must accept, and its upstream neighbour must send.
                if (side == hop.downstream()) continue;
                var lane = hop.lane();
                if (lane == null ? !SteamDuctBlock.fits(state, side) : !passes(lane, side, false)) continue;
                var pos = hop.pipe().relative(side);
                if (bare.contains(pos.asLong()) || !PowerCableBlock.activePosition(level, pos)) continue;
                var next = PowerCableBlock.loaded(level, pos);
                if (next == null || next.isAir()) continue;
                var back = side.getOpposite();
                LoomPart inlet = null;
                if (Conduits.is(next)) {
                    int slot = lane == null ? LoomLinks.entry(Conduits.at(level, pos), Kind.STEAM, back)
                            : LoomLinks.mate(level, hop.pipe(), lane, side);
                    if (slot <= 0) continue;
                    inlet = Conduits.find(level, pos, slot);
                    if (inlet == null || inlet.kind() != Kind.STEAM) continue;
                    if (!passes(inlet, back, true)) {
                        if (reason != Phase.LIMIT) reason = Phase.SHUT;
                        continue;
                    }
                    if (channels == null) channels = new HashSet<>();
                    if (!channels.add(new Channel(pos, slot))) continue;
                    routed = true;
                } else {
                    if (lane != null && LoomLinks.mate(level, hop.pipe(), lane, side) != 0) continue;
                    if (!SteamDuctBlock.socket(level, pos, next, back)) continue;
                }
                if (inlet != null || next.getBlock() instanceof SteamDuctBlock) {
                    if (inlet == null && !SteamDuctBlock.fits(next, back)) {
                        if (reason != Phase.LIMIT) reason = Phase.SHUT;
                    } else if (hop.depth() >= SteamCourse.REACH || explored >= SteamCourse.SEARCH) {
                        reason = Phase.LIMIT;
                    } else {
                        if (inlet == null) bare.add(pos.asLong());
                        explored++;
                        queue.addLast(new Hop(pos, SteamCourse.extend(hop.path(), side.ordinal()), hop.depth()+1,
                                inlet, back, routed ? hop : null));
                    }
                } else if (!downstream && next.getBlock() instanceof GeothermalWell.Valve) {
                    sources++;
                    if(GeothermalWell.offer(level,pos,back,false)==Admission.WET){
                        ready++;
                        if(best==null||!best.ready()||!finish && best.phase()!=Phase.STORED){
                            best=new Feed(pos,back,SteamCourse.extend(hop.path(),side.ordinal()),Phase.CHARGED,routed?hop:null);
                            secondary=false;
                        }
                    } else if(best==null && reason==Phase.DETACHED)reason=Phase.EMPTY;
                } else if (!downstream && next.getBlock() instanceof SteamGeneratorBlock) {
                    candidate(level, pos, next, hop, side);
                    if (!countAll && finish) return;
                } else if (!downstream && !charging && next.getBlock() instanceof SteamDrumBlock) {
                    reserve(level, pos, hop, side);
                } else if (next.getBlock() instanceof SteamReservoirBlock.Port port) {
                    if (!downstream && !charging && !port.intake) gallery(level,pos,hop,side);
                    else if (port.intake) uses++;
                } else if (next.getBlock() instanceof EngineHouseBlock.Fitting f && f.job==EngineHouseBlock.Fitting.Job.ADMISSION || next.getBlock() instanceof CoastalStillBlock.Core || next.getBlock() instanceof ImpulseTurbineBlock || next.getBlock() instanceof SteamEngineBlock) {
                    uses++;
                }
            }
        }
    }
}
