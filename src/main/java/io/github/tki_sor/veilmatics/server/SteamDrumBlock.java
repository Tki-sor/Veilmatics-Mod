package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import java.util.Map;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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


/// A double poppet steam accumulator. The same tapping serves as both
/// inlet and outlet. Never draw from another accumulator, even indirectly.
public final class SteamDrumBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final String STATUS = "status.veilmatics.steam_drum.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty POLICY = IntegerProperty.create("policy",PressureBank.DRAIN,PressureBank.CHARGE);
    private static final Map<Direction,VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,3,16), box(1,3,3,15,14,13), box(3,3,1,13,14,15),
            box(3,14,3,13,15,13),box(6,15,6,10,16,10)));

    public SteamDrumBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(POLICY, PressureBank.DRAIN));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING,POLICY);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var support = context.getClickedPos().relative(context.getClickedFace().getOpposite());
        var source = context.getLevel().getBlockState(support);
        Direction output = context.getHorizontalDirection().getOpposite();
        if (context.getClickedFace().getAxis().isHorizontal() && (source.getBlock() instanceof SteamDuctBlock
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
        return reserve(server,pos).analog();
    }

    static PressureBank reserve(ServerLevel level, BlockPos pos) {
        var vessel=ProcessBuffer.get(level,pos,false);
        return vessel==null ? PressureBank.EMPTY : vessel.pressure;
    }

    static boolean adjust(ServerLevel level, BlockPos pos, BlockState state, int policy) {
        if (policy<PressureBank.DRAIN || policy>PressureBank.CHARGE || state.getValue(POLICY)==policy) return false;
        var vessel = ProcessBuffer.get(level,pos,false);
        if (vessel==null || vessel.admittingSteam || vessel.getBlockState()!=state) return false;
        if (!level.setBlock(pos,state.setValue(POLICY,policy),UPDATE_CLIENTS)) return false;
        if (policy!=PressureBank.DRAIN && !vessel.pressure.full()) wake(level,pos,1);
        return true;
    }

    private static void wake(ServerLevel level, BlockPos pos, int delay) {
        var block=level.getBlockState(pos).getBlock();
        if (block instanceof SteamDrumBlock && !level.getBlockTicks().hasScheduledTick(pos,block))
            level.scheduleTick(pos,block,delay);
    }

    static Direction inlet(ServerLevel level, BlockPos pos, BlockState state) {
        return MachinePorts.resolved(level,pos,Role.HEAT_IN,state.getValue(FACING).getOpposite());
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int policy=state.getValue(POLICY);
        if (policy==PressureBank.DRAIN) return;
        var vessel=ProcessBuffer.get(level,pos,false);
        if (vessel==null || vessel.pressure.full() || vessel.admittingSteam) return;
        if (!PowerDispatch.terminalOpen(level,pos)) {
            wake(level,pos,20);
            return;
        }
        vessel.admittingSteam=true;
        try {
            // This single socket is a branch of a steam main. A boiler
            // right against the drum could fill but could never feed an engine.
            Direction tap=inlet(level,pos,state);
            var next=PowerCableBlock.loaded(level,pos.relative(tap));
            if (next == null || !(next.getBlock() instanceof SteamDuctBlock || Conduits.is(next))) {
                wake(level,pos,40);
                return;
            }
            var steam=SteamMain.charge(level,pos,tap);
            if (steam==null || policy==PressureBank.FINISH && !steam.lit(level)) {
                wake(level,pos,20);
                return;
            }
            var stroke=steam.stroke(level,true);
            int joules=stroke.joules;
            // Re-check after synchronous comparator and inventory callbacks.
            if (vessel.isRemoved() || TransportBlockEntity.present(level,pos)!=vessel) return;
            if (joules>0) {
                vessel.passage(steam.path(),level.getGameTime());
                publish(level,pos,vessel,vessel.pressure.fill(joules,stroke==SteamMain.Admission.WET),true);
            }
            if (!vessel.pressure.full()) wake(level,pos,PressureBank.RECOVERY_TICKS);
        } finally {
            vessel.admittingSteam=false;
        }
    }

    private static void publish(ServerLevel level, BlockPos pos, ProcessBuffer vessel, PressureBank bank, boolean intake) {
        int before=vessel.pressure.analog();
        vessel.pressure=bank;
        vessel.setChanged();
        ProcessBuffer.signal(level,pos,ProcessBuffer.RUNNING,bank.packed(),intake);
        if (before!=bank.analog()) ComparatorOutput.update(level,pos,vessel.getBlockState().getBlock());
    }

    static int discharge(ServerLevel level, BlockPos pos, Direction outlet, boolean commit) {
        var state=PowerCableBlock.loaded(level,pos);
        if (state==null || !(state.getBlock() instanceof SteamDrumBlock)
                || !PowerDispatch.terminalOpen(level,pos) || inlet(level,pos,state)!=outlet) return 0;
        var vessel=ProcessBuffer.get(level,pos,false);
        if (vessel==null || vessel.admittingSteam) return 0;
        long time=level.getGameTime();
        int offer=vessel.pressure.peek(time);
        if (offer<=0 || !commit) return offer;
        vessel.admittingSteam=true;
        try {
            publish(level,pos,vessel,vessel.pressure.release(time),false);
            if (state.getValue(POLICY)!=PressureBank.DRAIN) wake(level,pos,PressureBank.RECOVERY_TICKS);
            return offer;
        } finally {
            vessel.admittingSteam=false;
        }
    }

    public static Component name(int policy) { return Component.translatable(STATUS+"mode."+policy); }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var stock=reserve(level,pos);
        var mode=PowerDispatch.terminalOpen(level,pos) ? name(state.getValue(POLICY)) : Component.translatable(STATUS+"hold");
        return Component.translatable(STATUS+"summary",mode,stock.strokes(),EngineeringUnits.energy(stock.energyJ()));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server))
            return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive() && MachinePortsMenu.open(viewer,pos)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer,server,pos)) return InteractionResult.FAIL;
        var next=state.cycle(POLICY);
        if (player.isSecondaryUseActive() && adjust(server,pos,state,next.getValue(POLICY))) state=next;
        viewer.sendOverlayMessage(readStatus(server,pos,state));
        return InteractionResult.SUCCESS;
    }
}
