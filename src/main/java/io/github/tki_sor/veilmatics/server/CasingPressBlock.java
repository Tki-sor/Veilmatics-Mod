package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A change of shell, not another manufacturing recipe. The belt still owns
/// the piece: switching the tool never removes goods, duplicates the held
/// example, or charges a second time if the exit is full.
public final class CasingPressBlock extends Block implements EnergyBuffer.Host, PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final String KEY = "status.veilmatics.casing_press.";
    private static final VoxelShape NS = Block.box(0, 0, 2, 16, 13, 14);
    private static final VoxelShape EW = Block.box(2, 0, 0, 14, 13, 16);

    public CasingPressBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public CasingDie newBlockEntity(BlockPos pos, BlockState state) {
        return new CasingDie(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    static boolean fits(BlockState head, @Nullable BlockState bed) {
        return BeltCrown.goodBed(bed) && head.getValue(FACING) == TransportBlock.output(bed);
    }

    public static @Nullable BlockState align(Level level, BlockPos pos, BlockState state) {
        var bed = PowerCableBlock.loaded(level, pos.below());
        return !BeltCrown.goodBed(bed) || BeltLayout.inHoistWay(level, pos)
                ? null : state.setValue(FACING, TransportBlock.output(bed));
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return fits(state, level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        return BeltCrown.goodBed(neighbor)
                ? state.setValue(FACING, TransportBlock.output(neighbor)) : Blocks.AIR.defaultBlockState();
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction != null;
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face != Direction.DOWN;
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        if (type != CasingDie.STROKE) return super.triggerEvent(state, level, pos, type, data);
        if (level.isClientSide() && level.getBlockEntity(pos) instanceof CasingDie die)
            die.stroke(level.getGameTime(), data);
        return true;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()
                && (player.isSecondaryUseActive() || PowerProbeItem.alternateCasing(stack) == null))
            return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof CasingDie die) || die.isRemoved()
                    || die.getBlockState() != state || !fits(state, PowerCableBlock.loaded(server, pos.below()))
                    || !ItemStack.matches(stack, player.getMainHandItem())) return InteractionResult.FAIL;
            var sample = player.isSecondaryUseActive() ? Items.AIR : stack.isEmpty() ? die.result() : stack.getItem();
            var target = PowerProbeItem.alternateCasing(sample.getDefaultInstance());
            var tech = target == null ? null : Manufacturing.missing(server, target);
            if (tech != null) {
                player.sendOverlayMessage(Manufacturing.requires(tech));
                return InteractionResult.FAIL;
            }
            if (die.source() != sample) {
                die.select(sample);
                die.publish(server);
                server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .34F, stack.isEmpty() ? .79F : 1.14F);
            }
            player.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof CasingDie die) || die.source() == Items.AIR)
            return Component.translatable(KEY + "idle");
        var pair = Component.translatable(KEY + "pair", die.source().getDefaultInstance().getHoverName(),
                die.result().getDefaultInstance().getHoverName());
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (!fits(state, bed)) return Component.translatable(KEY + "bed", pair);
        var missing = Manufacturing.missing(level, die.result());
        if (missing != null) return Manufacturing.requires(missing);
        String action = level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos) ? "brake"
                : die.held(level.getGameTime()) ? "held" : "work";
        return Component.translatable(KEY + action, pair, EngineeringUnits.energy(Math.clamp(die.joules(), 0, RollPass.WORK_J)),
                EngineeringUnits.energy(RollPass.WORK_J), EngineeringUnits.power(RollPass.meanW(bed.getValue(TransportBlock.UPGRADED))));
    }
}
