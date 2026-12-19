package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/// Shape lives in the placed blocks. Only face neighbours are members; an air
/// cell, even inside the bounding box, is never filled, counted or rendered.
/// Work uses a loaded map cached until real edits or a watched chunk transition.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class VoxelPlant {
    private static final Direction[] FACES = Direction.values();
    private static final String TEXT = "status.veilmatics.voxel_plant.";
    public static final int PART_LIMIT = 512;
    private static final int REBUILDS_PER_TICK = 16;

    private static final Map<ServerLevel, State> LEVELS = new WeakHashMap<>();

    private static final class State {
        final Map<BlockPos, Snapshot> known = new HashMap<>();
        final Map<BlockPos,Set<Snapshot>> clearance = new HashMap<>();
        final Map<ChunkPos, Set<Snapshot>> watching = new HashMap<>();
        final Set<BlockPos> pending = new LinkedHashSet<>();
        final Set<ChunkPos> pendingChunks = new LinkedHashSet<>();
    }

    public enum Phase { NO_CORE, CONFLICT, WRONG_PART, OFFLINE, TOO_LARGE, INCOMPLETE, FORMED }

    public record Bounds(BlockPos min, BlockPos max) {
        public int x() { return max.getX()-min.getX()+1; }
        public int y() { return max.getY()-min.getY()+1; }
        public int z() { return max.getZ()-min.getZ()+1; }
    }

    /// state retains material and facing properties; derived shell flags
    /// are deliberately stripped. Use exposed rather than reading those flags.
    public record Part(BlockPos pos, BlockState state, String role, int exposedMask) {
        public boolean exposed(Direction face) { return (exposedMask & (1 << face.get3DDataValue())) != 0; }
    }

    public record Snapshot(Phase phase, @Nullable BlockPos core, @Nullable String family, Map<BlockPos, Part> parts,
                           Bounds bounds, Set<ChunkPos> chunks, Set<BlockPos> clearanceCells, @Nullable Obstruction obstruction) {
        public Snapshot(Phase phase,@Nullable BlockPos core,@Nullable String family,Map<BlockPos,Part> parts,Bounds bounds,Set<ChunkPos> chunks) {
            this(phase,core,family,parts,bounds,chunks,Set.of(),null);
        }
        public boolean formed() { return phase == Phase.FORMED; }
        public int count(String role) {
            int count = 0;
            for (var part : parts.values()) if (part.role.equals(role)) count++;
            return count;
        }

        public Component message() {
            if (phase == Phase.TOO_LARGE) return Component.translatable(TEXT+"too_large",PART_LIMIT);
            if (obstruction!=null) return obstruction.message();
            if (!formed()) return Component.translatable(TEXT+phase.name().toLowerCase(java.util.Locale.ROOT));
            return Component.translatable(TEXT+"formed",parts.size(),bounds.x(),bounds.y(),bounds.z());
        }
    }

    public record Obstruction(BlockPos pos,Component message){
        public Obstruction{pos=pos.immutable();}
    }
    /// Coordinates and returned shapes are respectively world positions and unit-block local geometry.
    /// A missing chunk is not air. Neighbor-dependent collision shapes record their reads too.
    public interface Space {
        @Nullable BlockState state(BlockPos at);
        VoxelShape shape(BlockPos at);
    }
    private static final class ClearanceView implements Space,BlockGetter {
        final SurveyWorld survey;
        final @Nullable ServerLevel level;
        final Set<ChunkPos> chunks;
        final Map<BlockPos,Part> members;
        final Set<BlockPos> touched=new LinkedHashSet<>();
        ClearanceView(SurveyWorld survey,@Nullable ServerLevel level,Set<ChunkPos> chunks,Map<BlockPos,Part> members){
            this.survey=survey;this.level=level;this.chunks=chunks;this.members=members;
        }
        @Override public @Nullable BlockState state(BlockPos at){
            if(!members.containsKey(at)) touched.add(at.immutable());
            return survey.sample(at,chunks);
        }
        @Override public VoxelShape shape(BlockPos at){
            var block=state(at);
            return block==null?Shapes.block():block.getCollisionShape(this,at);
        }
        @Override public BlockState getBlockState(BlockPos at){
            var value=state(at);return value==null?Blocks.BARRIER.defaultBlockState():value;
        }
        @Override public FluidState getFluidState(BlockPos at){return getBlockState(at).getFluidState();}
        @Override public @Nullable BlockEntity getBlockEntity(BlockPos at){
            if(state(at)==null||level==null)return null;
            return TransportBlockEntity.present(level,at);
        }
        @Override public int getMinY(){return level==null?-2032:level.getMinY();}
        @Override public int getHeight(){return level==null?4064:level.getHeight();}
    }

    private VoxelPlant() {}

    private static State state(ServerLevel level) { return LEVELS.computeIfAbsent(level,l -> new State()); }

    /// An existing survey only. A status probe must not initiate a scan.
    static @Nullable Snapshot cached(ServerLevel level,BlockPos pos){
        var cache=LEVELS.get(level);
        return cache==null?null:cache.known.get(pos);
    }

    /// Exact, never forces loading. Adjacent incompatible branches fail visibly;
    /// they cannot silently share inventories or impose a fictitious boundary.
    public static Snapshot read(ServerLevel level, BlockPos pos) {
        var cache = state(level);
        var seen = cache.known.get(pos);
        if (seen != null) return seen;
        var result = inspect(pos,(at,chunks)->lookup(level,at,chunks),level);
        // Failed oversized structures aren't usable. Key their surveyed part
        // once; avoid applying a partial success or overwriting another scan.
        if (result.parts.isEmpty()) return result;
        for (var member : result.parts.keySet()) cache.known.putIfAbsent(member,result);
        for(var at:result.clearanceCells) cache.clearance.computeIfAbsent(at,k->Collections.newSetFromMap(new IdentityHashMap<>())).add(result);
        for (var chunk : result.chunks)
            cache.watching.computeIfAbsent(chunk,key -> Collections.newSetFromMap(new IdentityHashMap<>())).add(result);
        return result;
    }

    /// Original construction state as used by the paid drawing, not the
    /// current liquid, animation, or installed exterior.
    public static BlockState constructionPart(BlockState current) {
        return current.getBlock() instanceof VoxelPlantBlock part?part.planState(current):current;
    }

    @FunctionalInterface
    private interface SurveyWorld {
        @Nullable BlockState sample(BlockPos pos,Set<ChunkPos> checked);
    }

    /// Use the same snapshot and per-family formation rules for a read-only
    /// view of a proposed part. null tells the survey a neighbor is unloaded,
    /// not empty. The supplied world and every returned state remain untouched.
    public static Snapshot preview(BlockPos start,BlockState piece,
            java.util.function.Function<BlockPos,@Nullable BlockState> loaded){
        return preview(start,at->at.equals(start)?piece:loaded.apply(at));
    }

    /// Overlay any real planned slots in one bounded, read-only survey.
    public static Snapshot preview(BlockPos start,java.util.function.Function<BlockPos,@Nullable BlockState> loaded){
        return inspect(start,(at,chunks)->{
            chunks.add(ChunkPos.containing(at));
            return loaded.apply(at);
        },null);
    }

    /// Apply the same skin/mask as formation without mutating a block.
    public static BlockState projected(Snapshot shape,Part part,BlockState current){
        var block=(VoxelPlantBlock)current.getBlock();
        var skin=VoxelPlantBlock.shell(current,shape.formed(),~part.exposedMask());
        skin=MillGantryFrame.machineBed(MillGantryFrame.dressed(skin,shape.family()),part.pos(),shape);
        skin=block.formSurface(skin,part.pos(),p->{
            var mate=shape.parts().get(p);
            return mate==null?null:mate.state();
        });
        return block.projectAssembly(skin,shape,part.pos());
    }

    private static Snapshot inspect(BlockPos start, SurveyWorld world,@Nullable ServerLevel server) {
        var chunks = new LinkedHashSet<ChunkPos>();
        var parts = new LinkedHashMap<BlockPos, Part>();
        var state = world.sample(start,chunks);
        if (state == null || !(state.getBlock() instanceof VoxelPlantBlock))
            return new Snapshot(state == null ? Phase.OFFLINE : Phase.NO_CORE,null,null,
                    Map.of(),new Bounds(start.immutable(),start.immutable()),Set.copyOf(chunks));
        var queue = new ArrayDeque<BlockPos>();
        var found = new LinkedHashMap<BlockPos,BlockState>();
        queue.add(start.immutable());
        found.put(start.immutable(),state);
        BlockPos core = null;
        VoxelPlantBlock controller = null;
        boolean many = false, offline = false, tooLarge = false;
        int x0=start.getX(),y0=start.getY(),z0=start.getZ(),x1=x0,y1=y0,z1=z0;
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            var here = found.get(pos);
            var part = (VoxelPlantBlock) here.getBlock();
            if (part.isPlantCore()) {
                if (core == null) { core = pos; controller = part; }
                else many = true;
            }
            int exposed = 0;
            for (var face : FACES) {
                var next = pos.relative(face);
                if (!part.admitsJoint(here,face)) {
                    exposed |= 1 << face.get3DDataValue();
                    continue;
                }
                // Look up the edge even when a loop already reached the other tile.
                // N and S must agree about a seam regardless of which core was queried.
                var known = found.get(next);
                var other = known == null ? world.sample(next,chunks) : known;
                if (other == null) {
                    offline = true;
                    exposed |= 1 << face.get3DDataValue();
                } else if (VoxelPlantBlock.structuralJoint(here,face,other)) {
                    if (known != null) continue;
                    if (found.size() == PART_LIMIT) {
                        tooLarge = true;
                        continue;
                    }
                    found.put(next,other);
                    queue.addLast(next);
                } else exposed |= 1 << face.get3DDataValue();
            }
            parts.put(pos,new Part(pos,VoxelPlantBlock.shell(here,false,0),part.role(),exposed));
            x0=Math.min(x0,pos.getX()); y0=Math.min(y0,pos.getY()); z0=Math.min(z0,pos.getZ());
            x1=Math.max(x1,pos.getX()); y1=Math.max(y1,pos.getY()); z1=Math.max(z1,pos.getZ());
        }
        var bounds = new Bounds(new BlockPos(x0,y0,z0),new BlockPos(x1,y1,z1));
        var family = controller == null ? null : controller.family();
        Phase phase = tooLarge ? Phase.TOO_LARGE : offline ? Phase.OFFLINE : many ? Phase.CONFLICT
                : core == null ? Phase.NO_CORE : Phase.FORMED;
        if (phase == Phase.FORMED) {
            for (var part : parts.values()) {
                var actual = ((VoxelPlantBlock) part.state.getBlock()).family();
                if (actual != null && !actual.equals(family)) { phase = Phase.WRONG_PART; break; }
            }
        }
        var result = new Snapshot(phase,core,family,Collections.unmodifiableMap(parts),bounds,Set.copyOf(chunks));
        if (phase==Phase.FORMED && controller!=null) {
            var space=new ClearanceView(world,server,chunks,result.parts);
            var obstruction=controller.clearance(result,space);
            boolean accepted=obstruction==null && controller.accepts(result);
            if(!space.touched.isEmpty() || !accepted)
                return new Snapshot(!accepted?Phase.INCOMPLETE:phase,
                        core,family,result.parts,bounds,Set.copyOf(chunks),Set.copyOf(space.touched),obstruction);
        }
        return result;
    }

    private static @Nullable BlockState lookup(ServerLevel level, BlockPos pos, Set<ChunkPos> chunks) {
        if (level.isOutsideBuildHeight(pos)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        chunks.add(ChunkPos.containing(pos));
        return PowerCableBlock.loaded(level,pos);
    }

    /// Public for custom wrenches/menus changing a role or port orientation
    /// without removing the block. Old formed snapshots become unusable now.
    public static void changed(ServerLevel level, BlockPos pos) {
        var cache = state(level);
        dirty(cache,pos);
        for (var dir : FACES) dirty(cache,pos.relative(dir));
    }

    /// Dirty only the assemblies that surveyed this exact nonmember. Unwatched edits
    /// neither scan machines nor enqueue unrelated positions.
    public static void spaceChanged(ServerLevel level,BlockPos pos){
        IndexFrameWatch.sweptCellEdited(level,pos);
        var cache=LEVELS.get(level);
        if(cache==null||cache.clearance.isEmpty())return;
        var affected=cache.clearance.get(pos);
        if(affected!=null)for(var old:new ArrayList<>(affected))discard(cache,old);
    }

    private static void dirty(State cache, BlockPos pos) {
        var old = cache.known.get(pos);
        if (old != null) discard(cache,old);
        cache.pending.add(pos.immutable());
    }

    private static void discard(State cache, Snapshot old) {
        for(var at:old.clearanceCells){
            var heads=cache.clearance.get(at);
            if(heads!=null && heads.remove(old) && heads.isEmpty())cache.clearance.remove(at);
        }
        for (var chunk : old.chunks) {
            var set = cache.watching.get(chunk);
            if (set != null && set.remove(old) && set.isEmpty()) cache.watching.remove(chunk);
        }
        if (old.core != null) cache.pending.add(old.core);
        // Breaking one stem can detach several branches. Revisit each real
        // fragment, not just the piece that still has the controller.
        for (var member : old.parts.keySet()) {
            cache.known.remove(member,old);
            cache.pending.add(member);
        }
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var cache = state(level);
            cache.pendingChunks.add(event.getChunk().getPos());
            collect(event.getChunk(),cache.pending);
        }
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var cache = LEVELS.get(level);
            if (cache == null) return;
            invalidate(cache,event.getChunk().getPos());
            cache.pendingChunks.add(event.getChunk().getPos());
        }
    }

    private static void invalidate(State cache, ChunkPos chunk) {
        var known = cache.watching.get(chunk);
        if (known == null) return;
        for (var snapshot : new ArrayList<>(known)) discard(cache,snapshot);
    }

    private static void collect(ChunkAccess chunk, Set<BlockPos> pending) {
        int x0 = chunk.getPos().x()*16;
        int z0 = chunk.getPos().z()*16;
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            var section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof VoxelPlantBlock)) continue;
            int y0 = chunk.getMinY()+16*i;
            for (int x=0;x<16;x++) for (int y=0;y<16;y++) for (int z=0;z<16;z++)
                if (section.getBlockState(x,y,z).getBlock() instanceof VoxelPlantBlock)
                    pending.add(new BlockPos(x0+x,y0+y,z0+z));
        }
    }

    @SubscribeEvent public static void refresh(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var cache = LEVELS.get(level);
        if (cache == null) return;
        for (var chunk : cache.pendingChunks) invalidate(cache,chunk);
        cache.pendingChunks.clear();
        for (int count=0;count<REBUILDS_PER_TICK && !cache.pending.isEmpty();) {
            var it = cache.pending.iterator();
            var pos = it.next();
            it.remove();
            var state = PowerCableBlock.loaded(level,pos);
            if (state == null || !(state.getBlock() instanceof VoxelPlantBlock)) continue;
            refresh(level,pos);
            count++;
        }
    }

    /// Apply the same surveyed snapshot that controllers use. Call after a
    /// committed multi-placement when the caller needs it visible immediately.
    public static Snapshot refresh(ServerLevel level, BlockPos pos) {
        var snapshot = read(level,pos);
        var cache = state(level);
        for (var part : snapshot.parts.values()) {
            cache.pending.remove(part.pos);
            var now = PowerCableBlock.loaded(level,part.pos);
            if (now == null || now.getBlock() != part.state.getBlock()) continue;
            var formed = projected(snapshot,part,now);
            if (formed != now) {
                level.setBlock(part.pos,formed,Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                ((VoxelPlantBlock)formed.getBlock()).shellChanged(level,part.pos,formed);
            }
        }
        for (var part : snapshot.parts.values()) {
            if (!(part.state.getBlock() instanceof VoxelPlantBlock plate) || !plate.observesPlant()) continue;
            var live = PowerCableBlock.loaded(level,part.pos);
            if (live != null && live.is(plate)) plate.plantChanged(level,part.pos,snapshot);
        }
        return snapshot;
    }
}
