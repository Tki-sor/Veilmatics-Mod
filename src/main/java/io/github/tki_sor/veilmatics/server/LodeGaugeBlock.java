package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A comparator reads the last full stroke of the gauge, not the geology of a
/// neighboring chunk. The optional catch is a one-shot, keyed to a surveyed
/// rear column. Only the mine ever debits a reserve.
public final class LodeGaugeBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    private static final EnumProperty<Catch> CATCH = EnumProperty.create("catch", Catch.class);
    private static final VoxelShape BODY = Shapes.or(box(2, 0, 3, 14, 3, 13), box(1, 3, 2, 15, 9, 14));
    private static final String ID = "status.veilmatics.lode_gauge.";
    private static final int INTERVAL = 20;

    private enum Catch implements StringRepresentable {
        OFF, NORTH, EAST, SOUTH, WEST;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        static Catch at(BlockState mine) { return valueOf(mine.getValue(PoweredMineBlock.FACING).name()); }

        boolean holds(BlockState mine) {
            return mine.getBlock() instanceof PoweredMineBlock && !mine.getValue(PoweredMineBlock.REAR_BORE)
                    && this == at(mine);
        }
    }

    public LodeGaugeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(CATCH, Catch.OFF).setValue(POWER, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CATCH, POWER);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace().getOpposite();
        var mount = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().relative(face));
        return defaultBlockState().setValue(FACING, mount != null && mount.getBlock() instanceof PoweredMineBlock
                ? face : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return defaultBlockState().setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return defaultBlockState().setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide() && !old.is(this)) level.scheduleTick(pos, this, 1);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != state.getValue(FACING) || state.getValue(CATCH).holds(neighbor)) return state;
        return state.setValue(CATCH, Catch.OFF);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(POWER) != 0) ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(POWER);
    }

    /// Round upward: the very last piece of rich ore still holds the line high.
    private static int strength(DeepLodeReserves.Observation sample) {
        return strength(sample.remaining(), sample.lode().initialUnits());
    }

    public static int strength(int remaining, int total) {
        return total == 0 ? 0 : Math.ceilDiv(15 * remaining, total);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var head = pos.relative(state.getValue(FACING));
        var mine = PowerCableBlock.loaded(level, head);
        if (mine != null && ComparatorOutput.canNotify(level, pos)) sample(level, pos, state, head, mine);
        if (level.getBlockState(pos).is(this)) level.scheduleTick(pos, this, INTERVAL);
    }

    private void sample(ServerLevel level, BlockPos pos, BlockState state, BlockPos head, BlockState mine) {
        Catch pin = state.getValue(CATCH);
        int power = 0;
        if (mine.getBlock() instanceof PoweredMineBlock drill) {
            var reading = PoweredMineBlock.mountedReading(level, head, mine);
            if (reading == null) return;
            power = strength(reading);
            if (pin.holds(mine) && power == 0 && reading.lode().present()
                    && level.isAreaLoaded(pos, 2) && !level.hasNeighborSignal(pos)) {
                var fresh = drill.engageRear(level, head, mine, reading.lode().material());
                if (fresh != null) {
                    pin = Catch.OFF;
                    power = strength(fresh);
                }
            }
        }
        if (!pin.holds(mine)) pin = Catch.OFF;
        if (level.getBlockState(pos) != state) return;
        var next = state.setValue(POWER, power).setValue(CATCH, pin);
        if (state != next && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && power != state.getValue(POWER)) level.updateNeighbourForOutputSignal(pos, this);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.is(ContentRegistry.GEOLOGIC_SAMPLER.get())) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (!PoweredMineBlock.canOperate(server, pos, player) || !player.isAlive()
                    || player.isSecondaryUseActive() || player.getMainHandItem() != stack
                    || PowerCableBlock.loaded(server, pos) != state) return InteractionResult.FAIL;
            player.sendOverlayMessage(latch(server, pos, state, player, stack));
        }
        return InteractionResult.SUCCESS;
    }

    private Component latch(ServerLevel level, BlockPos pos, BlockState state, Player player, ItemStack sampler) {
        Catch pin = Catch.OFF;
        if (state.getValue(CATCH) == Catch.OFF) {
            var head = pos.relative(state.getValue(FACING));
            var mine = PowerCableBlock.loaded(level, head);
            if (mine == null || !(mine.getBlock() instanceof PoweredMineBlock)) return say("mount");
            if (mine.getValue(PoweredMineBlock.REAR_BORE)) return say("rear");
            var rear = head.relative(mine.getValue(PoweredMineBlock.FACING).getOpposite());
            if (!PoweredMineBlock.canOperate(level, head, player) || !PoweredMineBlock.canOperate(level, rear, player))
                return say("reach");
            var note = SurveyNotes.rearNote(sampler, level, rear);
            var fault = PoweredMineBlock.certifyRear(level, head, rear, sampler, note);
            if (fault != null) return fault;
            var main = PoweredMineBlock.mountedReading(level, head, mine);
            if (main == null) return say("inspect");
            if (note == null || note.material() != main.lode().material()) return say("mismatch");
            if (level.getBlockState(head) != mine) return say("mount");
            pin = Catch.at(mine);
        }
        if (level.getBlockState(pos) != state || player.getMainHandItem() != sampler
                || !level.setBlock(pos, state.setValue(CATCH, pin), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return say("mount");
        return say(pin == Catch.OFF ? "off" : "armed");
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    private static Component say(String suffix) { return Component.translatable(ID + suffix); }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var head = pos.relative(state.getValue(FACING));
        var mine = PowerCableBlock.loaded(level, head);
        if (mine == null || !(mine.getBlock() instanceof PoweredMineBlock)) return say("mount");
        var sample = PoweredMineBlock.mountedReading(level, head, mine);
        if (sample == null) return say("inspect");
        if (!sample.lode().present()) return say("barren");
        boolean linked = state.getValue(CATCH).holds(mine);
        if (linked && sample.remaining() == 0) {
            if (!level.isAreaLoaded(pos, 2) || !level.isAreaLoaded(head, 2)) return say("inspect");
            if (level.hasNeighborSignal(pos)) return say("lock");
            if (level.hasNeighborSignal(head)) return say("parked");
            var rear = PoweredMineBlock.mountedReading(level, head, mine.setValue(PoweredMineBlock.REAR_BORE, true));
            if (rear == null) return say("inspect");
            if (rear.lode().material() != sample.lode().material()) return say("mismatch");
            if (rear.remaining() == 0) return say("empty");
            return say("pending");
        }
        var mode = linked ? "auto"
                : mine.getValue(PoweredMineBlock.REAR_BORE) ? "back" : "front";
        return Component.translatable(ID + mode, Component.translatable("deposit.veilmatics." + sample.lode().material().id()),
                sample.remaining(), sample.lode().initialUnits(), strength(sample));
    }
}
