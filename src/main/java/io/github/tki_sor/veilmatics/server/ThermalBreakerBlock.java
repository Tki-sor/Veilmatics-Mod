package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ThermalStrip;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Unlike a governor this device never clips a start. It opens after real
/// energy has crossed the contacts; transient demand and surveys do not
/// heat it. Cooling uses elapsed game time, not a permanently active ticker.
public final class ThermalBreakerBlock extends RotatedPillarBlock
        implements EnergyBuffer.Host, PowerProbeItem.LocalReadout {
    public static final BooleanProperty OPEN = PowerDisconnectBlock.OPEN;
    public static final BooleanProperty RETRY = BooleanProperty.create("retry");
    public static final IntegerProperty SETTING = IntegerProperty.create("rating", 0, ThermalStrip.LAST);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, ThermalStrip.BANDS);
    private static final String KEY = "status.veilmatics.thermal_breaker.";
    private static final Map<Direction.Axis, VoxelShape> BODY = Shapes.rotateAllAxis(Shapes.or(
            box(2, 2, 2, 14, 10, 14), box(6, 6, 0, 10, 10, 16), box(3, 10, 3, 13, 12, 13)));
    private static final Map<Direction.Axis, VoxelShape> TRIPPED = Shapes.rotateAllAxis(Shapes.or(
            box(2, 2, 2, 14, 10, 14), box(6, 6, 0, 10, 10, 16), box(3, 10, 3, 13, 12, 13),
            box(5, 12, 5, 11, 16, 11)));

    public ThermalBreakerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(RETRY, false)
                .setValue(SETTING, 1).setValue(HEAT, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OPEN, RETRY, SETTING, HEAT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(OPEN) ? TRIPPED : BODY).get(state.getValue(AXIS));
    }

    @Override public EnergyBuffer newBlockEntity(BlockPos pos, BlockState state) { return new Spring(pos, state); }

    private static int warning(BlockState state) {
        return state.getValue(OPEN) ? 15 : state.getValue(HEAT) * 3;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return warning(state);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (warning(state) != 0) ComparatorOutput.update(level, pos, this);
    }

    static void paid(ServerLevel level, BlockPos pos, int joules) {
        if (joules > 0 && TransportBlockEntity.present(level, pos) instanceof Spring spring)
            spring.change(level, joules, false, false);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof Spring spring)
            spring.change(level, 0, false, false);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int notch = state.getValue(SETTING);
        int heat = TransportBlockEntity.present(level, pos) instanceof Spring spring
                ? spring.heat(level.getGameTime(), notch) : 0;
        boolean auto = state.getValue(RETRY);
        int ticks = ThermalStrip.untilReset(heat, notch);
        var limit = EngineeringUnits.power(ThermalStrip.limitW(notch));
        if (state.getValue(OPEN)) return ticks > 0
                ? Component.translatable(KEY + (auto ? "wait" : "hot"), limit, EngineeringUnits.duration(Electrical.seconds(ticks)))
                : Component.translatable(KEY + "ready", limit);
        return Component.translatable(KEY + "live", limit, Component.translatable(KEY + (auto ? "auto" : "manual")),
                EngineeringUnits.power(PowerCircuit.actualW(level, pos)));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state
                    || !(TransportBlockEntity.present(server, pos) instanceof Spring spring))
                return InteractionResult.FAIL;
            spring.change(server, 0, true, player.isSecondaryUseActive());
            var current = PowerCableBlock.loaded(server, pos);
            if (current != null && current.is(this)) player.sendOverlayMessage(readStatus(server, pos, current));
        }
        return InteractionResult.SUCCESS;
    }

    /// State carries only the visible contacts. The spring remembers when the
    /// last paid slice landed; while cold a branch incurs no cooling ticks.
    private static final class Spring extends EnergyBuffer {
        private int heldJ;
        private long measuredAt;

        Spring(BlockPos pos, BlockState state) { super(pos, state); }

        int heat(long now, int notch) { return ThermalStrip.heat(heldJ, measuredAt, now, notch); }

        void change(ServerLevel level, int paid, boolean handle, boolean toggle) {
            var before = getBlockState();
            if (isRemoved() || PowerCableBlock.loaded(level, worldPosition) != before) return;
            long now = level.getGameTime();
            int heat = ThermalStrip.paid(heat(now, before.getValue(SETTING)), paid);
            boolean open = before.getValue(OPEN);
            var next = before;
            if (toggle) next = next.cycle(RETRY);
            else if (handle && !open) next = next.cycle(SETTING);
            if (paid != 0 || next.getValue(SETTING).intValue() != before.getValue(SETTING).intValue()) {
                heldJ = heat;
                measuredAt = now;
                setChanged();
            }
            boolean trip = ThermalStrip.latched(heat, open, next.getValue(RETRY), handle && !toggle);
            next = next.setValue(OPEN, trip).setValue(HEAT, ThermalStrip.bands(heat));
            if (next != before && level.setBlock(worldPosition, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                if (trip != open || handle)
                    level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS,
                            trip != open ? .74F : .35F, trip != open ? (trip ? .5F : .93F) : .72F);
                if (warning(before) != warning(next)) ComparatorOutput.update(level, worldPosition, next.getBlock());
            }
            if (heat > ThermalStrip.IN_RUSH && !level.getBlockTicks().hasScheduledTick(worldPosition, next.getBlock())) {
                int cooling = ThermalStrip.untilReset(heat, next.getValue(SETTING));
                level.scheduleTick(worldPosition, next.getBlock(), Math.min(PowerWindow.TICKS, cooling));
            }
        }

        @Override public void onLoad() {
            super.onLoad();
            if ((heldJ > ThermalStrip.IN_RUSH || warning(getBlockState()) != 0) && getLevel() instanceof ServerLevel server)
                server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }

        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (heldJ > 0) {
                output.putInt("strip_j", heldJ);
                output.putLong("strip_t", measuredAt);
            }
        }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            heldJ = Math.clamp(input.getIntOr("strip_j", 0), 0, ThermalStrip.OPEN_J);
            measuredAt = Math.max(0, input.getLongOr("strip_t", 0));
        }
    }
}
