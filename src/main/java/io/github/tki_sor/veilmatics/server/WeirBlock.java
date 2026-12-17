package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import io.github.tki_sor.veilmatics.simulation.WeirBalance;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A gravity-fed priority divider. Fill each primary machine to its working
/// mark, let the second line have the next draw, then top off the first.
/// A meter observes a real draw and the separate receipts, never the plan.
public final class WeirBlock extends Block implements EnergyBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty MARK = IntegerProperty.create("mark", 0, WeirBalance.LAST);
    private static final Map<Direction,VoxelShape> SHAPE = Shapes.rotateHorizontal(Shapes.or(
            box(0,1,2,16,6,14), box(1,0,2,4,1,14), box(12,0,2,15,1,14),
            box(0,6,5,16,10,13), box(5,6,3,11,16,13), box(2,6,10,14,12,14)));

    public WeirBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(MARK, 1));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING, MARK);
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
    @Override public Flume newBlockEntity(BlockPos pos, BlockState state) { return new Flume(pos, state); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this))
            server.scheduleTick(pos, this, HeadDrop.TICKS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }

    public enum Stage {
        IDLE, OFF, TANK, EMPTY, CROSS, RETURN, RANGE, OUTLET, FULL, LOW, PRIME, OVER, BOTH, TOP;
        private static final Stage[] STAGES = values();
        private final String key = "status.veilmatics.spill_weir." + name().toLowerCase(Locale.ROOT);
        public static Stage decode(int id) { return id>=0 && id<STAGES.length ? STAGES[id] : IDLE; }
        public Component label() { return Component.translatable(key); }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean flowing = false;
        if (TransportBlockEntity.present(level, pos) instanceof Flume weir) {
            var stage = balance(level, pos, state, weir);
            flowing = switch (stage) { case OVER, PRIME, BOTH, TOP -> true; default -> false; };
            if (!flowing) weir.set(stage, 0, 0, level.getGameTime());
        }
        if (level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, flowing ? HeadDrop.TICKS : 2 * HeadDrop.TICKS);
    }

    private Stage balance(ServerLevel level, BlockPos pos, BlockState state, Flume weir) {
        if (level.hasNeighborSignal(pos)) return Stage.OFF;
        var ports = MachinePorts.resolve(level, pos, state);
        Direction inlet = ports.side(Role.WATER), blue = ports.side(Role.PRODUCT), amber = ports.side(Role.BYPRODUCT);
        if (inlet == blue || inlet == amber) return Stage.CROSS;
        var pair = blue == amber ? LoomHydraulics.pair(level, pos.relative(blue), blue.getOpposite(), false) : null;
        if (blue == amber && pair == null) return Stage.CROSS;
        var lift = FluidLine.gravity(level,pos.relative(inlet),inlet.getOpposite());
        if (lift == null) return Stage.TANK;
        if (lift.closed()) return Stage.OFF;
        var seat = lift.seat();
        var source = lift.line();
        var tank = ProcessBuffer.get(level,seat,false);
        if (tank == null || source.available() == 0) return Stage.EMPTY;
        var main = FluidLine.fromPump(level,pos.relative(blue),blue.getOpposite(),pair == null ? 0 : pair.first());
        var spill = FluidLine.fromPump(level,pos.relative(amber),amber.getOpposite(),pair == null ? 0 : pair.second());
        if (main.exhausted() || spill.exhausted()) return Stage.RANGE;
        if (main.hasReserve() || spill.hasReserve()) return Stage.RETURN;
        if (main.sharesCircuit(spill)) return Stage.CROSS;
        if (main.machines() == 0 && spill.machines() == 0) return Stage.OUTLET;
        if (main.room() == 0 && spill.room() == 0) return Stage.FULL;
        int height = 16 * seat.getY();
        int mark = WeirBalance.setting(state.getValue(MARK));
        var split = WeirBalance.split(tank.stock(level), source.available(),
                new WeirBalance.Outlet(main.room(), height - main.crest16(pos)),
                new WeirBalance.Outlet(spill.room(), height - spill.crest16(pos)), main.deficit(mark));
        if (split.total() == 0) return Stage.LOW;
        if (!source.divide(main, spill, split, mark)) return Stage.IDLE;
        var stage = split.main() == 0 ? Stage.OVER : split.spill() > 0 ? Stage.BOTH
                : split.priming() ? Stage.PRIME : Stage.TOP;
        weir.set(stage, split.main(), split.spill(), level.getGameTime());
        return stage;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer worker) {
            if (!player.isSecondaryUseActive()) MachinePortsMenu.open(worker, pos);
            else if (MachinePorts.permitted(worker, worker.level(), pos)) {
                var next = state.cycle(MARK);
                if (worker.level().setBlockAndUpdate(pos,next)) worker.sendOverlayMessage(setting(next));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static Component setting(BlockState state) {
        return Component.translatable("status.veilmatics.spill_weir.mark",
                EngineeringUnits.volume(WeirBalance.setting(state.getValue(MARK))));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level,pos) instanceof Flume weir)) return setting(state);
        long now = level.getGameTime();
        return Component.translatable("status.veilmatics.spill_weir.read",
                weir.stage.label(), setting(state), EngineeringUnits.flow(2 * weir.main(now)), EngineeringUnits.flow(2 * weir.spill(now)));
    }

    /// Uses the shared, non-ticking hydraulic mount. No water or work is
    /// held between strokes. Motion is an expiring receipt, never saved.
    public static final class Flume extends EnergyBuffer {
        private Stage stage = Stage.IDLE;
        private int main, spill, clientPins = -1;
        private long last;

        private Flume(BlockPos pos, BlockState state) { super(pos, state); }

        private void set(Stage next, int first, int second, long tick) {
            if (first == 0 && second == 0 && stage == next && main == 0 && spill == 0) return;
            stage = next;
            main = first;
            spill = second;
            last = tick;
            if (level instanceof ServerLevel server && !isRemoved()) {
                var state = getBlockState();
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        }

        public int pins() {
            if (level instanceof ServerLevel server) {
                var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
                return ports.side(Role.WATER).get3DDataValue()
                        | ports.side(Role.PRODUCT).get3DDataValue() << 3
                        | ports.side(Role.BYPRODUCT).get3DDataValue() << 6;
            }
            if (clientPins >= 0) return clientPins;
            var facing = getBlockState().getValue(FACING);
            return Direction.UP.get3DDataValue() | facing.getClockWise().get3DDataValue() << 3
                    | facing.getCounterClockWise().get3DDataValue() << 6;
        }

        public Stage stage() { return stage; }
        public int main(long now) { return now>=last && now<last+HeadDrop.TICKS ? main : 0; }
        public int spill(long now) { return now>=last && now<last+HeadDrop.TICKS ? spill : 0; }
        public float phase(long now, float partial) { return Math.clamp((now-last+partial)/HeadDrop.TICKS,0f,1f); }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            clientPins = input.getIntOr("weir_pins",-1);
            stage = Stage.decode(input.getIntOr("weir_stage",0));
            main = Math.clamp(input.getIntOr("main_mb",0),0,HeadDrop.STROKE_MB);
            spill = Math.clamp(input.getIntOr("spill_mb",0),0,HeadDrop.STROKE_MB);
            last = input.getLongOr("weir_time",0);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
            var tag = new CompoundTag();
            tag.putShort("weir_pins",(short)pins());
            tag.putByte("weir_stage",(byte)stage.ordinal());
            if (main+spill>0) {
                tag.putShort("main_mb",(short)main);
                tag.putShort("spill_mb",(short)spill);
                tag.putLong("weir_time",last);
            }
            return tag;
        }
    }
}
