package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;

/** M1 水力冷压机。朝向即出口，进度值是机内唯一库存，随区块保存。 */
public final class MechanicalPressBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PROGRESS =
            IntegerProperty.create("progress", PressRule.EMPTY, PressRule.READY);

    public static final BooleanProperty UPGRADED = BooleanProperty.create("upgraded");
    private static final int INTERVAL = 5;
    private static final String STATUS = "status.veilmatics.press.";

    public MechanicalPressBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, PressRule.EMPTY).setValue(UPGRADED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, UPGRADED);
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // 原版计划刻随区块暂停和恢复。即使缺料、停机或出口堵塞也保留下一次检查。
        boolean upgraded = state.getValue(UPGRADED);
        Direction front = state.getValue(FACING);
        int progress = state.getValue(PROGRESS);
        boolean powered = progress != PressRule.READY && powered(level, pos, front);

        SlotChange input = progress == PressRule.EMPTY && powered
                ? findInput(level, pos.relative(front.getOpposite())) : null;
        SlotChange output = progress == PressRule.READY
                ? findOutput(level, pos.relative(front)) : null;
        int next = PressRule.next(progress, powered, input != null, output != null);
        // 停机时每半秒复查。正常运行时魔钢交替间隔 2、3 刻，十步共 25 刻。
        int interval = upgraded ? 2 + progress % 2 : INTERVAL;
        level.scheduleTick(pos, this, next == progress ? 10 : interval);
        if (next == progress) return;

        // 在服务端同一计划刻内提交。槽位先只做预览，机器写入失败时不改变箱子。
        // 进度变化不影响形状，避免在两次写入之间触发相邻方块的形状更新。
        if (level.setBlock(pos, state.setValue(PROGRESS, next), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
            if (input != null) {
                input.apply();
            } else if (output != null) {
                output.apply();
                FrontierOrders.plate(level, upgraded);
            }
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem) return InteractionResult.PASS;
        if (!stack.is(ContentRegistry.MOON_STEEL.get()) || state.getValue(UPGRADED) || !player.mayBuild()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level instanceof ServerLevel server && server.mayInteract(player, pos)
                && server.setBlock(pos, state.setValue(UPGRADED, true), UPDATE_CLIENTS)) {
            stack.consume(1, player);
            FrontierOrders.upgrade(server);
            player.sendOverlayMessage(Component.translatable(STATUS + "upgrade"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            Component message = status(server, pos, state);
            String rate = state.getValue(UPGRADED) ? "fast" : "normal";
            player.sendOverlayMessage(Component.translatable(STATUS + rate, message));
        }
        return InteractionResult.SUCCESS;
    }

    private static Component status(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        int progress = state.getValue(PROGRESS);
        if (progress == PressRule.READY) {
            if (inventory(level, pos.relative(front)) == null) return Component.translatable(STATUS + "outlet");
            boolean blocked = findOutput(level, pos.relative(front)) == null;
            return Component.translatable(STATUS + (blocked ? "output_full" : "output_ready"));
        }
        Drive drive = drive(level, pos, front);
        if (drive != Drive.RUNNING) {
            return Component.translatable(STATUS + drive.message);
        }
        if (progress == PressRule.EMPTY) {
            boolean missing = findInput(level, pos.relative(front.getOpposite())) == null;
            return Component.translatable(STATUS + (missing ? "no_input" : "ready"));
        }
        return Component.translatable(STATUS + "working", progress);
    }

    static boolean active(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(pos));
    }

    private static boolean powered(ServerLevel level, BlockPos pos, Direction front) {
        return drive(level, pos, front) == Drive.RUNNING;
    }

    private enum Drive {
        NO_SHAFT("shaft"), MISALIGNED("axis"), NO_WATER("water"), RUNNING("ready");

        final String message;
        Drive(String message) { this.message = message; }
    }

    private static Drive drive(ServerLevel level, BlockPos pos, Direction front) {
        Drive right = connected(level, pos, front.getClockWise());
        if (right == Drive.RUNNING) return right;
        Drive left = connected(level, pos, front.getCounterClockWise());
        if (left == Drive.RUNNING) return left;
        if (left == Drive.NO_WATER || right == Drive.NO_WATER) return Drive.NO_WATER;
        return left == Drive.MISALIGNED ? left : right;
    }

    private static Drive connected(ServerLevel level, BlockPos pos, Direction side) {
        for (int distance = 1; distance <= PressRule.MAX_SHAFTS + 1; distance++) {
            BlockPos cursor = pos.relative(side, distance);
            if (!active(level, cursor)) return Drive.NO_SHAFT;
            BlockState state = level.getBlockState(cursor);
            if (state.is(ContentRegistry.WATER_WHEEL.get())) {
                if (distance == 1) return Drive.NO_SHAFT;
                if (state.getValue(BlockStateProperties.AXIS) != side.getAxis()) return Drive.MISALIGNED;
                return hasFlow(level, cursor, side.getAxis()) ? Drive.RUNNING : Drive.NO_WATER;
            }
            if (!state.is(ContentRegistry.SHAFT.get())) return Drive.NO_SHAFT;
            if (state.getValue(BlockStateProperties.AXIS) != side.getAxis()) return Drive.MISALIGNED;
        }
        return Drive.NO_SHAFT;
    }

    private static boolean hasFlow(ServerLevel level, BlockPos wheel, Direction.Axis axis) {
        for (Direction face : Direction.values()) {
            if (face.getAxis() == axis) {
                continue;
            }
            BlockPos neighbor = wheel.relative(face);
            if (active(level, neighbor)) {
                FluidState fluid = level.getFluidState(neighbor);
                if (fluid.getType() == Fluids.WATER && !fluid.isSource()) {
                    return true;
                }
            }
        }
        return false;
    }

    // 不触发未开封战利品箱的生成。双箱在读取任一槽前先检查另一半。
    private static boolean available(ServerLevel level, BlockPos pos) {
        return active(level, pos)
                && level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity box
                && !box.isRemoved() && box.getLootTable() == null;
    }

    static Container inventory(ServerLevel level, BlockPos pos) {
        if (!available(level, pos)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() == Blocks.BARREL) {
            return (Container) level.getBlockEntity(pos);
        }
        if (state.getBlock() != Blocks.CHEST) {
            return null;
        }
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && !available(level, ChestBlock.getConnectedBlockPos(pos, state))) {
            return null;
        }
        return ChestBlock.getContainer((ChestBlock) Blocks.CHEST, state, level, pos, true);
    }

    private static SlotChange findInput(ServerLevel level, BlockPos pos) {
        return findInput(level, pos, Items.IRON_INGOT.getDefaultInstance());
    }

    static SlotChange findInput(ServerLevel level, BlockPos pos, ItemStack plain) {
        Container box = inventory(level, pos);
        if (box == null) {
            return null;
        }
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (ItemStack.isSameItemSameComponents(stack, plain)) {
                return new SlotChange(box, i, stack.copyWithCount(stack.getCount() - 1));
            }
        }
        return null;
    }

    private static SlotChange findOutput(ServerLevel level, BlockPos pos) {
        return findOutput(level, pos, ContentRegistry.IRON_PLATE.get().getDefaultInstance());
    }

    static SlotChange findOutput(ServerLevel level, BlockPos pos, ItemStack plate) {
        Container box = inventory(level, pos);
        if (box == null) {
            return null;
        }
        int empty = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) {
                if (empty == -1) {
                    empty = i;
                }
            } else if (ItemStack.isSameItemSameComponents(stack, plate)
                    && stack.getCount() < box.getMaxStackSize(stack)) {
                return new SlotChange(box, i, stack.copyWithCount(stack.getCount() + 1));
            }
        }
        return empty == -1 ? null : new SlotChange(box, empty, plate);
    }

    record SlotChange(Container box, int slot, ItemStack replacement) {
        void apply() {
            // 原版箱子和木桶的 setItem 已负责标脏和更新比较器。
            box.setItem(slot, replacement);
        }
    }
}
