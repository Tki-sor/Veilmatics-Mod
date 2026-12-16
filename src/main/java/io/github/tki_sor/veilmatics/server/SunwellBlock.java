package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Daylight makes steam, not a free constant generator. The insulated drum
/// can run down after sunset or after a column is shortened. A closed outlet
/// never spends its heat. A full drum never boils away the last reserve.
public final class SunwellBlock extends Block implements PowerPlant, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    static final String STATUS = "status.veilmatics.sunwell.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = Shapes.or(
            box(0,0,0,16,3,16), box(1,3,1,15,12,15), box(2,12,2,14,16,14));

    public SunwellBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, SolarArc.STEP);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return 0;
        var tank = ProcessBuffer.get(server, pos, false);
        return tank == null ? 0 : gauge(tank);
    }

    private static int gauge(ProcessBuffer tank) {
        return SolarArc.gauge(tank.sun.height(), tank.joules(), 15);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, SolarArc.STEP);
        var tank = ProcessBuffer.get(level, pos, true);
        if (tank == null || tank.getBlockState() != state) return;
        int gauge = gauge(tank);
        var field = tank.sun = SolarField.inspect(level, pos);
        boolean open = PowerDispatch.terminalOpen(level, pos);
        int intercepted = open ? vaporise(level, pos, state, tank, field) : 0;
        boolean dry = field.plates() > 0 && field.light() > 0 && tank.waterMb() == 0
                && tank.joules() < field.height() * SolarArc.LAYER_J;
        if (!open) signal(level, pos, ProcessBuffer.PAUSED);
        else if (dry) signal(level, pos, ProcessBuffer.DRY);
        else if (tank.mode() != ProcessBuffer.RUNNING) signal(level, pos, ProcessBuffer.IDLE);
        tank.focus(open, intercepted);
        if (field.height() > 0) SunRiserBlock.glow(level, pos.above(field.height()), tank.collectedW());
        if (gauge(tank) != gauge) ComparatorOutput.update(level, pos, this);
    }

    private static int vaporise(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, SolarField.Map field) {
        int stock = tank.joules();
        int incoming = field.plates() * field.light();
        int direct = SolarArc.feedMb(field.height(), field.plates(), field.light(), stock, tank.waterMb());
        int room = SolarArc.vapourLimit(field.height(), stock, tank.waterMb());
        var batch = SandReservoir.plan(level, pos, incoming - direct, room - direct, field.light() == 0);
        int mb = direct + (batch == null ? 0 : batch.delivered);
        if (mb > 0) {
            try (var water = ProcessBuffer.reserveWater(level, pos, mb)) {
                if (water == null || !EnergyBuffer.storeJ(level, pos, state, stock + mb * SolarArc.J_PER_MB)) return 0;
                if (batch != null) batch.commit(level);
                water.commit();
            }
        } else if (batch != null) batch.commit(level);
        if (batch == null) return direct;
        batch.publish(level);
        // Receiver brightness follows actual collected light. Steam raised
        // solely from the sand reserve never lights the receiver at night.
        return direct + batch.captured;
    }

    private static void signal(ServerLevel level, BlockPos pos, int mode) {
        ProcessBuffer.signal(level, pos, mode, 0, false, mode == ProcessBuffer.DRY ? Role.WATER : null);
    }

    @Override public boolean steamDriven() { return true; }

    @Override public int ratedW() { return SolarArc.MAX_W; }

    @Override
    public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                        int joules, boolean exact, boolean commit) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank == null) return 0;
        int stock = tank.joules();
        int supplied = Math.min(stock, joules);
        if (supplied <= 0 || exact && supplied < joules) return 0;
        if (commit) {
            int before = gauge(tank);
            if (!EnergyBuffer.storeJ(level, pos, state, stock - supplied)) return 0;
            if (tank.mode() != ProcessBuffer.RUNNING || level.getGameTime() - tank.sampleTick() >= 10)
                signal(level, pos, ProcessBuffer.RUNNING);
            if (gauge(tank) != before) ComparatorOutput.update(level, pos, this);
        }
        return supplied;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        var field = tank == null ? SolarField.Map.CLEAR : tank.sun;
        int count = field.plates();
        if (field.height() == 0 && (tank == null || tank.joules() == 0)) return Component.translatable(STATUS + "column");
        return Component.translatable(STATUS + "summary", count, SolarArc.sites(field.height()),
                EngineeringUnits.power(SolarArc.potential(count, field.light())),
                EngineeringUnits.energy(tank == null ? 0 : tank.joules()),
                EngineeringUnits.volume(tank == null ? 0 : tank.waterMb()));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server))
            return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive() && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (!viewer.isWithinBlockInteractionRange(pos, 0) || !server.mayInteract(viewer, pos))
            return InteractionResult.FAIL;
        viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
