package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SpurRatchet;
import java.util.Map;

import static io.github.tki_sor.veilmatics.server.BeltCrown.goodBed;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Retrofit an existing flat belt without moving the material on it. The blue
/// end of the fork points AT the spur. There is no front property: the belt
/// underneath keeps its own direction, drive, order and cargo.
public final class SpurArmBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CAM = IntegerProperty.create("cam", 0, SpurRatchet.PAIRS);
    static final int STROKE = 1;
    private static final String KEY = "status.veilmatics.spur_arm.";
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 9, 15, 6, 16), box(5, 0, 2, 11, 5, 9), box(1, 2, 0, 15, 4, 3)));
    private static final Map<Direction, VoxelShape> READERS = Shapes.rotateHorizontal(Shapes.or(
            SHAPES.get(Direction.NORTH), box(.8, 6, 9, 5.2, 7.3, 14.6), box(10.8, 6, 9, 15.2, 7.3, 14.6)));

    private final boolean sampling;
    public SpurArmBlock(Properties properties) { this(properties, false); }

    public SpurArmBlock(Properties properties, boolean sampling) {
        super(properties);
        this.sampling = sampling;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CAM, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CAM);
    }

    @Override public SpurArmEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpurArmEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (sampling ? READERS : SHAPES).get(state.getValue(FACING));
    }

    public static boolean sampling(BlockState head) {
        return head.getBlock() instanceof SpurArmBlock block && block.sampling;
    }

    static boolean fits(BlockState head, @Nullable BlockState belt) {
        return belt != null && goodBed(belt)
                && head.getValue(FACING).getAxis() != TransportBlock.output(belt).getAxis();
    }

    public static boolean sideTo(BlockState head, Direction toward) {
        return head.getBlock() instanceof SpurArmBlock && head.getValue(FACING) == toward;
    }

    static boolean opens(BlockGetter world, BlockPos at, BlockState belt, Direction toward) {
        return goodBed(belt) && TransportBlock.output(belt).getAxis() != toward.getAxis()
                && sideTo(world.getBlockState(at.above()), toward);
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (bed == null || !goodBed(bed) || BeltLayout.inHoistWay(level, pos)) return null;
        var right = TransportBlock.output(bed).getClockWise();
        var hit = context.getClickLocation();
        double side = (hit.x - pos.getX() - .5) * right.getStepX() + (hit.z - pos.getZ() - .5) * right.getStepZ();
        return defaultBlockState().setValue(FACING, side < 0 ? right.getOpposite() : right);
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return fits(state, level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return side == Direction.DOWN && !fits(state, neighbor) ? Blocks.AIR.defaultBlockState() : state;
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

    /// The side must actually start with a level belt pointing away. No sideways
    /// injection into an inventory or a passing line, even for overflow.
    static boolean connected(ServerLevel level, BlockPos pos, Direction side) {
        var spur = pos.below().relative(side);
        if (!TransportBlockEntity.available(level, spur)) return false;
        return connected(level.getBlockState(spur), side);
    }

    public static boolean connected(@Nullable BlockState receiver, Direction side) {
        return goodBed(receiver) && TransportBlock.output(receiver) == side;
    }

    static boolean bypass(ServerLevel level, BlockPos pos) {
        return !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!TransportBlockEntity.available(server, pos)
                    || !(TransportBlockEntity.present(server, pos) instanceof SpurArmEntity arm)
                    || arm.getBlockState() != state) return InteractionResult.FAIL;
            if (sampling && !player.isSecondaryUseActive()) {
                player.sendOverlayMessage(readStatus(server, pos, state));
                return InteractionResult.SUCCESS;
            }
            var next = player.isSecondaryUseActive()
                    ? state.setValue(FACING, state.getValue(FACING).getOpposite()) : state.cycle(CAM);
            if (!server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
            arm.resetCam();
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .36F, .7F + .12F * next.getValue(CAM));
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        if (type != STROKE) return super.triggerEvent(state, level, pos, type, data);
        if (level.isClientSide() && level.getBlockEntity(pos) instanceof SpurArmEntity arm)
            arm.stroke(level.getGameTime(), data);
        return true;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var side = state.getValue(FACING);
        var direction = Component.translatable("machine_ports.veilmatics.world." + side.getSerializedName());
        if (!level.isAreaLoaded(pos, 1) || !(TransportBlockEntity.present(level, pos) instanceof SpurArmEntity arm))
            return Component.translatable("status.veilmatics.power_probe.unloaded");
        if (sampling) return sampleStatus(level, pos, side, direction);
        var ratio = Component.translatable(KEY + "cam" + state.getValue(CAM));
        String status = bypass(level, pos) ? "locked" : !connected(level, pos, side) ? "absent"
                : arm.branchDue() ? "branch" : "through";
        return Component.translatable(KEY + "reading", direction, ratio, Component.translatable(KEY + status));
    }

    private static Component sampleStatus(ServerLevel level, BlockPos pos, Direction side, Component direction) {
        String key = "status.veilmatics.sample_sorter.";
        if (bypass(level, pos)) return Component.translatable(key + "bypass", direction);
        if (!connected(level, pos, side)) return Component.translatable(key + "start", direction);
        var line = SupplyLine.follow(level, pos.below(), side);
        var book = ResearchLedger.get(level);
        boolean waiting = false;
        if (line.suppliesSamples() && book.tech() != null && !book.paused()) for (var part : book.requirements()) {
            int left = book.dispatch.uncovered(part, book.requested(part));
            if (left <= 0) continue;
            var lab = line.recipient(level, part);
            if (lab == null || level.hasNeighborSignal(lab.getBlockPos()) || lab.room(level) <= line.traffic().size()) {
                waiting = true;
                continue;
            }
            if (lab.deficit(level, part) > line.count(part))
                return Component.translatable(key + "needed", direction, part.getDefaultInstance().getHoverName(), left);
        }
        var order = RestockCall.passing(level, line, Items.AIR);
        if (order.callTarget() != null)
            return Component.translatable(key + "refill", direction,
                    order.sample().getDefaultInstance().getHoverName(), order.batch());
        if (order == DemandFeederEntity.Pull.READY)
            return Component.translatable(key + "stocked", direction);
        if (order.phase() == DemandFeederEntity.Phase.HOLD)
            return Component.translatable(key + "held", direction);
        if (order.phase() == DemandFeederEntity.Phase.CLOSED || order == DemandFeederEntity.Pull.STRAY)
            return Component.translatable(key + "full", direction);
        if (!line.suppliesSamples()) return Component.translatable(key + "route", direction);
        if (book.tech() == null) return Component.translatable(key + "idle", direction);
        if (book.paused()) return Component.translatable(key + "paused", direction);
        return Component.translatable(key + (waiting ? "full" : "covered"), direction);
    }
}
