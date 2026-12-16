package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Four passive contacts fixed to the compass. The chart is not a redstone
/// output: attaching it to one relay cannot inadvertently energize the others.
public final class ChartRecorderBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final int IDLE = 0, INKING = 1, DONE = 2, CUT = 3;
    public static final IntegerProperty MODE = IntegerProperty.create("mode", 0, 3);
    private static final String[] STATES = {"ready", "running", "done", "cut"};
    private static final VoxelShape CASE = Shapes.or(box(1, 0, 1, 15, 7, 15),
            box(1.5, 7, 2, 14.5, 9.5, 14), box(0, 1, 6, 16, 5, 10), box(6, 1, 0, 10, 5, 16));

    public ChartRecorderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(MODE, IDLE));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MODE);
    }

    @Override public ChartRecorderEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ChartRecorderEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASE;
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side.getAxis().isHorizontal();
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        if (state.getValue(MODE) == INKING && level instanceof ServerLevel server
                && TransportBlockEntity.present(server, pos) instanceof ChartRecorderEntity unit) unit.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof ChartRecorderEntity unit) unit.poll(level);
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("chart.veilmatics." + key, args);
    }

    public static Component glance(BlockState state) { return word(STATES[state.getValue(MODE)]); }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof ChartRecorderEntity unit) || unit.blank())
            return glance(state);
        return word("read", glance(state), EngineeringUnits.duration(Electrical.seconds(unit.elapsed(level.getGameTime()))),
                unit.changes());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof ChartRecorderEntity unit))
            return InteractionResult.FAIL;
        if (unit.blank() || !unit.running() && actor.isSecondaryUseActive()) {
            if (!unit.start(server)) {
                actor.sendOverlayMessage(word("absent"));
                return InteractionResult.FAIL;
            }
            actor.sendOverlayMessage(word("started"));
        } else if (!TraceMenu.open(actor, unit.stop(server))) return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        boolean roll = held.is(ContentRegistry.TRACE_ROLL.get());
        if (!roll && !PaperCopy.plain(held)) return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof ChartRecorderEntity unit))
            return InteractionResult.FAIL;
        var actual = actor.getItemInHand(hand);
        if (actual.isEmpty() || !ItemStack.isSameItemSameComponents(held, actual)) return InteractionResult.FAIL;
        if (roll && !TraceRollItem.read(actual).blank())
            return TraceMenu.open(actor, TraceRollItem.read(actual)) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        if (unit.blank()) {
            actor.sendOverlayMessage(word("unused"));
            return InteractionResult.SUCCESS;
        }
        unit.sample(server);
        TraceRoll sheet = unit.copy(server.getGameTime());
        var result = TraceRollItem.print(sheet);
        if (roll) {
            if (!actual.getComponentsPatch().isEmpty()) return InteractionResult.FAIL;
            actor.setItemInHand(hand, result);
        } else if (!PaperCopy.issue(actor, hand, result)) {
            actor.sendOverlayMessage(Component.translatable("cam_drum.veilmatics.no_room"));
            return InteractionResult.FAIL;
        }
        server.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, .68f, .91f);
        actor.sendOverlayMessage(word("copied", sheet.changes()));
        return InteractionResult.SUCCESS;
    }
}
