package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A wet trim stage for a sealed steam plant. No block entity or ticker:
/// a paid shot keeps the skin wet for one second and locks out another shot.
public final class WetTowerBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FLUSH = BooleanProperty.create("flush");
    public static final BooleanProperty WET = BooleanProperty.create("wet");
    private static final String KEY = "status.veilmatics.wet_tower.";
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(1, 0, 1, 15, 5, 15), Block.box(2, 5, 2, 14, 9, 14),
            Block.box(3, 9, 3, 13, 14, 13), Block.box(2, 14, 2, 14, 16, 14));

    public WetTowerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(FLUSH, false).setValue(WET, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLUSH, WET);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        return defaultBlockState().setValue(FACING, side.getAxis().isHorizontal()
                ? side.getOpposite() : context.getHorizontalDirection());
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror turn) {
        return state.setValue(FACING, turn.mirror(state.getValue(FACING)));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    static boolean seated(BlockState state, Direction side) {
        return state.getBlock() instanceof WetTowerBlock && state.getValue(FACING) == side;
    }
    static void arm(ServerLevel server, BlockPos pos, @Nullable BlockState state) {
        if (state == null || !(state.getBlock() instanceof WetTowerBlock tower)
                || state.getValue(WET) || server.getBlockTicks().hasScheduledTick(pos, tower)) return;
        server.scheduleTick(pos, tower, 1);
    }
    private static @Nullable ProcessBuffer tank(ServerLevel level, BlockPos pos, BlockState state) {
        var at = pos.relative(state.getValue(FACING));
        var base = PowerCableBlock.loaded(level, at);
        if (base == null || !(base.getBlock() instanceof SurgeTankBlock)) return null;
        return ProcessBuffer.get(level, at, false);
    }
    private static boolean vent(ServerLevel level, BlockPos pos) {
        var cap = PowerCableBlock.loaded(level, pos.above());
        return cap != null && cap.isAir();
    }
    private static boolean shut(ServerLevel level, BlockPos pos) {
        return !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (level instanceof ServerLevel server && !old.is(this)) {
            var reservoir = tank(server, pos, state);
            if (reservoir != null) reservoir.curtain(state.getValue(FACING).getOpposite()).attach(server.getGameTime());
            // A copied visual state must settle even with no tank behind it.
            if (state.getValue(WET)) server.scheduleTick(pos, this, WetCurtain.PERIOD);
            else arm(server, pos, state);
        }
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        var reservoir = tank(level, pos, state);
        if (reservoir != null) reservoir.detach(state.getValue(FACING).getOpposite());
    }
    /// Public, non-inventory telemetry for a mounted tower. No catch-up
    /// payment, capability transaction, world scan or implicit chunk load.
    public static WetCurtain.Meter meter(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof WetTowerBlock) || PowerCableBlock.loaded(level, pos) != state)
            return WetCurtain.Meter.EMPTY;
        var reservoir = tank(level, pos, state);
        if (reservoir == null) return WetCurtain.Meter.EMPTY;
        WetCurtain.Status mode;
        if (!vent(level, pos)) mode = WetCurtain.Status.BLOCKED;
        else if (shut(level, pos) || SurgeTankBlock.paused(level, reservoir.getBlockPos()))
            mode = WetCurtain.Status.CLOSED;
        else if (state.getValue(WET)) mode = WetCurtain.Status.ACTIVE;
        else if (reservoir.waterMb() < CondensingJacket.MIN_WATER_MB
                || WetCurtain.spare(reservoir.stock(level), ProcessBuffer.valve(level, reservoir.getBlockPos()).floorMb()) == 0)
            mode = WetCurtain.Status.DRY;
        else mode = WetCurtain.Status.READY;
        return reservoir.curtain(state.getValue(FACING).getOpposite()).read(level.getGameTime(), mode);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = tank(level, pos, state);
        boolean wet = tank != null && tank.thermal() && vent(level, pos) && !shut(level, pos)
                && tank.evaporate(level, state.getValue(FACING).getOpposite(), state.getValue(FLUSH));
        if (wet) level.scheduleTick(pos, this, WetCurtain.PERIOD);
        if (wet != state.getValue(WET) && level.getBlockState(pos) == state)
            level.setBlock(pos, state.setValue(WET, wet), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(WET) || !level.isEmptyBlock(pos.above())) return;
        double x = pos.getX() + 0.32 + 0.36 * random.nextFloat();
        double z = pos.getZ() + 0.32 + 0.36 * random.nextFloat();
        level.addParticle(ParticleTypes.CLOUD, x, pos.getY() + 1.01, z,
                0.001, 0.026 + 0.015 * random.nextFloat(), -0.002);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
                state = state.cycle(FLUSH);
                if (!server.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                arm(server, pos, state);
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = tank(level, pos, state);
        if (tank == null) return Component.translatable(KEY + "detached");
        boolean flush = state.getValue(FLUSH);
        var setting = Component.translatable(KEY + (flush ? "flush" : "trim"));
        if (!vent(level, pos)) return Component.translatable(KEY + "blocked", setting);
        var at = tank.getBlockPos();
        if (shut(level, pos) || SurgeTankBlock.paused(level, at)) return Component.translatable(KEY + "held", setting);
        var jacket = tank.jacket(level);
        int floor = ProcessBuffer.valve(level, at).floorMb();
        int stock = tank.stock(level);
        var heat = EngineeringUnits.energy(jacket.heatJ());
        if (state.getValue(WET)) return Component.translatable(KEY + "spray", setting, heat,
                EngineeringUnits.volume(WetCurtain.spare(stock, floor)));
        if (!jacket.primed() || WetCurtain.spare(stock, floor) == 0)
            return Component.translatable(KEY + "low", setting, EngineeringUnits.volume(Math.max(CondensingJacket.MIN_WATER_MB, floor)));
        return Component.translatable(KEY + "idle", setting, heat, EngineeringUnits.power(jacket.rejectionW()));
    }
}
