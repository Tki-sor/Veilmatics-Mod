package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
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
import org.jspecify.annotations.Nullable;

/// A replacement prime mover mounted on the small boiler's existing
/// outlet. No residual electricity goes through the steam valve. A fresh
/// high-pressure fire keeps its exhaust for expansion instead of preheat.
public final class ImpulseTurbineBlock extends Block implements PowerPlant, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.impulse_turbine.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction,VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,3,16), box(1,3,1,15,12,5), box(2,3,5,14,12,12),
            box(3,3,12,13,14,15), box(4,12,2,12,14,5)));

    public ImpulseTurbineBlock(BlockBehaviour.Properties properties) {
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
        if (context.getClickedFace().getAxis().isHorizontal() && source.getBlock() instanceof SteamGeneratorBlock)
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
        return Expansion.gauge(EnergyBuffer.storedJ(server, pos, state));
    }

    @Override public int ratedW() { return Expansion.RATED_W; }

    public enum Phase {
        DETACHED, BACKWARDS, EMPTY, STROKE, TRANSITION, CHARGED, LOCKED, STOPPED;

        private static final Phase[] PHASES = values();

        public static Phase read(int value) {
            return value < 0 || value >= PHASES.length ? DETACHED : PHASES[value];
        }

        public Component label() {
            return Component.translatable(STATUS + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    static Direction inlet(ServerLevel level, BlockPos pos, BlockState state) {
        return MachinePorts.resolved(level, pos, Role.HEAT_IN, state.getValue(FACING).getOpposite());
    }

    static Phase inspect(ServerLevel level, BlockPos pos, BlockState state) {
        if (!PowerDispatch.terminalOpen(level,pos)) return Phase.STOPPED;
        var direction = inlet(level, pos, state);
        var source = pos.relative(direction);
        if (!PowerCableBlock.activePosition(level,source)) return Phase.DETACHED;
        var block = PowerCableBlock.loaded(level, source);
        if (block == null || !(block.getBlock() instanceof SteamGeneratorBlock)) return Phase.DETACHED;
        if (!PowerCableBlock.supplyPort(level,source,block,direction)) return Phase.BACKWARDS;
        if (!PowerDispatch.terminalOpen(level,source)) return Phase.LOCKED;
        var casing = ProcessBuffer.get(level, source, false);
        if (casing != null && !casing.highSteam() && block.getValue(SteamGeneratorBlock.CHARGE)>0)
            return Phase.TRANSITION;
        if (level.getBlockTicks().hasScheduledTick(source, block.getBlock())) return Phase.STROKE;
        return SteamGeneratorBlock.admit(level,source,direction.getOpposite(),false) == 0
                ? Phase.EMPTY : Phase.CHARGED;
    }

    @Override
    public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                        int joules, boolean exact, boolean commit) {
        if (joules <= 0 || exact && joules > PowerWindow.LINE_J) return 0;
        var wheel = ProcessBuffer.get(level, pos, false);
        if (wheel == null || wheel.getBlockState()!=state || wheel.admittingSteam) return 0;
        int available = wheel.joules();
        if (commit) wheel.admittingSteam = true;
        try {
            int admission = 0;
            if (available < Math.min(joules, PowerWindow.LINE_J)) {
                var from = inlet(level, pos, state);
                var source = pos.relative(from);
                // Even an old low-pressure stroke covers one full bus window.
                // Never commit the boiler for an impossible exact request.
                admission = SteamGeneratorBlock.admit(level, source, from.getOpposite(), commit);
            }
            var draw = Expansion.draw(available, joules, admission, exact);
            if (!commit) return draw.deliveredJ();
            // Comparator updates and fuel inventory changes are synchronous.
            // A new installation at the same coordinates cannot inherit this draw.
            if (wheel.isRemoved() || TransportBlockEntity.present(level,pos) != wheel || wheel.getBlockState()!=state)
                return 0;
            if (draw.deliveredJ()>0) {
                wheel.store(draw.reserveJ());
                wheel.deliverSteam(level.getGameTime(),draw.deliveredJ());
                int mark = (wheel.recipe() + draw.deliveredJ()) % ratedW();
                ProcessBuffer.signal(level,pos,ProcessBuffer.RUNNING,mark,admission==Expansion.EXPANDED_J);
                if (Expansion.gauge(available)!=Expansion.gauge(draw.reserveJ())) ComparatorOutput.update(level,pos,this);
            } else if (available==0) {
                ProcessBuffer.signal(level,pos,ProcessBuffer.NO_STOCK,wheel.recipe(),false,Role.HEAT_IN);
            }
            return draw.deliveredJ();
        } finally {
            if (commit) wheel.admittingSteam = false;
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return Component.translatable(STATUS+"summary", EngineeringUnits.power(PowerCircuit.actualW(level,pos)),
                EngineeringUnits.energy(EnergyBuffer.storedJ(level,pos,state)), inspect(level,pos,state).label());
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
