package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import java.util.Locale;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Player-shaped wash-water recovery. Side runs share a header; the tallest
/// uninterrupted rise sets the yield when an adjacent machine actually finishes.
public final class RefluxStillBlock extends Block implements EnergyBuffer.Host, PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final PlantShape TOWER = new PlantShape(Reflux.SECTIONS, Reflux.REACH,
            s -> s.getBlock() instanceof RefluxStillBlock, s -> s.getBlock() instanceof WashGalleryBlock,
            (a, side, b) -> true);
    private static final VoxelShape SHAPE = Shapes.or(box(1,0,1,15,4,15), box(1,4,1,15,11,15), box(2,11,2,14,15,14));

    public RefluxStillBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public RefluxDrive newBlockEntity(BlockPos pos, BlockState state) { return new RefluxDrive(pos, state); }
    @Override public boolean acceptsPower(BlockState state, Direction side) { return side == Direction.DOWN; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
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
        if (level instanceof ServerLevel server && !old.is(this)) {
            TOWER.changed(level, pos);
            wake(server, pos);
        }
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        TOWER.changed(level, pos);
        MachinePorts.removed(level, pos);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof RefluxDrive drive
                ? Reflux.comparator(drive.pendingMb()) : 0;
    }

    public enum Phase {
        IDLE(ProcessBuffer.IDLE), FLOW(ProcessBuffer.RUNNING), HOLD(ProcessBuffer.PAUSED),
        OUTLET(ProcessBuffer.JAMMED), FULL(ProcessBuffer.JAMMED), RANGE(ProcessBuffer.JAMMED),
        VOLTAGE(ProcessBuffer.UNPOWERED), EMPTY(ProcessBuffer.DRY), CONFLICT(ProcessBuffer.DRY),
        UNLOADED(ProcessBuffer.PAUSED), UNBOUND(ProcessBuffer.DRY), TOO_LARGE(ProcessBuffer.DRY);

        public final int mode;
        Phase(int mode) { this.mode = mode; }
        public static Phase of(PlantShape.View view) {
            return switch (view.status()) {
                case READY -> IDLE;
                case EMPTY -> EMPTY;
                case UNBOUND -> UNBOUND;
                case CONFLICT -> CONFLICT;
                case UNLOADED -> UNLOADED;
                case TOO_LARGE -> TOO_LARGE;
            };
        }
        private static final Phase[] STATES = values();
        public static Phase at(int id) { return id < 0 || id >= STATES.length ? IDLE : STATES[id]; }
        int faultRow() {
            return switch (this) {
                case OUTLET, FULL, RANGE -> PortStencil.REFLUX.roles().indexOf(Role.PRODUCT) + 1;
                case VOLTAGE -> PortStencil.REFLUX.roles().indexOf(Role.POWER) + 1;
                default -> 0;
            };
        }
        public Component message() {
            return Component.translatable("status.veilmatics.reflux_still." + name().toLowerCase(Locale.ROOT));
        }
    }

    /// Called once, after both item delivery and the water debit commit. A
    /// second arm on the same load is a fallback, never a second receipt.
    static void collect(ServerLevel level, BlockPos site, int spentMb) {
        collect(level, site, spentMb, 0);
    }

    /// A casting run pays once for the whole bed. Sample its committed
    /// layout instead of walking every neighboring roller: a nearby idle
    /// spur or another drive's frame must never receive this coolant.
    static void collect(ServerLevel level, BlockPos site, int spentMb, int rack) {
        collect(level, site, spentMb, rack, null);
    }
    static void collectFace(ServerLevel level, BlockPos site, Direction outlet, int spentMb) {
        collect(level, site, spentMb, 0, outlet);
    }

    private static void collect(ServerLevel level, BlockPos site, int spentMb, int rack,
                                @org.jspecify.annotations.Nullable Direction outlet) {
        var selection=new Capture(level,spentMb);
        if(selection.limit==0)return;
        sites: for (int slot = 0; slot < ToolRackBlock.size(rack); slot++) {
            var seat = slot == 0 ? site : site.offset(ToolRackBlock.x(rack, slot), 0, ToolRackBlock.z(rack, slot));
            for (var side : FluidPipeBlock.SIDES) {
                if (outlet != null && outlet != side) continue;
                if(selection.consider(seat.relative(side)))break sites;
            }
        }
        selection.commit();
    }

    /// Each paid process supplies one receipt, not one receipt per drain.
    /// The flat list consists only of cells directly outside real wet ports.
    static void captureAt(ServerLevel level,int spentMb,Iterable<BlockPos> outside){
        var selection=new Capture(level,spentMb);
        if(selection.limit==0)return;
        for(var p:outside)if(selection.consider(p))break;
        selection.commit();
    }

    private static final class Capture {
        final ServerLevel level; final int spent,limit;
        int captured; RefluxDrive best;
        Capture(ServerLevel level,int spent){this.level=level;this.spent=spent;this.limit=Reflux.capture(spent,Reflux.TIERS,0);}
        boolean consider(BlockPos next){
            var state=PowerCableBlock.loaded(level,next);
            if(state==null||!(state.getBlock() instanceof WashGalleryBlock))return false;
            var view=TOWER.read(level,next);var owner=view.owner();
            if(!view.active()||owner==null||!PowerCableBlock.activePosition(level,owner)
                    ||!(TransportBlockEntity.present(level,owner) instanceof RefluxDrive drive)||drive==best||drive.isRemoved())return false;
            int amount=Reflux.capture(spent,drive.tiers(view),drive.pendingMb());
            if(amount>captured){best=drive;captured=amount;}
            return captured==limit;
        }
        void commit(){
            if(best==null)return;
            best.receive(level,captured);
            if(!best.isRemoved()&&best.getBlockState().getBlock() instanceof RefluxStillBlock still)
                still.wake(level,best.getBlockPos());
        }
    }

    private void wake(ServerLevel level, BlockPos pos) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(TransportBlockEntity.present(level, pos) instanceof RefluxDrive drive) || drive.pendingMb() == 0) return;
        var phase = cycle(level, pos, state, drive);
        if (drive.isRemoved()) return;
        if (phase != Phase.FLOW) drive.publish(level, phase, 0);
        if (drive.pendingMb() > 0) wake(level, pos);
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState state, RefluxDrive drive) {
        var shape = TOWER.read(level, pos);
        if (!shape.active()) return Phase.of(shape);
        if (!level.isAreaLoaded(pos,1) || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.HOLD;
        var ports = MachinePorts.resolve(level, pos, state);
        var outlet = ports.side(Role.PRODUCT);
        var to = pos.relative(outlet);
        var line = FluidLine.fromPump(level, to, outlet.getOpposite());
        if (line.exhausted()) return Phase.RANGE;
        if (line.capacity() == 0 || line.hot()) return Phase.OUTLET;
        int target = Reflux.stroke(drive.pendingMb(), line.room());
        if (target == 0) return Phase.FULL;

        int missing = target * Reflux.J_PER_MB - drive.joules();
        if (missing > 0) {
            int paid = PowerCableBlock.transfer(level, pos, ports.side(Role.POWER), missing,
                    Reflux.STROKE_MB * Reflux.J_PER_MB, true);
            if (drive.isRemoved()) return Phase.IDLE;
            if (paid > 0) drive.store(drive.joules() + paid);
            if (!ports.holds(level, pos, state) || level.hasNeighborSignal(pos)
                    || !TOWER.read(level, pos).active()) return Phase.IDLE;
            if (drive.joules() < Reflux.J_PER_MB) return Phase.VOLTAGE;
            // A synchronously powered boiler can consume from the same water main.
            line = FluidLine.fromPump(level, to, outlet.getOpposite());
            if (line.exhausted()) return Phase.RANGE;
            if (line.capacity() == 0 || line.hot()) return Phase.OUTLET;
        }
        int amount = Math.min(target, drive.joules() / Reflux.J_PER_MB);
        int before = drive.pendingMb();
        int sent;
        try (var tx = Transaction.openRoot()) {
            sent = line.supply(amount, tx);
            if (sent == 0) return Phase.FULL;
            drive.deliver(level, sent);
            tx.commit();
        }
        if (!drive.isRemoved()) {
            drive.publish(level, Phase.FLOW, sent);
            drive.signal(level, before);
        }
        return Phase.FLOW;
    }

    static Component reading(ServerLevel level, BlockPos pos) {
        var view = TOWER.read(level, pos);
        var host = view.owner();
        if (!view.active()) return Phase.of(view).message();
        if (host == null || !(TransportBlockEntity.present(level, host) instanceof RefluxDrive drive))
            return Phase.UNLOADED.message();
        long now = level.getGameTime();
        return Component.translatable("status.veilmatics.reflux_still.gauge", drive.phase(now).message(),
                Reflux.percent(drive.tiers(view)), EngineeringUnits.volume(drive.pendingMb()),
                EngineeringUnits.flow(drive.recent(now,false) / 4.0));
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) { return reading(level, pos); }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor) {
            if (!actor.isSecondaryUseActive()) MachinePortsMenu.open(actor, pos);
            else if (MachinePorts.permitted(actor, actor.level(), pos)) actor.sendOverlayMessage(reading(actor.level(), pos));
        }
        return InteractionResult.SUCCESS;
    }
}
