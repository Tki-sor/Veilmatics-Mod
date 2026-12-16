package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Each coloured spindle holds a pattern, never an ItemStack. A single
/// original can also be fitted to both spindles to time a delayed echo.
public final class TapeSplicerBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final IntegerProperty SPOOLS = IntegerProperty.create("spools", 0, 3);
    private static final VoxelShape CASE = Shapes.or(box(.5,0,1,15.5,5,15),
            box(1,5,1.5,15,8,9), box(1,5,10,15,9,12));

    public TapeSplicerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SPOOLS, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SPOOLS);
    }

    @Override public TapeSplicerEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TapeSplicerEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASE;
    }

    public static Component word(String key, Object... args) {
        return Component.translatable("splice.veilmatics." + key, args);
    }

    public static Component glance(BlockState state) { return word("state." + state.getValue(SPOOLS)); }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TapeSplicerEntity desk)) return glance(state);
        return desk.empty() ? word("mount") : word("ready", desk.a().blank() ? "–" : desk.a().changes(),
                desk.b().blank() ? "–" : desk.b().changes());
    }

    @Override protected InteractionResult useItemOn(ItemStack item, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!item.is(ContentRegistry.TRACE_ROLL.get()) && !PaperCopy.plain(item))
            return super.useItemOn(item, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof TapeSplicerEntity desk)) return InteractionResult.FAIL;
        var held = actor.getItemInHand(hand);
        if (held.isEmpty() || !ItemStack.isSameItemSameComponents(held, item)) return InteractionResult.FAIL;
        if (PaperCopy.plain(held)) return edit(actor, desk);
        var chart = TraceRollItem.read(held);
        if (chart.blank()) {
            actor.sendOverlayMessage(Component.translatable("chart.veilmatics.blank"));
            return InteractionResult.SUCCESS;
        }
        boolean right = right(pos, hit);
        if ((right ? desk.b() : desk.a()).equals(chart)) return edit(actor, desk);
        desk.scan(right, chart);
        sound(server, pos, right);
        actor.sendOverlayMessage(word("scanned", word(right ? "b" : "a"), chart.changes()));
        return InteractionResult.SUCCESS;
    }

    private static boolean right(BlockPos pos, BlockHitResult hit) {
        return hit.getLocation().x - pos.getX() >= .5;
    }

    private static void sound(ServerLevel level, BlockPos pos, boolean right) {
        level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS,
                .52f, right ? 1.08f : 1.32f);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof TapeSplicerEntity desk)) return InteractionResult.FAIL;
        if (!actor.isSecondaryUseActive()) return edit(actor, desk);
        boolean right = right(pos, hit);
        desk.scan(right, TraceRoll.BLANK);
        sound(server, pos, right);
        actor.sendOverlayMessage(word("clear", word(right ? "b" : "a")));
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult edit(ServerPlayer actor, TapeSplicerEntity unit) {
        if (unit.empty()) actor.sendOverlayMessage(word("mount"));
        else if (!SpliceMenu.open(actor, unit)) return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }
}
