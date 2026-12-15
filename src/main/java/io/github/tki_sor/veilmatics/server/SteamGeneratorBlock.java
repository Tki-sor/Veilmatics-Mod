package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// 按需点火。顶箱放晶片可用机底的水冷凝回流，后箱水桶留在原槽。
public final class SteamGeneratorBlock extends Block {
    public static final int PULSES_PER_BATCH = 8;
    public static final int INTERVAL = 10;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, PULSES_PER_BATCH - 1);
    private static final String STATUS = "status.veilmatics.steam_generator.";

    public SteamGeneratorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(CHARGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(CHARGE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(CHARGE) != 0) level.updateNeighbourForOutputSignal(pos, this);
    }

    /// 只查看，不锁定余电或输入。方向从发电机指向负载。
    public static boolean canDraw(ServerLevel level, BlockPos generator, Direction output) {
        return supply(level, generator, output, false);
    }

    /// 负载就绪后调用。只有返回 true 才交付一份电。
    public static boolean draw(ServerLevel level, BlockPos generator, Direction output) {
        return supply(level, generator, output, true);
    }

    private static boolean supply(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        if (!MechanicalPressBlock.active(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SteamGeneratorBlock source) || state.getValue(FACING) != output) return false;
        Pulse pulse = preview(level, pos, state);
        if (pulse.next == null) return false;
        if (!commit) return true;

        if (!level.setBlock(pos, pulse.next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return false;
        level.scheduleTick(pos, source, INTERVAL);
        if (pulse.water != null) pulse.water.apply();
        if (pulse.fuel != null) pulse.fuel.apply();
        level.updateNeighbourForOutputSignal(pos, source);
        return true;
    }

    private record Pulse(String phase, @Nullable BlockState next, @Nullable SlotChange water, @Nullable SlotChange fuel) {
        static Pulse blocked(String phase) {
            return new Pulse(phase, null, null, null);
        }
    }

    /// 取电和查看状态共用同一份判断。晶片在位时，缺水只暂停，不改烧后箱的水。
    private static Pulse preview(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isAreaLoaded(pos, 2)) return Pulse.blocked("unloaded");
        if (level.hasNeighborSignal(pos)) return Pulse.blocked("paused");
        BlockPos top = pos.above();
        boolean recycle = MechanicalPressBlock.findInput(level, top,
                ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance()) != null;
        if (recycle && !level.getBlockState(pos.below()).is(Blocks.WATER)) return Pulse.blocked("no_cooling");

        int charge = state.getValue(CHARGE);
        SlotChange water = recycle || charge == 0
                ? water(level, pos.relative(state.getValue(FACING).getOpposite())) : null;
        if (recycle && water == null) return Pulse.blocked("no_water");
        if (level.getBlockTicks().hasScheduledTick(pos, state.getBlock())) return Pulse.blocked("cooling");
        if (charge > 0) {
            return new Pulse(recycle ? "recycling" : "stored", state.setValue(CHARGE, charge - 1), null, null);
        }
        if (water == null) return Pulse.blocked("no_water");
        SlotChange fuel = fuel(level, top);
        if (fuel == null) return Pulse.blocked("no_fuel");
        return new Pulse(recycle ? "recycling" : "ready", state.setValue(CHARGE, PULSES_PER_BATCH - 1),
                recycle ? null : water, fuel);
    }

    private static @Nullable SlotChange water(ServerLevel level, BlockPos pos) {
        SlotChange input = MechanicalPressBlock.findInput(level, pos, Items.WATER_BUCKET.getDefaultInstance());
        if (input == null || !input.replacement().isEmpty()) return null;
        return new SlotChange(input.box(), input.slot(), Items.BUCKET.getDefaultInstance());
    }

    private static @Nullable SlotChange fuel(ServerLevel level, BlockPos pos) {
        SlotChange coal = MechanicalPressBlock.findInput(level, pos, Items.COAL.getDefaultInstance());
        return coal != null ? coal : MechanicalPressBlock.findInput(level, pos, Items.CHARCOAL.getDefaultInstance());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            var phase = Component.translatable(STATUS + preview(server, pos, state).phase);
            player.sendOverlayMessage(Component.translatable(STATUS + "summary", phase, state.getValue(CHARGE)));
        }
        return InteractionResult.SUCCESS;
    }
}
