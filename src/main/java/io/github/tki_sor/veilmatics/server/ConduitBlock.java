package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A paid-for assembly has no generic item form. Picking and mining both
/// target the actual ray intersection instead of the invisible carrier.
public final class ConduitBlock extends BaseEntityBlock {
    public static final BooleanProperty DECK = BooleanProperty.create("deck");
    public static final IntegerProperty TREAD = IntegerProperty.create("tread", 0, 2);

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction pin) {
        return SignalLanes.toRepeater(level, pos, pin);
    }

    public static int tread(BlockState state) {
        if (state.getBlock() instanceof ServiceDeckBlock)
            return state.getValue(ServiceDeckBlock.AXIS) == Direction.Axis.X ? 1 : 2;
        return state.getValueOrElse(TREAD, 0);
    }

    public static BlockState standalone(BlockState state) {
        return covering(tread(state));
    }

    static BlockState covering(int tread) {
        return tread == 0 ? ContentRegistry.MILL_FLOOR.get().defaultBlockState()
                : ContentRegistry.SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS,
                        tread == 1 ? Direction.Axis.X : Direction.Axis.Z);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        int tread = state.getValue(TREAD);
        return tread == 0 || rotation == Rotation.NONE || rotation == Rotation.CLOCKWISE_180
                ? state : state.setValue(TREAD, 3 - tread);
    }
    static final VoxelShape COVER = box(0,13,0,16,16,16);

    public ConduitBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(DECK, false).setValue(TREAD, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DECK, TREAD);
    }
    @Override public ConduitEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ConduitEntity(pos, state);
    }
    @Override protected void neighborChanged(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.level.block.Block block,
            net.minecraft.world.level.redstone.Orientation orientation, boolean moved) {
        SignalLanes.wake(level,pos);
        super.neighborChanged(state,level,pos,block,orientation,moved);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var shape = level.getBlockEntity(pos) instanceof ConduitEntity frame
                ? frame.conduits().shape() : Shapes.empty();
        return state.getValue(DECK) ? Shapes.or(COVER, shape) : shape;
    }
    @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext use) {
        return use.getItemInHand().is(ContentRegistry.BELT_ITEM.get())
                && BeltLoom.canCover(use.getLevel(),use.getClickedPos());
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ProcessBuffer.bucket(stack) && !stack.is(Items.LAVA_BUCKET)) return InteractionResult.PASS;
        // The interaction may have come from the planning camera rather than
        // the player's eyes. Re-intersect just the named surface at the hit.
        var point = hit.getLocation();
        var normal = hit.getDirection().getUnitVec3().scale(1 / 256d);
        int id = Conduits.select(level, pos, point.add(normal), point.subtract(normal), 0);
        var part = Conduits.find(level, pos, id);
        if (part == null || part.kind() != LoomPart.Kind.WATER) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!ItemStack.matches(stack, player.getItemInHand(hand)) || level.getBlockState(pos) != state)
            return InteractionResult.FAIL;
        return PipeTap.use(server, pos, id, player, hand);
    }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state,
                                                  boolean data, Player actor) {
        if (level instanceof Level world) {
            int key = Conduits.pick(world, pos, actor);
            if (key == 0 && state.getValue(DECK)) return standalone(state).getBlock().asItem().getDefaultInstance();
            var part = Conduits.find(world, pos, key);
            if (part != null) return part.kind().item().getDefaultInstance();
        }
        return ItemStack.EMPTY;
    }
    @Override public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player actor,
                                                  ItemStack tool, boolean harvest, FluidState fluid) {
        if (actor instanceof ServerPlayer player && level instanceof ServerLevel server) {
            if (Conduits.mine(player, pos, Conduits.pick(server, pos, actor))) return true;
            server.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL_IMMEDIATE);
        }
        // Do not predict removing all the other lanes on the local client.
        return false;
    }
}
