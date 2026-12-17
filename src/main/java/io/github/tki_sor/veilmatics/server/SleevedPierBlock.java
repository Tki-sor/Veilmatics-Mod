package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Only piers carrying a service have an entity. The flanges are cross-shaped:
/// four unobstructed corner chases and a horizontal pass at waist height.
/// The space for a future crane bracket is reserved even on a bare stack.
public final class SleevedPierBlock extends PierColumnBlock implements EntityBlock {
    private static final VoxelShape[] BODIES = frames();

    public SleevedPierBlock(Properties settings) { super(settings); }

    static BlockState convert(BlockState old, boolean wired) {
        var type = wired ? ContentRegistry.SLEEVED_PIER.get() : ContentRegistry.PIER_COLUMN.get();
        return type.withPropertiesOf(old);
    }

    static boolean clear(LoomGeometry.Form fitting) {
        for (var b : fitting.boxes()) {
            boolean x = b.maxX > 5.5 && b.minX < 10.5;
            boolean z = b.maxZ > 5.5 && b.minZ < 10.5;
            if (x && z || (x || z) && (b.minY < 2.5 || b.maxY > 10.5)) return false;
        }
        return true;
    }

    private static VoxelShape[] frames() {
        var frame = new VoxelShape[64];
        var shaft = box(5.5,0,5.5,10.5,16,10.5);
        var foot = Shapes.or(box(1,0,5.5,15,2.5,10.5),box(5.5,0,1,10.5,2.5,15));
        var crown = Shapes.or(box(2,14,5.5,14,16,10.5),box(5.5,14,2,10.5,16,14));
        var arms = Shapes.rotateHorizontal(box(5.5,10.5,0,10.5,15,5.5));
        for (int m=0; m<frame.length; ++m) {
            var shape = shaft;
            if ((m & 16) != 0) shape = Shapes.or(shape,foot);
            if ((m & 32) != 0) shape = Shapes.or(shape,crown);
            for (var d : Direction.Plane.HORIZONTAL)
                if ((m & 1 << d.get2DDataValue()) != 0) shape = Shapes.or(shape,arms.get(d));
            frame[m] = shape;
        }
        return frame;
    }

    @Override public ConduitEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new ConduitEntity(pos,state);
    }
    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        return level.getBlockEntity(pos) instanceof ConduitEntity host && host.triggerEvent(type,data);
    }
    @Override protected void neighborChanged(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.level.block.Block block,
            net.minecraft.world.level.redstone.Orientation orientation, boolean moved) {
        SignalLanes.wake(level,pos);
        super.neighborChanged(state,level,pos,block,orientation,moved);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        var frame = BODIES[mask(state)];
        return world.getBlockEntity(pos) instanceof ConduitEntity e ? e.around(frame) : frame;
    }

    @Override public boolean canPlaceLiquid(@Nullable LivingEntity who, BlockGetter world, BlockPos pos,
                                             BlockState state, FluidState liquid) { return false; }
    @Override public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState liquid) {
        return false;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        return ContentRegistry.CONDUIT.get().useItemOn(stack,state,level,pos,player,hand,hit);
    }

    private static int pick(Level level, BlockPos pos, BlockState state, Player player) {
        var from = player.getEyePosition();
        var to = from.add(player.getViewVector(1).scale(player.blockInteractionRange()+1));
        int id = Conduits.select(level,pos,from,to,0);
        var pipe = Conduits.find(level,pos,id);
        if (pipe == null) return 0;
        var body = BODIES[mask(state)].clip(from,to,pos);
        if (body == null) return id;
        var hit = Conduits.shape(level,pos,pipe).clip(from,to,pos);
        return hit != null && from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(body.getLocation()) ? id : 0;
    }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state,
                                                 boolean data, Player player) {
        if (level instanceof Level world) {
            var pipe = Conduits.find(world,pos,pick(world,pos,state,player));
            if (pipe != null) return pipe.kind().item().getDefaultInstance();
        }
        return ContentRegistry.PIER_COLUMN_ITEM.get().getDefaultInstance();
    }

    /// The host has no loot of its own. Taking the steel post leaves a bare
    /// run; taking the last pipe leaves a plain post with its bearings intact.
    @Override public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player actor,
                                                 ItemStack tool, boolean harvest, FluidState fluid) {
        if (!(level instanceof ServerLevel server) || !(actor instanceof ServerPlayer player)) return false;
        int id = pick(server,pos,state,player);
        if (id > 0 && Conduits.mine(player,pos,id)) return true;
        if (id == 0 && MachinePorts.permitted(player,server,pos) && expose(server,pos,state)) {
            if (harvest && !player.hasInfiniteMaterials())
                Block.popResource(server,pos,ContentRegistry.PIER_COLUMN_ITEM.get().getDefaultInstance());
            return true;
        }
        server.sendBlockUpdated(pos,state,state,Block.UPDATE_ALL_IMMEDIATE);
        return false;
    }

    static boolean expose(ServerLevel level,BlockPos pos,BlockState state) {
        if (level.getBlockState(pos) != state || !(level.getBlockEntity(pos) instanceof ConduitEntity frame))
            return false;
        List<LoomPart> parts = frame.conduits().parts();
        if (parts.isEmpty() || !level.setBlock(pos,ContentRegistry.CONDUIT.get().defaultBlockState(),
                Block.UPDATE_ALL_IMMEDIATE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS)) return false;
        if (level.getBlockEntity(pos) instanceof ConduitEntity cell) cell.conduits().replace(parts);
        else for (var part : parts) Block.popResource(level,pos,part.kind().item().getDefaultInstance());
        return true;
    }
}
