package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent;
import java.util.Map;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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

/// Demand-operated reciprocating engine. The press or lift has already
/// checked the item and the outlet before it may open the steam chest.
/// A status probe, a full outlet, or a reserved-only request can't fire.
public final class SteamEngineBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.steam_engine.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction,VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,3,16), box(2,3,1,14,12,6), box(1,3,5,15,14,13),
            box(3,12,6,13,15,12), box(4,4,13,12,12,16)));

    public SteamEngineBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var support = context.getClickedPos().relative(context.getClickedFace().getOpposite());
        var source = context.getLevel().getBlockState(support);
        Direction output = context.getHorizontalDirection().getOpposite();
        if (context.getClickedFace().getAxis().isHorizontal() && (source.getBlock() instanceof SteamGeneratorBlock || source.getBlock() instanceof SteamDuctBlock
                || Conduits.is(source) && SteamDuctBlock.socket(context.getLevel(), support, source, context.getClickedFace())))
            output = context.getClickedFace();
        return defaultBlockState().setValue(FACING,output);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override public int tankCapacity() { return 0; }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return 0;
        return CrankTravel.signal(EnergyBuffer.storedJ(server, pos, state));
    }


    static Direction output(Level level, BlockPos pos, BlockState state) {
        return MachinePorts.resolved(level, pos, Role.SHAFT, state.getValue(FACING));
    }

    // Encode mounting faces in the local frame. No inventory or adjacent
    // block scan is needed on the client when a player changes a coupling.
    private static int face(Direction from, Direction front) {
        if (from == Direction.DOWN) return 0;
        if (from == Direction.UP) return 1;
        if (from == front) return 2;
        if (from == front.getOpposite()) return 3;
        return from == front.getClockWise() ? 5 : 4;
    }

    static byte connections(ServerLevel level, BlockPos pos, BlockState state) {
        var facing = state.getValue(FACING);
        int shaft = face(output(level, pos, state), facing);
        int inlet = face(ImpulseTurbineBlock.inlet(level, pos, state), facing);
        return (byte)(shaft | inlet << 3);
    }

    static Drive turn(ServerLevel level, BlockPos pos, Direction towardLoad, int teeth, DriveIntent intent) {
        if (!PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 1)) return Drive.UNLOADED;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SteamEngineBlock) || output(level, pos, state) != towardLoad)
            return Drive.CRANK_AXIS;
        var crank = ProcessBuffer.get(level, pos, false);
        if (crank == null || crank.admittingSteam || !PowerDispatch.terminalOpen(level, pos)) return Drive.MOTOR_PAUSED;
        boolean run = intent == DriveIntent.RUN || intent == DriveIntent.RUN_STORED;
        int remaining = crank.joules(), cost = teeth * CrankTravel.TOOTH_J;
        if (remaining < cost && (intent == DriveIntent.RUN_STORED || intent == DriveIntent.LOCAL))
            return Drive.CRANK_STANDBY;
        if (run) crank.admittingSteam = true;
        try {
            long now = level.getGameTime();
            int supply = 0;
            if (remaining < cost) {
                var from = SteamMain.select(level, pos, ImpulseTurbineBlock.inlet(level, pos, state));
                supply = from.take(level, run);
                // Fuel and comparator callbacks may have removed this engine.
                if (crank.isRemoved() || TransportBlockEntity.present(level, pos) != crank || crank.getBlockState() != state)
                    return Drive.UNLOADED;
                if (supply == 0) {
                    if (run) ProcessBuffer.signal(level, pos, ProcessBuffer.NO_STOCK,
                            crank.recipe() & 15, false, Role.HEAT_IN);
                    return Drive.CRANK_DRY;
                }
                if (run) crank.passage(from.path(), now);
            }
            if (run) {
                int next = remaining + supply - cost;
                boolean shared = crank.mode() == ProcessBuffer.RUNNING && crank.sampleTick() == now;
                int mark = CrankTravel.advance(crank.recipe(), teeth, shared);
                crank.store(next);
                ProcessBuffer.signal(level, pos, ProcessBuffer.RUNNING, mark,
                        supply == Expansion.EXPANDED_J || shared && crank.accelerated());
                if (CrankTravel.signal(next) != CrankTravel.signal(remaining))
                    ComparatorOutput.update(level, pos, state.getBlock());
            }
            return Drive.CRANK_READY;
        } finally {
            if (run) crank.admittingSteam = false;
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int reserve = EnergyBuffer.storedJ(level, pos, state);
        return Component.translatable(STATUS + "summary", EngineeringUnits.energy(reserve),
                CrankTravel.teeth(reserve) / 2, CrankTravel.teeth(reserve),
                ImpulseTurbineBlock.inspect(level, pos, state).label());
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
