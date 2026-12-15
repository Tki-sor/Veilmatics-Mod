package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.ticks.TickPriority;

/// 顶箱里的晶片是可取回的调制板。最后一步才交换空匣和满匣。
public final class MoonResonatorBlock extends Block {
    private static final int STEPS = 40;
    private static final int INTERVAL = 20;
    private static final int STEPS_PER_PULSE = 5;
    private static final String STATUS = "status.veilmatics.moon_resonator.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PROGRESS = IntegerProperty.create("progress", 0, STEPS - 1);

    public MoonResonatorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS);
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

    private static int signal(int progress) {
        return Math.ceilDiv(progress * 15, STEPS - 1);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return signal(state.getValue(PROGRESS));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(PROGRESS) > 0) level.updateNeighbourForOutputSignal(pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Cycle cycle = evaluate(level, pos, state.getValue(FACING), true);
        int delay = cycle.phase.equals("power") ? SteamGeneratorBlock.INTERVAL + 1 : INTERVAL;
        var priority = cycle.phase.equals("electric") ? TickPriority.LOW : TickPriority.NORMAL;
        level.scheduleTick(pos, this, delay, priority);
        if (cycle.input == null) return;

        int current = state.getValue(PROGRESS);
        int next = current + cycle.steps >= STEPS ? 0 : current + cycle.steps;
        if (!level.setBlock(pos, state.setValue(PROGRESS, next), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (next == 0) {
            cycle.input.apply();
            cycle.output.apply();
            FrontierOrders.chargeCell(level);
        }
        if (signal(current) != signal(next)) level.updateNeighbourForOutputSignal(pos, this);
    }

    private record Cycle(String phase, int steps, SlotChange input, SlotChange output) {
        Cycle(String phase) { this(phase, 0, null, null); }
    }

    private static Cycle evaluate(ServerLevel level, BlockPos pos, Direction front, boolean run) {
        var input = MechanicalPressBlock.findInput(level, pos.relative(front.getOpposite()),
                ContentRegistry.MOON_CELL.get().getDefaultInstance());
        if (input == null) return new Cycle("missing");
        if (level.hasNeighborSignal(pos)) return new Cycle("paused");
        var output = MechanicalPressBlock.findOutput(level, pos.relative(front),
                ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
        if (output == null) return new Cycle("full");

        boolean tuned = MechanicalPressBlock.findInput(level, pos.above(),
                ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance()) != null;
        if (tuned && (run ? PowerCableBlock.draw(level, pos) : PowerCableBlock.canDraw(level, pos))) {
            return new Cycle("electric", STEPS_PER_PULSE, input, output);
        }
        Drive drive = MechanicalPressBlock.drive(level, pos, front);
        if (drive == Drive.RUNNING) return new Cycle(tuned ? "backup" : "running", 1, input, output);
        return new Cycle(tuned ? "power" : drive.message);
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
            Direction front = state.getValue(FACING);
            String phase = evaluate(server, pos, front, false).phase;
            if (phase.equals("missing") && server.hasNeighborSignal(pos)) {
                phase = "paused";
            } else if (phase.equals("full") && MechanicalPressBlock.inventory(server, pos.relative(front)) == null) {
                phase = "outlet";
            }
            player.sendOverlayMessage(Component.translatable(STATUS + "status", state.getValue(PROGRESS),
                    Component.translatable(STATUS + phase)));
        }
        return InteractionResult.SUCCESS;
    }
}
