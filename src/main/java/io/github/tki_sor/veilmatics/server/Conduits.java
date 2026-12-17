package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Prediction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Authoritative shared-cell access. The carrier is never itself a network:
/// a node is always (dimension, block, immutable local part id).
public final class Conduits {
    private Conduits() {}
    static final Direction[] FACES = Direction.values();

    public static boolean is(BlockState state) {
        return state.getBlock() instanceof ConduitBlock || state.getBlock() instanceof SleevedPierBlock || state.getBlock() instanceof PlantServiceFrame
                || state.getValueOrElse(TransportBlock.UNDER, false);
    }
    public static boolean canHost(BlockState state) {
        return state.getBlock() instanceof PlantServiceFrame || BeltLoom.supports(state) || state.getBlock() instanceof PierColumnBlock && state.getFluidState().isEmpty();
    }
    static @Nullable LoomContents get(Level level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        return state != null && (is(state) || BeltLoom.supports(state))
                && level.getBlockEntity(pos) instanceof ConduitHost host ? host.conduits() : null;
    }
    public static List<LoomPart> at(Level level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level,pos);
        return state == null ? List.of() : atLoaded(level, pos, state);
    }
    /// Only after a successful loaded-chunk read on this thread. Reuse the
    /// state a network traversal already fetched instead of probing it twice.
    static List<LoomPart> atLoaded(Level level, BlockPos pos, BlockState state) {
        return is(state) && level.getBlockEntity(pos) instanceof ConduitHost host
                ? host.conduits().parts() : List.of();
    }
    public static @Nullable LoomPart find(Level level, BlockPos pos, int id) {
        return find(at(level, pos), id);
    }
    static @Nullable LoomPart find(List<LoomPart> parts, int id) {
        for (var p : parts) if (p.id() == id) return p;
        return null;
    }
    public static void flow(ServerLevel level, BlockPos pos, int id, int value,
                            @Nullable Direction from, @Nullable Direction to) {
        var storage = get(level, pos);
        if (storage != null) storage.flow(level, id, value, from, to);
    }
    static boolean deck(BlockState state) {
        return state.getValueOrElse(ConduitBlock.DECK,false) || state.getValueOrElse(RailSleeper.PLATED,false)
                || state.is(ContentRegistry.MILL_FLOOR.get()) || state.getBlock() instanceof ServiceDeckBlock;
    }
    static @Nullable Kind raw(BlockState state) {
        return state.is(ContentRegistry.POWER_CABLE.get()) ? Kind.CABLE :
                state.is(ContentRegistry.FLUID_PIPE.get()) ? Kind.WATER :
                state.is(ContentRegistry.STEAM_DUCT.get()) ? Kind.STEAM : null;
    }
    static boolean site(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ConduitBlock || state.getBlock() instanceof SleevedPierBlock || state.getBlock() instanceof PlantServiceFrame)
            return get(level,pos) != null;
        if (state.getBlock() instanceof PierColumnBlock) return state.getFluidState().isEmpty();
        if (BeltLoom.supports(state)) return BeltLoom.clearBelow(level,pos) && get(level,pos) != null;
        return state.isAir() || state.is(ContentRegistry.MILL_FLOOR.get()) || raw(state) != null
                || state.getBlock() instanceof ServiceDeckBlock && state.getFluidState().isEmpty();
    }

    /// A conventional pipe has a moulded centre socket. It may extend its
    /// arm when the new frame arrives but cannot host an off-centre bend.
    static final class Legacy extends java.util.AbstractList<LoomPart> implements java.util.RandomAccess {
        private final LoomPart part;
        Legacy(LoomPart part) { this.part = part; }
        @Override public int size() { return 1; }
        @Override public LoomPart get(int index) {
            java.util.Objects.checkIndex(index,1);
            return part;
        }
    }

    /// Existing single pipes need not be rewritten just for a survey.
    public static List<LoomPart> preview(Level level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null) return List.of();
        if (is(state)) return at(level,pos);
        var kind = raw(state);
        if (kind == null) return List.of();
        int arms = 0, blocked = 0;
        for (var face : FACES) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face))) arms |= LoomPart.bit(face);
        if (kind == Kind.WATER) blocked = LoomPart.ALL ^ state.getValue(FluidPipeBlock.JOINT).mask();
        if (kind == Kind.STEAM && state.getValue(SteamDuctBlock.CLOSED)) blocked = LoomPart.ALL;
        if (arms == 0) arms = LoomPart.bit(Direction.WEST) | LoomPart.bit(Direction.EAST);
        return new Legacy(new LoomPart(1,kind,8,8,8,arms,blocked,63,63,blocked != 0));
    }

    public static VoxelShape shape(LoomPart part) { return LoomGeometry.form(part).outline(); }

    /// Exact pick geometry, including the transition to an ordinary conduit
    /// outside the shared cell. Never use a nominal straight for a real elbow.
    public static VoxelShape shape(Level level, BlockPos pos, LoomPart part) {
        var record = get(level,pos);
        if (record != null) {
            int i = record.parts().indexOf(part);
            if (i >= 0) return record.geometry().forms().get(i).outline();
        }
        var local = preview(level,pos);
        if (part.id() > 0) local = substitute(local,part.id(),part);
        return form(local,part,side -> preview(level,pos.relative(side))).outline();
    }

    /// Build just the preview members, using the same virtual neighbourhood as
    /// a paid run. A fresh member must get its future identity before pairing.
    public static List<LoomGeometry.Form> forms(Level level, List<BlockPos> path, List<LoomPart> run) {
        var future = new java.util.HashMap<BlockPos,List<LoomPart>>(path.size());
        for (int i=0; i<path.size(); ++i) {
            var pos = path.get(i);
            var part = run.get(i);
            future.put(pos,keyed(substitute(preview(level,pos),part.id(),part)));
        }
        var result = new ArrayList<LoomGeometry.Form>(path.size());
        for (int i=0; i<path.size(); ++i) {
            var pos = path.get(i);
            var part = run.get(i);
            var local = future.get(pos);
            var selected = part.id()==0 ? local.getLast() : part;
            result.add(form(local,selected,side -> {
                var neighbor = pos.relative(side);
                var planned = future.get(neighbor);
                return planned == null ? preview(level,neighbor) : planned;
            }));
        }
        return result;
    }

    /// Pick the side with more room for an offset fitting. Both neighbours
    /// make the same decision; positive owns an exact tie. No joint exists
    /// between pipes simply passing each other inside this cell.
    public static LoomGeometry.Form form(List<LoomPart> parts, LoomPart part,
                                  Function<Direction,List<LoomPart>> neighbor) {
        if (parts instanceof Legacy) return LoomGeometry.form(part);
        Vec3[] bends = null;
        for (var face : FACES) {
            if (!part.open(face)) continue;
            var others = neighbor.apply(face);
            if (others == null || others.isEmpty()) continue;
            var peer = find(others,LoomLinks.mate(parts,others,part,face));
            if (peer == null) continue;
            var axis = face.getAxis();
            var local = LoomGeometry.centre(part);
            var remote = LoomGeometry.centre(peer);
            if (LoomGeometry.on(remote,axis,local.get(axis)).equals(local)) continue;
            boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            double here = positive ? 16-local.get(axis) : local.get(axis);
            double there = positive ? remote.get(axis) : 16-remote.get(axis);
            if (!(others instanceof Legacy) && (here < there || here == there && !positive)) continue;
            if (bends == null) bends = new Vec3[6];
            bends[face.ordinal()] = remote;
        }
        return bends == null ? LoomGeometry.form(part) : LoomGeometry.build(part,bends);
    }

    static List<LoomPart> keyed(List<LoomPart> parts) {
        int high = 0;
        boolean assign = false;
        for (var p : parts) {
            high = Math.max(high,p.id());
            assign |= p.id() == 0;
        }
        if (!assign) return parts;
        var result = new ArrayList<LoomPart>(parts.size());
        for (var p : parts) result.add(p.id() == 0 ? p.withId(++high) : p);
        return result;
    }

    public static boolean fits(List<LoomPart> parts, boolean deck, boolean belt) {
        return fits(parts,deck,belt,null);
    }
    public static boolean fits(List<LoomPart> parts, boolean deck, boolean belt,
                               @Nullable Function<Direction,List<LoomPart>> neighbor) {
        return fits(parts,deck,belt,false,neighbor);
    }

    static boolean fits(List<LoomPart> parts, BlockState state,
                        @Nullable Function<Direction,List<LoomPart>> neighbor) {
        if(!fits(parts,deck(state),BeltLoom.supports(state),state.getBlock() instanceof PierColumnBlock,neighbor))return false;
        if(state.getBlock() instanceof PlantServiceFrame){
            var paid=keyed(parts);
            for(var part:paid){
                var form=neighbor==null?LoomGeometry.form(part):form(paid,part,neighbor);
                if(!PlantServiceFrame.clear(form))return false;
            }
        }
        return true;
    }
    private static boolean fits(List<LoomPart> parts, boolean deck, boolean belt, boolean post,
                                @Nullable Function<Direction,List<LoomPart>> neighbor) {
        if (parts.size() > LoomContents.LIMIT || deck && (belt || post)) return false;
        var forms = new ArrayList<LoomGeometry.Form>(parts.size());
        double height = belt ? 5 : deck ? 13 : 16;
        var keyed = keyed(parts);
        for (int i = 0; i < keyed.size(); i++) {
            var p = keyed.get(i);
            if (!p.valid() || p.id() < 1 || p.id() >= Integer.MAX_VALUE - LoomContents.LIMIT) return false;
            for (int j = 0; j < i; j++) if (keyed.get(j).id() == p.id()) return false;
            var form = neighbor == null ? LoomGeometry.form(p) : form(keyed,p,neighbor);
            if (post && !SleevedPierBlock.clear(form)) return false;
            if (height < 16) for (var box : form.boxes()) if (box.maxY > height) return false;
            for (var prior : forms) if (prior.meets(form)) return false;
            forms.add(form);
        }
        return true;
    }

    static List<LoomPart> substitute(List<LoomPart> parts, int id, @Nullable LoomPart candidate) {
        var result = new ArrayList<LoomPart>(parts.size()+1);
        for (var p : parts) {
            if (p.id() != id) result.add(p);
            else if (candidate != null) result.add(candidate);
        }
        if (id == 0 && candidate != null) result.add(candidate);
        return result;
    }
    public static boolean fits(Level level, BlockPos pos, LoomPart candidate) {
        if (candidate == null || !candidate.valid()) return false;
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null || !site(level,pos,state)) return false;
        var parts = preview(level,pos);
        int id = find(parts,candidate.id()) == null ? 0 : candidate.id();
        return fits(substitute(parts,id,candidate),state,
                face -> preview(level,pos.relative(face)));
    }

    static BlockState shell(BlockState state, boolean empty, boolean deck, int tread) {
        if (state.getBlock() instanceof PierColumnBlock) return SleevedPierBlock.convert(state,!empty);
        if (BeltLoom.supports(state)) return state.setValue(TransportBlock.UNDER,!empty);
        if (state.getBlock() instanceof PlantServiceFrame) return state;
        return empty
                ? (deck ? ConduitBlock.covering(tread) : Blocks.AIR.defaultBlockState())
                : ContentRegistry.CONDUIT.get().defaultBlockState().setValue(ConduitBlock.DECK,deck)
                        .setValue(ConduitBlock.TREAD, tread);
    }

    /// Apply a paid layout. Never load a chunk, displace a non-host or
    /// create a blank frame. A bare grate and a live belt stay in place.
    public static boolean set(ServerLevel level, BlockPos pos, List<LoomPart> parts, boolean deck) {
        var state = PowerCableBlock.loaded(level,pos);
        return state != null && set(level, pos, parts, deck, deck ? ConduitBlock.tread(state) : 0);
    }

    static boolean set(ServerLevel level, BlockPos pos, List<LoomPart> parts, boolean deck, int tread) {
        var state = PowerCableBlock.loaded(level, pos);
        if (tread < 0 || tread > 2 || !deck && tread != 0 || state == null || !site(level,pos,state)
                || !fits(parts,deck,BeltLoom.supports(state),state.getBlock() instanceof PierColumnBlock,null)) return false;
        if(state.getBlock() instanceof PlantServiceFrame && (deck || !fits(parts,state,null)))return false;
        var storage = get(level,pos);
        if (storage != null) {
            parts = LoomLinks.retain(level,pos,storage.parts(),parts);
            parts = LoomHydraulics.keepReturn(level,pos,storage.parts(),parts);
        }
        if (state.getBlock() instanceof PlantServiceFrame || BeltLoom.supports(state)) {
            if (storage == null) return false;
            storage.replace(parts);
            return true;
        }
        var next = shell(state,parts.isEmpty(),deck,tread);
        if (next != state && !level.setBlock(pos,next,Block.UPDATE_ALL_IMMEDIATE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS))
            return false;
        if (parts.isEmpty()) return true;
        storage = get(level,pos);
        if (storage == null) return false;
        storage.replace(parts);
        return true;
    }

    private record Hit(int id, double distance) {}
    public static int select(Level level, BlockPos pos, Vec3 from, Vec3 end, int cycle) {
        var hits = new ArrayList<Hit>();
        var parts = preview(level,pos);
        var live = get(level,pos);
        var forms = live == null ? null : live.geometry().forms();
        for (int i=0; i<parts.size(); i++) {
            var p = parts.get(i);
            var outline = forms == null ? shape(level,pos,p) : forms.get(i).outline();
            var ray = outline.clip(from,end,pos);
            if (ray != null) hits.add(new Hit(p.id(),from.distanceToSqr(ray.getLocation())));
        }
        if (hits.isEmpty()) return -1;
        hits.sort(Comparator.comparingDouble(Hit::distance).thenComparingInt(Hit::id));
        if (cycle != 0) {
            for (var p : parts) if (hits.stream().noneMatch(h -> h.id == p.id()))
                hits.add(new Hit(p.id(),Double.MAX_VALUE));
        }
        return hits.get(Math.floorMod(cycle,hits.size())).id();
    }

    /// Hands can reach a second pipe along the same sightline, but not through the
    /// tread or a support post. A probe can deliberately inspect the entire rack.
    public static boolean exposedToRay(Level level, BlockPos pos, LoomPart part, Vec3 start, Vec3 end) {
        var pipe = shape(level, pos, part).clip(start, end, pos);
        if (pipe == null) return false;
        var surface = obstruction(level, pos, start, end);
        return start.distanceToSqr(pipe.getLocation()) < surface;
    }

    private static double obstruction(Level level, BlockPos pos, Vec3 start, Vec3 end) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return 0;
        VoxelShape shell = state.getBlock() instanceof PlantServiceFrame ? PlantServiceFrame.FRAME
                : state.getBlock() instanceof SleevedPierBlock ? SleevedPierBlock.frame(state)
                : state.getValueOrElse(TransportBlock.UNDER, false) ? BeltLoom.BRIDGE
                : deck(state) ? ConduitBlock.COVER : null;
        var shellHit = shell == null ? null : shell.clip(start, end, pos);
        return shellHit == null ? Double.POSITIVE_INFINITY : start.distanceToSqr(shellHit.getLocation());
    }

    static int pick(Level level, BlockPos pos, Player player) {
        var start = player.getEyePosition();
        var end = start.add(player.getViewVector(1).scale(player.blockInteractionRange()+1));
        int id = select(level, pos, start, end, 0);
        var part = find(level, pos, id);
        if (part == null) return Double.isFinite(obstruction(level, pos, start, end)) ? 0 : -1;
        return exposedToRay(level, pos, part, start, end) ? id : 0;
    }

    public static boolean valid(Level level, BlockPos pos, int id, @Nullable LoomPart replacement) {
        return LoomRoute.valid(level,pos,id,replacement);
    }
    public static List<LoomPart> route(Level level, List<BlockPos> path, Kind kind, Direction along, int snap) {
        return LoomRoute.plot(level,path,kind,along,snap);
    }
    public static boolean lay(ServerPlayer actor,List<BlockPos> path,Kind kind,Direction along,int snap) {
        return LoomRoute.lay(actor,path,kind,along,snap);
    }
    public static boolean edit(ServerPlayer player,BlockPos pos,int id,@Nullable LoomPart replacement) {
        boolean probe = player.isHolding(ContentRegistry.POWER_PROBE.get());
        if (!probe && (id == -1 || replacement != null || !player.getMainHandItem().isEmpty())) return false;
        return change(player,pos,id,replacement);
    }
    static boolean mine(ServerPlayer player,BlockPos pos,int id) {
        return id >= 0 && change(player,pos,id,null);
    }
    private static boolean change(ServerPlayer player,BlockPos pos,int id,@Nullable LoomPart replacement) {
        ServerLevel level = player.level();
        if (!MachinePorts.permitted(player,level,pos)) return false;
        var state = level.getBlockState(pos);
        var parts = preview(level,pos);
        if (parts.isEmpty()) return false;
        boolean deck = deck(state);
        if (id == 0) {
            if (!deck || replacement != null || !level.isEmptyBlock(pos.above())) return false;
        } else if (id == -1) {
            if (replacement != null) return false;
        } else if (!valid(level,pos,id,replacement)) return false;
        var next = id == -1 ? List.<LoomPart>of() : substitute(parts,id,replacement);
        if (!set(level,pos,next,deck && id != 0)) return false;
        if (replacement == null && !player.hasInfiniteMaterials()) {
            if (id == 0) player.getInventory().placeItemBackInInventory(ConduitBlock.standalone(state).getBlock().asItem().getDefaultInstance(),Prediction.SERVER_ONLY);
            for (var p : parts) if (id == -1 || p.id() == id)
                player.getInventory().placeItemBackInInventory(p.kind().item().getDefaultInstance(),Prediction.SERVER_ONLY);
        }
        level.gameEvent(player,GameEvent.BLOCK_CHANGE,pos);
        return true;
    }
}
