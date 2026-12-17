package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.Locale;
import java.util.Map;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A positive-displacement relay splits two ordinary pipe networks. The inlet
/// can only draw the active band of surge tanks; a boiler, bath or hot line
/// cannot become an accidental source. No water inventory inside this block.
public final class RelayPumpBlock extends Block implements HydraulicDrive.Host, PowerProbeItem.LocalReadout, PowerInlet {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty GEAR = IntegerProperty.create("gear", 0, 2);
    private static final Map<Direction,VoxelShape> SHAPE = Shapes.rotateHorizontal(Shapes.or(
            box(1,0,1,15,3,15), box(2,3,2,14,11,14), box(3,11,3,13,13,13),
            box(5,5,0,11,10,2), box(5,5,14,11,10,16)));

    public RelayPumpBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(GEAR,RelayGear.LINE.ordinal()));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING, GEAR);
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

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face == state.getValue(FACING).getClockWise();
    }

    public enum Phase {
        WAIT(ProcessBuffer.IDLE), FLOW(ProcessBuffer.RUNNING), HOLD(ProcessBuffer.PAUSED),
        INLET(ProcessBuffer.DRY), FILL(ProcessBuffer.DRY), RESERVE(ProcessBuffer.DRY),
        RETURN(ProcessBuffer.JAMMED), OUTLET(ProcessBuffer.JAMMED), FULL(ProcessBuffer.JAMMED),
        RANGE(ProcessBuffer.JAMMED), VOLTAGE(ProcessBuffer.UNPOWERED), RANGE_IN(ProcessBuffer.JAMMED),
        SETPOINT(ProcessBuffer.IDLE);

        final int mode;
        Phase(int mode) { this.mode = mode; }
        int faultRow() {
            return switch (this) {
                case INLET, FILL, RESERVE, RANGE_IN -> PortStencil.RELAY.roles().indexOf(Role.WATER) + 1;
                case RETURN, OUTLET, FULL, RANGE -> PortStencil.RELAY.roles().indexOf(Role.PRODUCT) + 1;
                case VOLTAGE -> PortStencil.RELAY.roles().indexOf(Role.POWER) + 1;
                default -> 0;
            };
        }
        public Component message() {
            return Component.translatable("status.veilmatics.relay_pump." + (this == RANGE_IN ? RANGE : this).name().toLowerCase(Locale.ROOT));
        }
        private static final Phase[] STATES = values();
        public static Phase byCode(int number) {
            return number >= 0 && number < STATES.length ? STATES[number] : WAIT;
        }
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this))
            server.scheduleTick(pos, this, RelayGear.TICKS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var status = cycle(level,pos,state,true);
        if (level.getBlockState(pos).getBlock() != this) return;
        HydraulicDrive.publishRelay(level,pos,state,status);
        // A dry branch and a shut valve are cheap even in a large hall.
        int next = status == Phase.FLOW || status == Phase.VOLTAGE ? RelayGear.TICKS : 2*RelayGear.TICKS;
        level.scheduleTick(pos, this, next);
    }

    /// Neither an outlet shortage nor a plumbing loop may become a power sink.
    /// The live drive keeps any work paid just before the grid or the recipient changed.
    static Phase cycle(ServerLevel level, BlockPos pos, BlockState state, boolean apply) {
        var gauge = apply && TransportBlockEntity.present(level, pos) instanceof HydraulicDrive drive ? drive : null;
        if(gauge!=null){gauge.drawBudget=gauge.receivingSpace=-1;gauge.liftWork=0;}
        if (!level.isAreaLoaded(pos,1) || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return Phase.WAIT;
        if (level.hasNeighborSignal(pos)) return Phase.HOLD;
        var ports = MachinePorts.resolve(level,pos,state);
        var inlet = ports.side(Role.WATER);
        var outlet = ports.side(Role.PRODUCT);
        var pair = inlet == outlet ? LoomHydraulics.pair(level, pos.relative(inlet), inlet.getOpposite(), true) : null;
        if (inlet == outlet && pair == null) return Phase.RETURN;
        var supply = FluidLine.intake(level,pos.relative(inlet),inlet.getOpposite(),pair == null ? 0 : pair.first());
        if (supply.exhausted()) return Phase.RANGE_IN;
        if (gauge != null) gauge.drawBudget = supply.available();
        if (!supply.hasReserve()) return Phase.INLET;
        if (supply.available() == 0) return supply.hasReserveWater() ? Phase.RESERVE : Phase.FILL;
        var delivery = FluidLine.makeup(level,pos.relative(outlet),outlet.getOpposite(),pair == null ? 0 : pair.second());
        if (delivery.exhausted()) return Phase.RANGE;
        if (supply.sharesCircuit(delivery)) return Phase.RETURN;
        if (delivery.capacity() == 0 || delivery.hot()) return Phase.OUTLET;
        if (gauge != null) gauge.receivingSpace = delivery.room();
        if (delivery.room() == 0) return delivery.holding() ? Phase.SETPOINT : Phase.FULL;

        RelayGear gear = RelayGear.at(state.getValue(GEAR));
        int target = gear.demandMb(delivery.room(),supply.available());
        int held = EnergyBuffer.storedJ(level,pos,state);
        int unit=supply.relayPrice(delivery,pos,target);
        if(unit<=0)return Phase.WAIT;if(gauge!=null)gauge.liftWork=unit;
        int missing=Math.max(0,target*unit-held);
        if (missing > 0) {
            int received = PowerCableBlock.transfer(level,pos,ports.side(Role.POWER),missing,
                    gear.packetMb*RelayGear.J_PER_MB,apply);
            if (received > 0) {
                held += received;
                if (apply && !EnergyBuffer.storeJ(level,pos,state,held)) return Phase.WAIT;
            }
        }
        int amount=Math.min(target,held/unit);
        if (amount == 0) return Phase.VOLTAGE;
        if (!apply) return Phase.FLOW;
        if (!ports.holds(level,pos,state) || level.hasNeighborSignal(pos)) return Phase.WAIT;
        int actual = supply.passTo(delivery,amount);
        if (actual == 0) return Phase.WAIT;
        GridWork.spend(level,pos,state,actual*unit);
        if (gauge != null) {
            gauge.relayMoved+=actual;
            gauge.drawBudget -= actual;
            gauge.receivingSpace -= actual;
        }
        return Phase.FLOW;
    }

    static void align(ServerLevel server, BlockPos pos, BlockState state) {
        server.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
    }

    static boolean shift(ServerLevel server, BlockPos pos, BlockState state, int index) {
        if (index < 0 || index > 2 || !(state.getBlock() instanceof RelayPumpBlock)
                || server.getBlockState(pos) != state) return false;
        return state.getValue(GEAR) == index || server.setBlockAndUpdate(pos, state.setValue(GEAR,index));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer worker) {
            if (player.isSecondaryUseActive()) {
                var server = worker.level();
                var gear = RelayGear.at(state.getValue(GEAR)).next();
                if (MachinePorts.permitted(worker,server,pos) && shift(server,pos,state,gear.ordinal()))
                    player.sendOverlayMessage(rating(gear));
            } else MachinePortsMenu.open(worker,pos);
        }
        return InteractionResult.SUCCESS;
    }

    public static Component rating(RelayGear gear) {
        return Component.translatable("status.veilmatics.relay_pump.gear",EngineeringUnits.flow(gear.rateMb),
                EngineeringUnits.power(gear.powerW));
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return cycle(level,pos,state,false).message().copy().append(" · ").append(rating(RelayGear.at(state.getValue(GEAR))));
    }
}
