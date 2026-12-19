package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.WireRun;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A plain drawbench pulls soft copper. A winding head changes the die,
/// not the feedstock: each paid spindle has to take two real wires first.
public final class WireMillBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int WORK_J = 500, CYCLE = PowerWindow.TICKS;
    static final String KEY = "status.veilmatics.wire_mill.";
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 12, 16);

    public WireMillBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    @Override public int tankCapacity() { return 0; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override
    public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.DOWN;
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
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, true);
        if (tank != null && tank.getBlockState() == state && level.isAreaLoaded(pos, 2)) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (tank.hatch != null) tank.hatch.flush(level);
            if (ports.holds(level, pos, state)) {
                tank.checkingOutputs = true;
                tank.refused = null;
                try {
                    stroke(level, pos, state, tank, ports);
                } finally {
                    tank.checkingOutputs = false;
                }
            }
        }
        if (PowerCableBlock.loaded(level, pos) != null && level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, tank != null && tank.mode() == RUNNING && WireRun.heads(tank.recipe()) != 0 && !WireRun.payingOff(tank.recipe()) ? CYCLE / 2 : CYCLE);
    }

    static int allowance(Level level, BlockPos pos, Item item) {
        int sockets = WindingHeadBlock.sockets(level, pos);
        if (sockets != 0) return item == ContentRegistry.COPPER_WIRE.get() ? 2 * Integer.bitCount(WindingHeadBlock.usable(level,pos,sockets)) : 0;
        return item == Items.COPPER_INGOT || item == ContentRegistry.COPPER_STRIP.get() ? 1 : 0;
    }

    private record Load(Batch plan, Item product, int pieces, int lanes, boolean strip, int payoff, int start, int end) {
        int price(){return (start|end)==0?WORK_J:WORK_J/2;}
    }

    private static int first(int bits,int n){int selected=0;for(;bits!=0&&n-->0;bits&=bits-1)selected|=Integer.lowestOneBit(bits);return selected;}

    private static @Nullable Load load(ServerLevel level, BlockPos pos, MachinePorts ports, int heads, int lanes) {
        var inlet = pos.relative(ports.side(FEED));
        var outlet = pos.relative(ports.side(PRODUCT));
        var wire = ContentRegistry.COPPER_WIRE.get();
        var product = heads == 0 ? wire : ContentRegistry.MOTOR_COIL.get();
        if(heads!=0){
            int finishing=WindingCharge.workMask(level,pos,heads,true);
            if(finishing!=0){
                for(int n=Math.min(lanes,Integer.bitCount(finishing));n>=1;--n){
                    var batch=new Batch(level);
                    if(ComparatorOutput.canNotify(level,outlet)&&batch.publish(pos,PRODUCT,outlet,product,n))
                        return new Load(batch,product,n,n,false,0,0,first(finishing,n));
                }
                return new Load(null,product,0,0,false,0,0,0);
            }
            heads=WindingCharge.workMask(level,pos,heads,false);
            lanes=Math.min(lanes,Integer.bitCount(heads));
            if(lanes==0)return null;
        }
        if (!ComparatorOutput.canNotify(level, inlet)) return null;
        var box = WorkshopHatch.input(level, pos, FEED, inlet);
        if (box == null) return payoff(level, pos, heads, lanes);
        boolean jam = false;
        for (int n = heads == 0 ? 2 : lanes; n >= 1; --n) {
            boolean strip = heads == 0 && n == 2;
            var metal = heads != 0 ? wire : strip ? ContentRegistry.COPPER_STRIP.get() : Items.COPPER_INGOT;
            var batch = new Batch(level);
            if (!batch.reserve(box, metal, heads == 0 ? -1 : -2 * n)) continue;
            // At admission only test discharge capacity. The second half
            // decides where the actual product goes; a later jam parks the coil.
            var discharge=heads==0 ? batch : new Batch(level);
            if (ComparatorOutput.canNotify(level, outlet) && discharge.publish(pos, PRODUCT, outlet, product, n))
                return new Load(batch, product, n, heads == 0 ? 1 : n, strip, 0,first(heads,n),0);
            jam = true;
        }
        return jam ? new Load(null, product, 0, 0, false, 0,0,0) : payoff(level, pos, heads, lanes);
    }

    /// The outside stand draws a real strip into the mill before its head
    /// can wind. A partly full wire pocket may still accept one whole draw.
    private static @Nullable Load payoff(ServerLevel level, BlockPos pos, int heads, int lanes) {
        if (heads == 0 || lanes == 0) return null;
        var unit = ProcessBuffer.get(level, pos, false);
        if (unit == null) return null;
        var wire = ContentRegistry.COPPER_WIRE.get();
        int staged = unit.staged(FEED, wire);
        lanes = Math.min(lanes, Integer.bitCount(heads) - staged / 2);
        if (lanes <= 0) return null;
        var plan = new Batch(level);
        int mask = 0;
        for (int left = heads; left != 0 && lanes > 0; left &= left - 1) {
            int bit = Integer.lowestOneBit(left);
            var side = StripPayoffBlock.side(bit);
            if (!StripPayoffBlock.fitted(level, pos, side)) continue;
            var feed = pos.relative(side, 3);
            var source = MechanicalPressBlock.inventory(level, feed);
            if (source != null && ComparatorOutput.canMarkChanged(level, feed, source)
                    && plan.reserve(source, ContentRegistry.COPPER_STRIP.get(), -1)) {
                mask |= bit;
                --lanes;
            }
        }
        if (mask == 0) return null;
        int count = Integer.bitCount(mask);
        if (!plan.reserve(unit.workshop().wireFeed(), wire, 2 * count))
            return new Load(null, wire, 0, 0, true, mask,0,0);
        return new Load(plan, wire, 2 * count, count, true, mask,0,0);
    }

    private static void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit, MachinePorts ports) {
        int mounted = WindingHeadBlock.sockets(level, pos);
        int heads=WindingHeadBlock.usable(level,pos,mounted);
        if (mounted!=0 && heads==0) { rest(level,pos,ports,mounted,PAUSED,null); return; }
        if (SignalLanes.held(level, pos)) {
            rest(level, pos, ports, heads, PAUSED, null);
            return;
        }
        var demand = load(level, pos, ports, heads, Integer.bitCount(heads));
        if (demand == null || demand.lanes == 0) {
            rest(level, pos, ports, heads, demand == null ? NO_STOCK : JAMMED, demand == null ? FEED : PRODUCT);
            return;
        }
        // A turning water shaft covers one spindle. The grid only pays
        // for the others and can also run this machine on its own.
        Direction shaft = ports.side(SHAFT);
        boolean water = MechanicalPressBlock.waterShaft(level, pos, shaft) == MechanicalPressBlock.Drive.RUNNING;
        int price=demand.price();
        int electric = demand.lanes - (water ? 1 : 0);
        int tooth=io.github.tki_sor.veilmatics.simulation.CrankTravel.TOOTH_J;
        int prior=unit.joules();
        int turns=water?0:MechanicalPressBlock.shopTeeth(level,pos,shaft,Math.ceilDiv(Math.max(0,price*electric-prior),tooth));
        if(turns>0&&!unit.isRemoved()&&ports.holds(level,pos,state))unit.store(unit.joules()+turns*tooth);
        int afterShaft=unit.joules();
        if (electric > 0&&afterShaft<price*electric) GridWork.advance(level, pos, state, price * electric, CYCLE);
        boolean drewGrid=unit.joules()>afterShaft;
        if (unit.isRemoved() || !ports.holds(level, pos, state) || SignalLanes.held(level, pos)
                || WindingHeadBlock.sockets(level,pos)!=mounted || WindingHeadBlock.usable(level,pos,mounted)!=heads) return;
        if (water && electric > 0)
            water = MechanicalPressBlock.waterShaft(level, pos, shaft) == MechanicalPressBlock.Drive.RUNNING;
        int paid = Math.min(demand.lanes, unit.joules() / price + (water ? 1 : 0));
        if (paid == 0) {
            rest(level, pos, ports, heads, UNPOWERED, POWER);
            return;
        }
        var live = electric == 0 ? demand : load(level, pos, ports, heads, paid);
        if (live == null || live.lanes == 0 || unit.isRemoved() || !ports.holds(level, pos, state)) return;
        int cost = (live.lanes - (water ? 1 : 0)) * price;
        if (unit.joules() < cost || live.price()!=price) return;
        int held=live.start|live.end;
        if(held!=0 && WindingCharge.workMask(level,pos,held,live.end!=0)!=held)return;
        if (cost > 0) GridWork.spend(level, pos, state, cost);
        for(int bits=held;bits!=0;bits&=bits-1)
            WindingCharge.at(level,pos,StripPayoffBlock.side(Integer.lowestOneBit(bits))).change(live.start!=0,level.getGameTime());
        live.plan.release();
        if (unit.isRemoved() || !ports.holds(level, pos, state)) return;
        if(live.start==0) WorkshopMeter.observe(unit, level.getGameTime(), live.product, live.pieces, drewGrid);
        int program = held!=0 ? (heads | held<<6) : live.payoff == 0 ? WireRun.program(heads, live.lanes, live.strip) : WireRun.payoff(heads, live.payoff);
        ProcessBuffer.signal(level, pos, RUNNING, program | (Math.min(3,Math.ceilDiv(turns*tooth,WORK_J))<<14), water, CellEnvelope.outlets(ports, false), 1, null);
    }

    private static void rest(ServerLevel level, BlockPos pos, MachinePorts ports, int heads, int mode, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, WireRun.program(heads, 0, false), false,
                CellEnvelope.outlets(ports, false), 0, fault);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var unit = ProcessBuffer.get(level, pos, false);
        int heads = WindingHeadBlock.sockets(level, pos);
        if (heads == 0) return Component.translatable(KEY + "draw");
        int invalid=heads & ~WindingHeadBlock.usable(level,pos,heads);
        if(invalid!=0) return WindingHeadBlock.shortfall(pos.relative(StripPayoffBlock.side(Integer.lowestOneBit(invalid))));
        int spinning = unit != null && unit.mode() == RUNNING ? WireRun.active(unit.recipe()) & heads : 0;
        if (spinning != 0 && WireRun.payingOff(unit.recipe()))
            return Component.translatable(KEY + "payoff", Integer.bitCount(spinning));
        return Component.translatable(KEY + "wind", Integer.bitCount(spinning), Integer.bitCount(heads));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
