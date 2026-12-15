package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.findInput;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.findOutput;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/// 朝向为出口。月能和在制品随方块状态保存，月晶匣只在相邻容器间交换。
public final class MoonInfuserBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int READY = 4;
    public static final IntegerProperty PROGRESS =
            IntegerProperty.create("progress", 0, READY);

    private static final int CAPACITY = 8;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, CAPACITY);
    private static final int INTERVAL = 10;
    private static final String STATUS = "status.veilmatics.moon.";

    public MoonInfuserBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0).setValue(CHARGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, CHARGE);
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
        level.scheduleTick(pos, this, INTERVAL);
        Step step = preview(level, pos, state);
        BlockState next = state.setValue(CHARGE, step.charge).setValue(PROGRESS, step.progress);
        if (state == next || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (step.exchange != null) step.exchange.run();
    }

    /// 读数和计划刻共用预览；只有方块状态写入成功才提交箱子变化。
    private record Step(int charge, int progress, String phase, Runnable exchange) {
        Step(int charge, int progress, String phase) {
            this(charge, progress, phase, null);
        }
    }

    private static Step preview(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        BlockPos outlet = pos.relative(front);
        int progress = state.getValue(PROGRESS);
        int charge = state.getValue(CHARGE);
        if (charge < CAPACITY && moonlight(level, pos)) charge++;

        if (progress == READY) {
            var steel = findOutput(level, outlet, ContentRegistry.MOON_STEEL.get().getDefaultInstance());
            if (steel == null) return new Step(charge, READY, "full");
            return new Step(charge, 0, "ready", () -> {
                steel.apply();
                FrontierOrders.steel(level,pos);
            });
        }
        if (progress > 0) return new Step(charge, progress + 1, "working");

        BlockPos rear = pos.relative(front.getOpposite());
        var plate = findInput(level, rear, ContentRegistry.IRON_PLATE.get().getDefaultInstance());
        if (plate != null) {
            if (charge > 0) return new Step(charge - 1, 1, "queued", plate::apply);
            var supply = findInput(level, pos.relative(front.getCounterClockWise()),
                    ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
            if (supply == null) return new Step(0, 0, "wait");
            var empty = findOutput(level, pos.relative(front.getClockWise()),
                    ContentRegistry.MOON_CELL.get().getDefaultInstance());
            if (empty == null) return new Step(0, 0, "cell_return");
            if (findOutput(level, outlet, ContentRegistry.MOON_STEEL.get().getDefaultInstance()) == null) {
                return new Step(0, 0, "full");
            }
            return new Step(CAPACITY, 0, "cell_power", () -> {
                supply.apply();
                empty.apply();
                FrontierOrders.dischargeCell(level,pos);
            });
        }

        var cell = findInput(level, rear, ContentRegistry.MOON_CELL.get().getDefaultInstance());
        if (cell == null) return new Step(charge, 0, "missing");
        if (charge < CAPACITY) return new Step(charge, 0, "cell_wait");
        var filled = findOutput(level, outlet, ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
        if (filled == null) return new Step(charge, 0, "cell_full");
        return new Step(0, 0, "cell_ready", () -> {
            cell.apply();
            filled.apply();
            FrontierOrders.chargeCell(level);
        });
    }

    private static boolean moonlight(ServerLevel level, BlockPos pos) {
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
        return level.dimension() == Level.OVERWORLD && time >= 13000 && time < 23000 && exposed(level, pos);
    }

    /// 区块的天光源列随遮挡同步变化，亮度传播可能晚于本刻新搭的屋顶。
    private static boolean exposed(ServerLevel level, BlockPos pos) {
        if (!level.dimensionType().hasSkyLight()) return false;
        var sources = level.getChunkAt(pos).getSkyLightSources();
        return sources.getLowestSourceY(SectionPos.sectionRelative(pos.getX()), SectionPos.sectionRelative(pos.getZ()))
                <= pos.getY() + 1;
    }

    @Override
    protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem
                ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            int progress = state.getValue(PROGRESS);
            int charge = state.getValue(CHARGE);
            player.sendOverlayMessage(Component.translatable(STATUS + "status", charge, progress,
                    phase(server, pos, state)));
        }
        return InteractionResult.SUCCESS;
    }

    private static Component phase(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        String phase = preview(level, pos, state).phase;
        if (phase.equals("wait")) {
            if (level.dimension() != Level.OVERWORLD) phase = "world";
            else if (!exposed(level, pos)) phase = "roof";
        } else if ((phase.equals("full") || phase.equals("cell_full"))
                && MechanicalPressBlock.inventory(level, pos.relative(front)) == null) {
            phase = "outlet";
        } else if (phase.equals("missing") && state.getValue(CHARGE) < CAPACITY && moonlight(level, pos)) {
            phase = "charging";
        }
        return switch (phase) {
            case "wait", "world", "roof", "cell_power", "cell_return" -> Component.translatable(STATUS + phase,
                    direction(front.getCounterClockWise()), direction(front.getClockWise()));
            default -> Component.translatable(STATUS + phase);
        };
    }

    private static Component direction(Direction direction) {
        return Component.translatable("hud.veilmatics." + direction.getSerializedName());
    }
}
