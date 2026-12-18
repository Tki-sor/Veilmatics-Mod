package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.GlassDose;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.TankLink;
import io.github.tki_sor.veilmatics.simulation.WeirBalance;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A single, bounded stroke of an actual pump or valve, not a background network.
/// The route is a rooted breadth-first tree. Shared pipes pulse once for the sum of all downstream sinks.
final class FluidLine {
    static final int MAX_PIPES = ProcessWater.PIPE_LIMIT;
    private static final Comparator<Sink> DISPATCH =
            Comparator.comparing(Sink::reserve).thenComparingInt(Sink::room);
    private final ServerLevel level;
    private final ArrayList<Tube> tubes = new ArrayList<>();
    private final ArrayList<Sink> sinks = new ArrayList<>();
    private boolean hot, waterRoot, exhausted, shared, intake;
    private int room, capacity, available;
    private int mark = 4;
    private record Tube(BlockPos pos, Block block, int mask, int parent, @Nullable Direction from, int depth,
                        @Nullable LoomPart lane) {
        Tube(BlockPos pos, Block block, int mask, int parent, @Nullable Direction from, int depth) {
            this(pos, block, mask, parent, from, depth, null);
        }
        int id() { return lane == null ? 0 : lane.id(); }
    }
    private record Sink(BlockPos pos, Direction face, int pipe, boolean core, boolean reserve,
                        int room, int available, int volume, int capacity, @Nullable BlockPos valve) {}

    private FluidLine(ServerLevel level) { this.level = level; }

    record Gravity(BlockPos seat, FluidLine line, boolean closed) {}

    /// A gravity inlet may reach the foot of a real drop through one horizontal,
    /// unbranched bore. Unrelated lines in the rack do not gain pressure.
    static @Nullable Gravity gravity(ServerLevel level, BlockPos root, Direction from) {
        var line = new FluidLine(level);
        var seat = root.immutable();
        boolean closed = false;
        line.waterRoot = true;
        line.intake = true;
        if (!PowerCableBlock.activePosition(level,seat)) return null;
        if (Conduits.is(level.getBlockState(seat))) {
            if (!from.getAxis().isHorizontal()) return null;
            int id=LoomLinks.entry(level,seat,Kind.WATER,from);
            for (int span=0;span<PenstockBlock.LATERAL;span++) {
                var section=Conduits.find(level,seat,id);
                if (section==null || !section.sends(from) || line.alreadySeen(seat,from,id)) return null;
                int open=section.sides() & ~section.blocked();
                if (Integer.bitCount(open)!=2) return null;
                var upstream=Conduits.FACES[Integer.numberOfTrailingZeros(open & ~LoomPart.bit(from))];
                if (!upstream.getAxis().isHorizontal() || !section.accepts(upstream)) return null;
                var next=seat.relative(upstream);
                if (!PowerCableBlock.activePosition(level,next)) return null;
                int mate=LoomLinks.mate(level,seat,section,upstream);
                line.tubes.add(new Tube(seat,level.getBlockState(seat).getBlock(),open,span-1,from,span,section));
                line.shared=true;
                seat=next; from=upstream.getOpposite();
                var peer=level.getBlockState(seat);
                if (peer.getBlock() instanceof PenstockBlock && mate==0) break;
                if (!Conduits.is(peer) || mate<1) return null;
                id=mate;
            }
            if (!(level.getBlockState(seat).getBlock() instanceof PenstockBlock)) return null;
        }
        for (int depth = 0; depth <= PenstockBlock.LIMIT; depth++) {
            if (!PowerCableBlock.activePosition(level,seat)) return null;
            var state = level.getBlockState(seat);
            if (state.getBlock() instanceof SurgeTankBlock) {
                if (!FluidPipeBlock.inlet(level,seat,state,from)) return null;
                line.offer(seat,state,from,line.tubes.size()-1);
                line.finish();
                return line.hasReserve() ? new Gravity(seat,line,closed) : null;
            }
            if (!(state.getBlock() instanceof PenstockBlock) || from == Direction.UP) return null;
            closed |= PenstockBlock.closed(state);
            var index=line.tubes.size();
            line.tubes.add(new Tube(seat,state.getBlock(),PenstockBlock.bore(state),index-1,from,index));
            seat = seat.above();
            from = Direction.DOWN;
        }
        return null;
    }

    static FluidLine fromPipe(ServerLevel level, BlockPos root) {
        return build(level, root, null, false, false, 0);
    }

    /// A tapped lane is one explicit hydraulic endpoint, not a bus over all the
    /// adjacent valves. No artificial feed face for a bucket in the middle.
    static FluidLine tapped(ServerLevel level, BlockPos root, int id, boolean draw) {
        return build(level, root, null, false, draw, id);
    }

    static FluidLine intake(ServerLevel level, BlockPos root, Direction side) {
        return build(level, root, side, true, true, 0);
    }

    static FluidLine intake(ServerLevel level, BlockPos root, Direction side, int id) {
        return build(level, root, side, true, true, id);
    }

    static FluidLine fromPump(ServerLevel level, BlockPos outlet, Direction side, int id) {
        return build(level, outlet, side, true, false, id);
    }

    static FluidLine fromPump(ServerLevel level, BlockPos outlet, Direction supplySide) {
        return build(level, outlet, supplySide, true, false, 0);
    }

    /// Only fresh supplies have a set point. The return line, buckets, level
    /// probes and gravity draws must continue to see the actual free volume.
    static FluidLine makeup(ServerLevel level, BlockPos outlet, Direction side) {
        return makeup(level, outlet, side, 0);
    }

    static FluidLine makeup(ServerLevel level, BlockPos outlet, Direction side, int id) {
        var line = fromPump(level, outlet, side, id);
        if (line.mark == 4 || line.hot || line.exhausted) return line;
        line.room = 0;
        for (int i = 0; i < line.sinks.size(); i++) {
            var sink = line.sinks.get(i);
            int gap = Math.max(0, sink.capacity * line.mark / 4 - sink.volume);
            line.sinks.set(i, new Sink(sink.pos, sink.face, sink.pipe, sink.core, sink.reserve,
                    gap, sink.available, sink.volume, sink.capacity, sink.valve));
            line.room += gap;
        }
        if (line.sinks.size() > 1) line.sinks.sort(DISPATCH);
        return line;
    }

    int mark() { return mark; }
    boolean holding() { return mark < 4 && room == 0 && capacity > 0; }

    /// The ladle references its real feed face for branch animation, without
    /// claiming the graph for water. Other water sources still veto hot fills.
    static FluidLine fromLadle(ServerLevel level, BlockPos outlet, Direction supplySide) {
        return build(level, outlet, supplySide, false, false, 0);
    }

    private static FluidLine build(ServerLevel level, BlockPos root, @Nullable Direction from,
                                   boolean waterSource, boolean draw, int id) {
        var line = new FluidLine(level);
        if (!PowerCableBlock.activePosition(level, root)) return line;
        var first = PowerCableBlock.loaded(level, root);
        if (first == null) return line;
        line.waterRoot = waterSource;
        line.intake = draw;
        if (Conduits.is(first)) {
            if (from != null && id == 0) id = LoomLinks.entry(Conduits.at(level, root), Kind.WATER, from);
            var part = line.channel(root, id, from);
            if (part == null) return line;
            line.shared = true;
            line.tubes.add(new Tube(root.immutable(), first.getBlock(), line.outlets(part), -1, from, 0, part));
            line.scan();
        } else if (id != 0 || from != null && !FluidPipeBlock.inlet(level, root, first, from)) return line;
        else if (first.getBlock() instanceof FluidPipeBlock || from != null && (first.getBlock() instanceof ShuttleValveBlock
                || first.getBlock() instanceof SaddlePipeBlock)) {
            int passage = FluidPipeBlock.passage(first, from);
            if (from != null && (passage & (1 << from.ordinal())) == 0) return line;
            line.tubes.add(new Tube(root.immutable(), first.getBlock(), passage, -1, from, 0));
            line.scan();
        } else if (from != null) line.offer(root.immutable(), first, from, -1);
        line.finish();
        return line;
    }

    private @Nullable LoomPart channel(BlockPos pos, int id, @Nullable Direction entry) {
        if (id <= 0) return null;
        var part = Conduits.find(level, pos, id);
        if (part == null || part.kind() != Kind.WATER) return null;
        if (entry == null || (intake ? LoomLinks.sends(part, entry) : LoomLinks.receives(part, entry))) return part;
        return null;
    }

    /// A draw follows real flow backwards. A closed inlet can't become an
    /// outlet merely because the start of this sweep is a pump rather than a tap.
    private int outlets(LoomPart part) {
        return part.sides() & ~part.blocked() & (intake ? part.input() : part.output());
    }

    private void scan() {
        LongOpenHashSet seen = null;
        var cursor = new BlockPos.MutableBlockPos();
        for (int index = 0; index < tubes.size(); index++) {
            var tube = tubes.get(index);
            // A tube joined this search only after its chunk passed the active-position guard.
            // Borrow it for this six-face sweep only. Never retain chunks between strokes.
            int cx = tube.pos.getX() >> 4, cz = tube.pos.getZ() >> 4;
            var chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (Direction side : FluidPipeBlock.SIDES) {
                if (side == tube.from) continue;
                boolean open = (tube.mask & (1 << side.ordinal())) != 0;
                // A clamp senses its own pipe even if its flank is capped.
                if (!open && tube.lane == null && !(tube.block instanceof FluidPipeBlock)) continue;
                cursor.setWithOffset(tube.pos, side);
                if (seen == null ? alreadySeen(cursor, side) : seen.contains(cursor.asLong())) continue;
                boolean local = cursor.getX() >> 4 == cx && cursor.getZ() >> 4 == cz;
                var next = local ? chunk.getBlockState(cursor) : PowerCableBlock.loaded(level, cursor);
                if (next == null || next.isAir()) continue;
                if (next.getBlock() instanceof MakeupValveBlock) {
                    if (next.getValue(MakeupValveBlock.FACING) == side.getOpposite()
                            && !next.getValue(MakeupValveBlock.POWERED) && PowerCableBlock.activePosition(level, cursor)
                            && (tube.lane == null ? tube.block instanceof FluidPipeBlock
                                : LoomGauge.id(level, tube.pos, side) == tube.id()))
                        mark = Math.min(mark, next.getValue(MakeupValveBlock.MARK));
                    continue;
                }
                if (!open) continue;
                boolean sharedCell = Conduits.is(next);
                boolean conduit = sharedCell || next.getBlock() instanceof FluidPipeBlock || next.getBlock() instanceof ShuttleValveBlock
                        || next.getBlock() instanceof SaddlePipeBlock;
                if (!(conduit || next.getBlock() instanceof ProcessBuffer.Host
                        || next.getBlock() instanceof WeirBlock || next.getBlock() instanceof CisternValveBlock
                        || next.getBlock() instanceof EtchingPart.Port || next.getBlock() instanceof FoundryTuyere || next.getBlock() instanceof BlastStoveBlock.Jacket
                        || next.getBlock() instanceof HeadRunnerBlock || next.getBlock() instanceof RiverPumpBlock
                        || next.getBlock() instanceof AqueductBlock || next.getBlock() instanceof WellGalleryBlock || next.getBlock() instanceof DamPlant.Intake || next.getBlock() instanceof WaterworksBlock.Port || next.getBlock() instanceof SteamCondenserBlock.Drain
                        || next.getBlock() instanceof RelayPumpBlock || next.getBlock() instanceof RefluxStillBlock)) continue;
                if (local ? !level.isInWorldBounds(cursor) || !level.getWorldBorder().isWithinBounds(cursor)
                        : !PowerCableBlock.activePosition(level, cursor)) continue;
                Direction back = side.getOpposite();
                if (conduit) {
                    int mate = tube.lane == null ? 0 : LoomLinks.mate(level, tube.pos, tube.lane, side);
                    LoomPart lane = null;
                    if (sharedCell) {
                        int id = tube.lane == null ? LoomLinks.entry(Conduits.at(level, cursor), Kind.WATER, back) : mate;
                        lane = channel(cursor, id, back);
                        if (lane == null || alreadySeen(cursor, back, id)) continue;
                    } else if (mate != 0) continue;
                    // The position-only cache is for ordinary single-bore blocks.
                    // Crossings and composite ducts each carry a second local identity.
                    boolean saddle = next.getBlock() instanceof SaddlePipeBlock;
                    if (saddle && seen != null && alreadySeen(cursor, back)) continue;
                    int passage = lane == null ? FluidPipeBlock.passage(next, back) : outlets(lane);
                    if (lane == null && (passage & (1 << back.ordinal())) == 0) continue;
                    if (tubes.size() >= MAX_PIPES) {
                        exhausted = true;
                        sinks.clear();
                        return;
                    }
                    if (seen == null && tubes.size() == 6) {
                        seen = new LongOpenHashSet(24);
                        for (var prior : tubes) if (prior.lane == null && !(prior.block instanceof SaddlePipeBlock))
                            seen.add(prior.pos.asLong());
                    }
                    if (seen != null && !saddle && lane == null) seen.add(cursor.asLong());
                    shared |= lane != null;
                    tubes.add(new Tube(cursor.immutable(), next.getBlock(), passage, index, back, tube.depth + 1, lane));
                } else if (tube.lane == null) {
                    offer(cursor.immutable(), next, back, index);
                } else {
                    var target = LoomHydraulics.port(level, tube.pos, tube.lane, side, next);
                    if (target == Role.PRODUCT && next.getBlock() instanceof SteamGeneratorBlock) {
                        // A condensate nipple is not a second fill port for the boiler.
                        waterRoot = true;
                        continue;
                    }
                    if (target != null) offer(cursor.immutable(), next, back, index,
                            target == Role.MEDIUM && next.getBlock() instanceof ProcessBuffer.Host host
                                    && host.hasCore());
                }
            }
        }
    }

    private boolean alreadySeen(BlockPos cursor, @Nullable Direction entry) {
        return alreadySeen(cursor, entry, 0);
    }

    private boolean alreadySeen(BlockPos cursor, @Nullable Direction entry, int id) {
        for (int i = 0; i < tubes.size(); i++) {
            Tube prior = tubes.get(i);
            if (prior.id() == id && prior.pos.equals(cursor) && (!(prior.block instanceof SaddlePipeBlock)
                    || prior.mask == SaddlePipeBlock.passage(entry))) return true;
        }
        return false;
    }

    private void offer(BlockPos pos, BlockState state, Direction side, int tube) {
        offer(pos, state, side, tube, false);
    }

    private void offer(BlockPos pos, BlockState state, Direction side, int tube, boolean second) {
        if (FluidPipeBlock.sealed(state.getBlock())) return;
        BlockPos valve = null;
        if(state.getBlock() instanceof EtchingPart.Settler){
            waterRoot=true;
            var drain=intake?EtchSettlingTank.drain(level,pos,side):null;
            if(drain==null)return;
            for(var other:sinks)if(other.pos.equals(pos))return;
            shared=true;
            int stock=drain.owner().volume();
            sinks.add(new Sink(pos,side,tube,false,true,0,stock,stock,EtchSettlingTank.CAPACITY,pos));
            return;
        }
        if(state.getBlock() instanceof EtchingPart.Port part && part.role().equals(EtchingPart.WATER)){
            if(intake)return;
            var plug=EtchingGallery.intake(level,pos,side);
            var owner=plug==null?null:plug.tank(0);
            if(owner==null)return;
            waterRoot=true;
            for(var sink:sinks)if(sink.pos.equals(owner.getBlockPos()))return;
            int amount=owner.water(),max=Math.max(amount,owner.capacity());
            shared=true;sinks.add(new Sink(owner.getBlockPos(),side,tube,false,false,max-amount,0,amount,max,pos));
            return;
        }
        if(state.getBlock() instanceof AqueductBlock){
            waterRoot=true;var port=AqueductCell.terminal(level,pos,side);
            if(port==null||port.out()!=intake)return;
            for(var sink:sinks)if(sink.pos.equals(pos))return;
            shared=true;sinks.add(new Sink(pos.immutable(),side,tube,false,true,intake?0:port.room(),intake?port.stock():0,
                    port.stock(),AqueductBlock.CAP,pos.immutable()));return;
        }
        if(state.getBlock() instanceof CoastalStillBlock.Port){
            waterRoot=true;var tap=intake?DistillationBody.tap(level,pos,side):null;
            if(tap==null)return;var owner=tap.body().getBlockPos();
            for(var sink:sinks)if(sink.pos.equals(owner))return;
            shared=true;sinks.add(new Sink(owner,side,tube,false,true,0,tap.body().fresh(),tap.body().fresh(),tap.body().storage(),pos));return;
        }
        if (state.getBlock() instanceof WellGalleryBlock well) {
            waterRoot=true;
            if (intake==well.recharge() || !(level.getBlockEntity(pos) instanceof WellGalleryEntity e) || e.handle(level,side)==null) return;
            for(var old:sinks)if(old.pos.equals(pos))return;
            shared=true;int room=well.recharge()?e.rechargeRoom(level):0,draw=well.recharge()?0:e.sump;
            // Spare water fills factory process tanks before going underground.
            sinks.add(new Sink(pos.immutable(),side,tube,false,true,room,draw,e.sump,e.sump+room,pos.immutable()));
            return;
        }
        if(state.getBlock() instanceof SteamTrainBlock.ReturnTap){
            waterRoot=true;var port=intake?SteamTrainCondenser.port(level,pos,side):null;
            if(port==null)return;
            for(var sink:sinks)if(sink.pos.equals(port.core()))return;
            shared=true;sinks.add(new Sink(port.core(),side,tube,false,true,0,port.stock(),port.stock(),port.capacity(),pos));
            return;
        }
        if (state.getBlock() instanceof SteamCondenserBlock.Drain) {
            waterRoot = true;
            var drain = intake ? CondenserBody.drain(level,pos,side) : null;
            if (drain == null) return;
            var owner = drain.owner().getBlockPos();
            for (var sink : sinks) if (sink.pos.equals(owner)) return;
            shared = true;
            sinks.add(new Sink(owner,side,tube,false,true,0,drain.owner().clean(),drain.owner().clean(),
                    CondenserBody.capacity(VoxelPlant.read(level,pos)),pos));
            return;
        }
        if(state.getBlock() instanceof DamPlant.Intake){waterRoot=true;
            var h=ReservoirEntity.intake(level,pos,side);if(h==null||h.out()!=intake)return;
            var owner=h.body().getBlockPos();for(var s:sinks)if(s.pos.equals(owner))return;
            shared=true;sinks.add(new Sink(owner,side,tube,false,true,intake?0:h.room(),h.available(),h.body().volume(),h.room()+h.body().volume(),pos));return;
        }
        if (state.getBlock() instanceof WaterworksBlock.Port) {
            waterRoot=true;
            var tap=WaterworksEntity.tap(level,pos,side);
            if(tap==null || tap.out()!=intake)return;
            var owner=tap.owner().getBlockPos();
            for(var sink:sinks)if(sink.pos.equals(owner))return;
            shared=true;
            sinks.add(new Sink(owner,side,tube,false,true,tap.room(),tap.available(),tap.owner().volume(),
                    tap.owner().rack.courses().capacity(),pos));
            return;
        }
        if (state.getBlock() instanceof FoundryTuyere) {
            waterRoot=true;
            var root=intake?null:FoundryTuyere.owner(level,pos,side);
            if(root==null)return;
            valve=pos;pos=root;state=level.getBlockState(root);shared=true;
        } else if (state.getBlock() instanceof CisternValveBlock) {
            if (state.getValue(CisternValveBlock.FACING) != side) return;
            waterRoot = true;
            var root = CisternValveBlock.service(level, pos, side, intake);
            if (root == null) return;
            valve = pos;
            pos = root;
            state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof SurgeTankBlock)) return;
            // Two otherwise ordinary runs may now share a service tank.
            shared = true;
        } else if (state.getBlock() instanceof BlastStoveBlock.Jacket) {
            var root = intake ? null : BlastStoveBlock.Jacket.coolant(level,pos,side);
            if (root == null) return;
            valve = pos;
            pos = root;
            state = level.getBlockState(pos);
            shared = true;
        }
        var ports = MachinePorts.resolve(level, pos, state);
        if ((state.getBlock() instanceof RiverPumpBlock || state.getBlock() instanceof HeadRunnerBlock
                || state.getBlock() instanceof RefluxStillBlock)
                && ports.side(Role.PRODUCT) == side) waterRoot = true;
        if (state.getBlock() instanceof BucketDockBlock && ports.side(Role.WATER) == side) waterRoot = true;
        if (state.getBlock() instanceof SteamGeneratorBlock && ports.side(Role.PRODUCT) == side) waterRoot = true;
        if (state.getBlock() instanceof WeirBlock
                && (ports.side(Role.PRODUCT) == side || ports.side(Role.BYPRODUCT) == side)) waterRoot = true;
        if (state.getBlock() instanceof RelayPumpBlock
                && (ports.side(Role.PRODUCT) == side || ports.side(Role.WATER) == side)) waterRoot = true;
        if (!(state.getBlock() instanceof ProcessBuffer.Host host) || host.tankCapacity() <= 0) return;
        boolean core = valve == null && (second || !host.waterFace(state,ports,side));
        if (host instanceof SurgeTankBlock || host instanceof BlastFoundryBlock || host instanceof InductionHearth)
            for (var existing : sinks) if (existing.pos.equals(pos)) return;
        if (core && (!host.hasCore() || ports.side(Role.MEDIUM) != side)) return;
        waterRoot |= !core;
        int max = core ? ProcessWater.QUENCH_LAVA_MB : host.tankCapacity();
        var buffer = ProcessBuffer.get(level, pos, false);
        int amount = buffer == null ? 0 : core ? buffer.lavaMb() : buffer.waterMb();
        boolean reserve = host instanceof SurgeTankBlock;
        if (reserve && buffer != null) {
            var stack = buffer.column(level);
            if (stack != null) {
                max = stack.capacity();
                amount += stack.overhead();
            }
        }
        int canDraw = !reserve || valve != null && !intake || SurgeTankBlock.paused(level, pos) ? 0
                : ProcessBuffer.valve(level, pos).available(amount);
        sinks.add(new Sink(pos, side, tube, core, reserve,
                max - amount, canDraw, amount, max, valve));
    }

    private void finish() {
        if (sinks.isEmpty()) return;
        hot = !waterRoot;
        if (!hot) sinks.removeIf(Sink::core);
        for (var sink : sinks) {
            room += sink.room;
            capacity += sink.capacity;
            available += sink.available;
        }
        if (sinks.size() > 1) sinks.sort(DISPATCH);
    }
    /// The high part of a crossing exists only on one axis. No second graph
    /// search: take the crest of this bounded pressure zone, not a neighbour.
    int crest16(BlockPos nozzle) {
        int top = 16 * nozzle.getY() + 8;
        for (var tube : tubes) {
            int y = 16 * tube.pos.getY() + (tube.lane == null ? 8 : tube.lane.y());
            if (tube.block instanceof SaddlePipeBlock && y + 5 > top
                    && SaddlePipeBlock.upper(level.getBlockState(tube.pos)) == tube.mask) y += 5;
            top = Math.max(top, y);
        }
        for (var sink : sinks) {
            // The registered inventory can sit high above a volumetric inlet. The real
            // water path ends at its socket, not at the machine controller's height.
            var valve = sink.valve == null ? null : level.getBlockState(sink.valve).getBlock();
            if (!(valve instanceof EtchingPart.Port) && !(valve instanceof DamPlant.Intake) && !(valve instanceof WaterworksBlock.Port) && !(valve instanceof SteamCondenserBlock.Drain) && !(valve instanceof FoundryTuyere))
                top = Math.max(top, 16 * sink.pos.getY() + 8);
            if (sink.valve != null) top = Math.max(top, 16 * sink.valve.getY() + 8);
        }
        return top;
    }

    /// Static pipe crest plus true receiving waterline. A single foreign
    /// terrain reservoir is a finite tailrace; block an unidentified buffer
    /// or a pipe branch returning to the source rather than inventing head.
    int openWaterHeight16(BlockPos mouth,BlockPos source,int stroke) {
        int high=receivingHead16(mouth,source,stroke,false);
        for(var sink:sinks){
            if(sink.valve==null)continue;var st=PowerCableBlock.loaded(level,sink.valve);
            if(st!=null && st.getBlock() instanceof WaterworksBlock.Port){
                var tap=WaterworksEntity.tap(level,sink.valve,sink.face);if(tap==null||tap.out())return Integer.MAX_VALUE;
                high=Math.max(high,tap.owner().rack.courses().surface16(tap.owner().volume()+Math.min(stroke,tap.room())));
            }
        }
        return high;
    }
    int receivingHead16(BlockPos rotor,@Nullable BlockPos source,int maximumStroke,boolean hydro){
        int high=crest16(rotor);
        for(var sink:sinks){
            if(sink.pos.equals(source))return Integer.MAX_VALUE;
            if(!sink.reserve)continue;
            if(sink.valve==null){if(hydro)return Integer.MAX_VALUE;continue;}
            var port=PowerCableBlock.loaded(level,sink.valve);
            if(port!=null&&port.getBlock() instanceof AqueductBlock){
                var t=AqueductCell.terminal(level,sink.valve,sink.face);
                if(t==null||t.out())return Integer.MAX_VALUE;
                high=Math.max(high,sink.valve.getY()*16+4+Math.ceilDiv(9*(t.stock()+Math.min(maximumStroke,t.room())),AqueductBlock.CAP));continue;
            }
            if(port==null||!(port.getBlock() instanceof DamPlant.Intake)){if(hydro)return Integer.MAX_VALUE;continue;}
            var tap=ReservoirEntity.intake(level,sink.valve,sink.face);
            if(tap==null)return Integer.MAX_VALUE;
            var dst=tap.body();var chart=dst.chart(level,VoxelPlant.read(level,sink.valve));
            high=Math.max(high,(int)Math.ceil(chart.surfaceY(dst.volume()+Math.min(maximumStroke,tap.room()))*16));
        }
        return high;
    }
    /// Tailwater for a wheel that can discharge to a *different* finite reservoir.
    /// A full receiving tower has its real waterline, not merely a pipe socket at its foot.
    int wheelTail16(BlockPos lip,BlockPos source,int transfer){
        int top=crest16(lip);
        for(var sink:sinks){
            if(sink.pos.equals(source))return Integer.MAX_VALUE;
            if(!sink.reserve)continue;
            var st=PowerCableBlock.loaded(level,sink.pos);if(st==null)return Integer.MAX_VALUE;
            if(st.getBlock() instanceof SurgeTankBlock){
                var tank=ProcessBuffer.get(level,sink.pos,false);if(tank==null)return Integer.MAX_VALUE;
                int high=sink.pos.getY()*16+(int)Math.ceil(16*io.github.tki_sor.veilmatics.simulation.TowerHead.surface(tank.stock(level)+Math.min(transfer,sink.room)));
                top=Math.max(top,high);continue;
            }
            if(sink.valve==null)return Integer.MAX_VALUE;
            var tap=ReservoirEntity.intake(level,sink.valve,sink.face);if(tap==null||tap.body().getBlockPos().equals(source))return Integer.MAX_VALUE;
            var body=tap.body();var chart=body.chart(level,VoxelPlant.read(level,sink.valve));if(!chart.certain())return Integer.MAX_VALUE;
            top=Math.max(top,(int)Math.ceil(16*chart.surfaceY(body.volume()+Math.min(transfer,tap.room()))));
        }
        return top;
    }
    /// Ordinary process transfers retain their original price. For an actual
    /// terrain reservoir, a lift spanning multiple drops must cost more than
    /// could be recovered by cascading the same water back down the valley.
    int relayPrice(FluidLine delivery,BlockPos pump,int stroke){
        int base=io.github.tki_sor.veilmatics.simulation.RelayGear.J_PER_MB;
        boolean terrain=false;int lowest=Integer.MAX_VALUE;
        for(var sink:sinks){
            if(sink.available<=0)continue;
            int y=(sink.valve==null?sink.pos:sink.valve).getY()*16;
            if(sink.valve!=null&&PowerCableBlock.loaded(level,sink.valve)!=null&&level.getBlockState(sink.valve).getBlock() instanceof DamPlant.Intake){
                var tap=ReservoirEntity.intake(level,sink.valve,sink.face);
                if(tap!=null&&tap.out()){
                    terrain=true;var body=tap.body();var basin=body.chart(level,VoxelPlant.read(level,sink.valve));
                    y=(int)Math.floor(basin.surfaceY(body.volume()-Math.min(stroke,tap.available()))*16);
                }
            }
            lowest=Math.min(lowest,y);
        }
        if(!terrain)for(var sink:delivery.sinks)if(sink.valve!=null&&level.getBlockState(sink.valve).getBlock() instanceof DamPlant.Intake){terrain=true;break;}
        if(!terrain||lowest==Integer.MAX_VALUE)return base;
        int crest=delivery.receivingHead16(pump,null,stroke,false);
        // At most one joule can be recovered from a millibucket per four blocks.
        if(crest==Integer.MAX_VALUE)return 0;
        int height=Math.clamp((long)crest-lowest,0,1_000_000);return base+height/64;
    }
    int length() { return tubes.size(); }
    boolean hot() { return hot; }
    int machines() { return sinks.size(); }
    boolean exhausted() { return exhausted; }
    int room() { return room; }
    int capacity() { return capacity; }
    int available() { return available; }
    FluidResource medium() { return FluidResource.of(hot ? Fluids.LAVA : Fluids.WATER); }

    /// An upstream relay must find a real buffer, not a prefilled process tank.
    boolean hasReserve() {
        for (var sink : sinks) if (sink.reserve) return true;
        return false;
    }

    boolean feeds(BlockPos machine) {
        for (var sink : sinks) if (sink.pos.equals(machine)) return true;
        return false;
    }

    boolean hasReserveWater() {
        for (var sink : sinks) if (sink.reserve && sink.volume > 0) return true;
        return false;
    }

    /// Single-bore graphs are undirected, so testing the other root suffices.
    /// Check-valved lanes can instead meet downstream. Compare their local IDs;
    /// a shared coordinate alone does not imply a hydraulic short.
    boolean sharesCircuit(FluidLine other) {
        if (exhausted || other.exhausted || level != other.level) return true;
        if (shared || other.shared) {
            for (var node : other.tubes) if (alreadySeen(node.pos, node.from, node.id())) return true;
            for (var a : sinks) for (var b : other.sinks) if (a.core == b.core && a.pos.equals(b.pos)) return true;
            return false;
        }
        if (!tubes.isEmpty() && !other.tubes.isEmpty()) return alreadySeen(
                other.tubes.getFirst().pos, other.tubes.getFirst().from);
        if (sinks.isEmpty() || other.sinks.isEmpty()) return false;
        if (tubes.isEmpty()) {
            var root = sinks.getFirst().pos;
            for (var sink : other.sinks) if (sink.pos.equals(root)) return true;
        } else {
            var root = other.sinks.getFirst().pos;
            for (var sink : sinks) if (sink.pos.equals(root)) return true;
        }
        return false;
    }

    /// Draw and supply are nested in one transaction. A refused recipient
    /// restores the intake AND its two flow records. Neither glass nor a
    /// mechanical register can see a preview or a failed stroke.
    int passTo(FluidLine outlet, int amount) {
        if (amount <= 0 || available <= 0 || outlet.room <= 0 || hot || outlet.hot
                || sharesCircuit(outlet) || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        try (var tx = Transaction.openRoot()) {
            int moved = draw(Math.min(outlet.room,amount), tx);
            if (moved == 0 || outlet.supply(moved,tx) != moved) return 0;
            tx.commit();
            return moved;
        }
    }

    int supply(int amount, @Nullable TransactionContext parent) {
        return push(amount, parent, 0);
    }

    int deficit(int floor) {
        int gap = 0;
        for (var sink : sinks) gap += need(sink, floor);
        return gap;
    }

    /// One tank draw, at most one stroke on each disjoint branch. Nested
    /// commits, including the gauge and sight-glass records, all roll back
    /// together if either branch has changed while making a delivery.
    boolean divide(FluidLine main, FluidLine overflow, WeirBalance.Split gate, int floor) {
        int requested = gate.total();
        if (requested == 0 || requested > available || hot || main.hot || overflow.hot
                || main.hasReserve() || overflow.hasReserve() || main.sharesCircuit(overflow)
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
        try (var tx = Transaction.openRoot()) {
            if (draw(requested, tx) != requested
                    || main.push(gate.main(), tx, gate.priming() ? floor : 0) != gate.main()
                    || overflow.supply(gate.spill(), tx) != gate.spill()) return false;
            tx.commit();
            return true;
        }
    }

    private int need(Sink sink, int floor) {
        if (floor == 0) return sink.room;
        return sink.reserve ? 0 : WeirBalance.shortfall(sink.capacity, sink.volume, floor);
    }

    private int push(int amount, @Nullable TransactionContext parent, int floor) {
        if (amount <= 0 || room == 0 || shared && intake) return 0;
        var medium = medium();
        int remaining = Math.min(amount, room);
        int offered = remaining;
        try (var tx = Transaction.open(parent)) {
            var stroke = new Stroke(false);
            for (int group = 0; group < 2 && remaining > 0; group++) {
                int count = 0;
                for (var sink : sinks)
                    if (sink.reserve == (group == 1) && need(sink, floor) > 0) count++;
                for (int i = 0; i < sinks.size(); i++) {
                    var sink = sinks.get(i);
                    int deficit = need(sink, floor);
                    if (sink.reserve != (group == 1) || deficit <= 0) continue;
                    // Smaller deficits go first. Round down so the final mB reaches
                    // the emptiest inlet, not the same already-fuller inlet on every stroke.
                    int requested = Math.min(deficit, hot ? remaining : remaining / count);
                    count--;
                    if (requested == 0) continue;
                    var handler = endpoint(sink);
                    if (handler == null) continue;
                    int accepted = handler.insert(0, medium, requested, tx);
                    if (accepted <= 0) continue;
                    stroke.book(i, accepted);
                    remaining -= accepted;
                    if (remaining == 0) break;
                }
            }
            if (offered == remaining) return 0;
            stroke.finish(tx);
            tx.commit();
        }
        return offered - remaining;
    }

    int draw(int amount, TransactionContext parent) {
        if (amount <= 0 || available == 0 || hot || shared && !intake) return 0;
        var medium = medium();
        int remaining = Math.min(amount, available);
        int requested = remaining;
        try (var tx = Transaction.open(parent)) {
            var stroke = new Stroke(true);
            for (int i = 0; i < sinks.size(); i++) {
                var sink = sinks.get(i);
                if (sink.available <= 0) continue;
                var handler = endpoint(sink);
                if (handler == null) continue;
                int moved = handler.extract(0, medium, Math.min(remaining, sink.available), tx);
                if (moved <= 0) continue;
                stroke.book(i, moved);
                remaining -= moved;
                if (remaining == 0) break;
            }
            if (requested == remaining) return 0;
            stroke.finish(tx);
            tx.commit();
        }
        return requested - remaining;
    }

    private @Nullable ResourceHandler<FluidResource> endpoint(Sink sink) {
        // Recheck the wall, selected direction and effective owner at transaction time.
        if (sink.valve != null) {
            var shell = PowerCableBlock.loaded(level,sink.valve);
            if(shell!=null&&shell.getBlock() instanceof AqueductBlock){
                var t=AqueductCell.terminal(level,sink.valve,sink.face);return t!=null&&t.out()==intake?t:null;
            }
            if(shell!=null&&shell.getBlock() instanceof EtchingPart.Settler)
                return intake&&sink.pos.equals(sink.valve)?EtchSettlingTank.drain(level,sink.valve,sink.face):null;
            if(shell!=null&&shell.getBlock() instanceof EtchingPart.Port){
                var plug=intake?null:EtchingGallery.intake(level,sink.valve,sink.face);
                var owner=plug==null?null:plug.tank(0);
                return owner!=null&&sink.pos.equals(owner.getBlockPos())?plug:null;
            }
            if(shell!=null&&shell.getBlock() instanceof CoastalStillBlock.Port){
                var tap=intake?DistillationBody.tap(level,sink.valve,sink.face):null;
                return tap!=null&&tap.body().getBlockPos().equals(sink.pos)?tap:null;
            }
            if(shell!=null && shell.getBlock() instanceof WellGalleryBlock well){
                if(well.recharge()==intake || !sink.valve.equals(sink.pos))return null;
                return level.getBlockEntity(sink.pos) instanceof WellGalleryEntity e?e.handle(level,sink.face):null;
            }
            if(shell!=null&&shell.getBlock() instanceof SteamTrainBlock.ReturnTap){
                var tapped=intake?SteamTrainCondenser.port(level,sink.valve,sink.face):null;
                return tapped!=null&&sink.pos.equals(tapped.core())?tapped:null;
            }
            if (shell!=null && shell.getBlock() instanceof SteamCondenserBlock.Drain) {
                var drain = intake ? CondenserBody.drain(level,sink.valve,sink.face) : null;
                return drain!=null && sink.pos.equals(drain.owner().getBlockPos()) ? drain : null;
            }
            if(shell!=null && shell.getBlock() instanceof DamPlant.Intake){var h=ReservoirEntity.intake(level,sink.valve,sink.face);
                return h!=null&&h.out()==intake&&sink.pos.equals(h.body().getBlockPos())?h:null;}
            if(shell!=null && shell.getBlock() instanceof FoundryTuyere) {
                var tap=intake?null:FoundryTuyere.port(level,sink.valve,sink.face);
                return tap!=null && tap.core().equals(sink.pos)?tap:null;
            }
            if(shell!=null && shell.getBlock() instanceof WaterworksBlock.Port) {
                var tap=WaterworksEntity.tap(level,sink.valve,sink.face);
                return tap!=null && tap.out()==intake && sink.pos.equals(tap.owner().getBlockPos())?tap:null;
            }
            var owner = shell != null && shell.getBlock() instanceof BlastStoveBlock.Jacket
                    ? (intake ? null : BlastStoveBlock.Jacket.coolant(level,sink.valve,sink.face))
                    : CisternValveBlock.service(level,sink.valve,sink.face,intake);
            if (!sink.pos.equals(owner)) return null;
        }
        var buffer = ProcessBuffer.get(level,sink.pos,true);
        if (sink.valve != null && buffer != null && buffer.getBlockState().getBlock() instanceof SurgeTankBlock)
            return buffer.handler(null,false);
        return buffer == null ? null : buffer.pipeHandler(sink.face, sink.core);
    }

    /// A short equalizing run uses the same receipts as a pump stroke,
    /// but never offers water to an unrelated T-branch. The two tank faces
    /// and every bore are checked again in the direction actually travelled.
    static boolean equalize(ServerLevel level, ProcessBuffer source, ProcessBuffer target, BlockPos start,
                            BlockPos end, Direction along, int drop, int amount) {
        if (source == target || !along.getAxis().isHorizontal() || amount <= 0 || amount > TankLink.STROKE
                || drop < 0 || drop > TankLink.MAX_DROP || Transaction.getLifecycle() != Transaction.Lifecycle.NONE)
            return false;
        int width = start.distManhattan(end);
        if (width < 2 || width > TankLink.MAX_SPAN || !start.relative(along, width).equals(end)
                || !(source.getBlockState().getBlock() instanceof SurgeTankBlock)
                || !(target.getBlockState().getBlock() instanceof SurgeTankBlock)
                || SurgeTankBlock.paused(level, source.getBlockPos())
                || SurgeTankBlock.paused(level, target.getBlockPos())) return false;
        Direction from = drop == 0 ? along : Direction.DOWN;
        Direction to = drop == 0 ? along.getOpposite() : Direction.DOWN;
        boolean wall = !start.equals(source.getBlockPos());
        if (wall && !source.getBlockPos().equals(CisternValveBlock.service(level, start, from, true))) return false;
        var outlet = source.handler(wall ? null : from, false);
        if (outlet == null) return false;
        var line = new FluidLine(level);
        line.waterRoot = true;
        BlockPos cursor = start;
        LoomPart previous = null;
        int length = width + 2 * drop;
        for (int step = 1; step < length; step++) {
            Direction move = step <= drop ? Direction.DOWN : step <= width + drop ? along : Direction.UP;
            Direction next = step < drop ? Direction.DOWN : step < width + drop ? along : Direction.UP;
            var origin = cursor;
            cursor = cursor.relative(move);
            var state = EqualizingValveBlock.active(level, cursor);
            if (state == null) return false;
            int id = EqualizerRoute.handoff(level, origin, previous, move, state);
            if (id < 0) return false;
            var back = move.getOpposite();
            if (id == 0) {
                if (!EqualizingValveBlock.bore(state, back, next)) return false;
                line.tubes.add(new Tube(cursor, state.getBlock(), FluidPipeBlock.passage(state, back),
                        step - 2, back, step - 1));
                previous = null;
            } else {
                previous = line.channel(cursor, id, back);
                if (previous == null || !previous.sends(next)) return false;
                line.tubes.add(new Tube(cursor, state.getBlock(), line.outlets(previous), step - 2, back,
                        step - 1, previous));
                line.shared = true;
            }
        }
        var inlet = EqualizingValveBlock.active(level, end);
        if (inlet == null || !cursor.equals(end.relative(to))
                || EqualizerRoute.handoff(level, cursor, previous, to.getOpposite(), inlet) != 0) return false;
        if (end.equals(target.getBlockPos())) {
            if (!FluidPipeBlock.inlet(level, end, inlet, to)) return false;
        } else if (!target.getBlockPos().equals(CisternValveBlock.service(level, end, to, false))) return false;
        line.offer(end, inlet, to, line.tubes.size() - 1);
        line.finish();
        if (line.room < amount || line.sinks.size() != 1) return false;
        try (var tx = Transaction.openRoot()) {
            if (outlet.extract(0, line.medium(), amount, tx) != amount || line.supply(amount, tx) != amount)
                return false;
            tx.commit();
            return true;
        }
    }

    /// One source releases at most a bucket per pressure stroke, and only into the working band. Never fill another reserve.
    int relieve(ProcessBuffer source, Direction face, int budget) {
        if (hot || budget <= 0 || room == 0 || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        var port = source.handler(face, false);
        if (port == null) return 0;
        try (var tx = Transaction.openRoot()) {
            int amount = push(Math.min(ProcessWater.EMERGENCY_MB, budget), tx, ProcessWater.LOW_MARK_MB);
            if (amount <= 0 || port.extract(0, medium(), amount, tx) != amount) return 0;
            tx.commit();
            return amount;
        }
    }

    /// Keep route changes private until the root transaction succeeds, including bucket simulations.
    private final class Stroke extends SnapshotJournal<Boolean> {
        private final boolean reverse;
        private final int[] load = new int[tubes.size()];
        private final int[] exits = new int[tubes.size()];
        // Keep the exact split only while metering or showing distinct composite outlets.
        private final boolean inspected = GlassPulse.watched(level);
        private final boolean observing = inspected || GridObservers.enabled(level);
        private int @Nullable [] sent = observing || shared ? new int[sinks.size()] : null;
        Stroke(boolean reverse) { this.reverse = reverse; }
        void book(int index, int amount) {
            var sink = sinks.get(index);
            // Record an exact terminal split only if a rotor actually sits
            // there. load[] already gives each pipe-to-pipe edge its size.
            if (sent == null && sink.pipe >= 0 && PipePickup.fitted(level, tubes.get(sink.pipe).pos))
                sent = new int[sinks.size()];
            if (sent != null) sent[index] += amount;
            if (sink.pipe < 0) return;
            load[sink.pipe] += amount;
            exits[sink.pipe] |= GlassDose.outlet(sink.face.getOpposite().ordinal(), amount);
        }
        void finish(TransactionContext tx) {
            if (load.length == 0 && sent == null) return;
            for (int i = load.length - 1; i > 0; i--) {
                if (load[i] <= 0) continue;
                var tube = tubes.get(i);
                load[tube.parent] += load[i];
                exits[tube.parent] |= GlassDose.outlet(tube.from.getOpposite().ordinal(), load[i]);
            }
            updateSnapshots(tx);
        }
        @Override protected Boolean createSnapshot() { return Boolean.TRUE; }
        @Override protected void revertToSnapshot(Boolean previous) {}
        private void edge(BlockPos from, BlockPos to, int amount) {
            GridObservers.wetEdge(level, reverse ? to : from, reverse ? from : to, amount, hot);
        }
        /// Every committed outgoing edge contributes exactly once, even
        /// when two lanes in one conduit feed different receivers this tick.
        private void wet(Tube tube, Direction exit, int amount) {
            Conduits.flow(level, tube.pos, tube.id(), hot ? -amount : amount,
                    reverse ? exit : tube.from, reverse ? tube.from : exit);
        }
        @Override protected void onRootCommit(Boolean before) {
            if (sent != null) {
                for (int i = 0; i < sent.length; i++) {
                    if (sent[i] == 0) continue;
                    var terminal = sinks.get(i);
                    var at = terminal.valve == null ? terminal.pos : terminal.valve;
                    var inlet = terminal.pipe < 0 ? at.relative(terminal.face) : tubes.get(terminal.pipe).pos;
                    if (observing) edge(inlet, at, sent[i]);
                    if (terminal.pipe < 0) continue;
                    var last = tubes.get(terminal.pipe);
                    PipePickup.cross(level, inlet, last.id(), terminal.face.getOpposite(), !reverse, hot, sent[i]);
                    if (last.lane != null) wet(last, terminal.face.getOpposite(), sent[i]);
                    else if (inspected) GlassPulse.face(level, inlet, terminal.face.getOpposite(), !reverse, sent[i], hot);
                }
            }
            for (int i = 0; i < load.length; i++) {
                if (load[i] <= 0) continue;
                var tube = tubes.get(i);
                // An external capability can both fill and draw through this root
                // within ten ticks. Balance its missing face without a phantom pipe.
                if (tube.from != null) {
                    PipePickup.cross(level, tube.pos, tube.id(), tube.from, reverse, hot, load[i]);
                    if (tube.parent >= 0) {
                        var upstream = tubes.get(tube.parent);
                        PipePickup.cross(level, upstream.pos, upstream.id(), tube.from.getOpposite(), !reverse, hot, load[i]);
                        if (upstream.lane != null) wet(upstream, tube.from.getOpposite(), load[i]);
                    }
                }
                if (observing && tube.from == null) {
                    GridObservers.wetTap(level, tube.pos, load[i], reverse, hot);
                } else if (observing) {
                    var inlet = tube.parent < 0 ? tube.pos.relative(tube.from) : tubes.get(tube.parent).pos;
                    edge(inlet, tube.pos, load[i]);
                    if (inspected) {
                        if (tube.lane == null) GlassPulse.face(level, tube.pos, tube.from, reverse, load[i], hot);
                        if (tube.parent >= 0 && tubes.get(tube.parent).lane == null)
                            GlassPulse.face(level, inlet, tube.from.getOpposite(), !reverse, load[i], hot);
                    }
                }
                if (!(tube.block instanceof SaddlePipeBlock)) DoseMeter.record(level, tube.pos, tube.id(), hot, load[i]);
                if (tube.lane != null) continue;
                GlassPulse.commit(level, tube.pos, tube.block, tube.from, exits[i], load[i], tube.depth, reverse, hot);
            }
        }
    }
}
