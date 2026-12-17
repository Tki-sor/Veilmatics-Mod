package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// Rails turn and branch in three dimensions. Only a pickup has a jaw
/// underneath it. Crossing the top of a store is not permission to empty it.
public class KitTrussBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    static final Direction[] SIDES = Direction.values();
    static final PlantShape SHAPE = new PlantShape(20, 8,
            s -> s.getBlock() instanceof AssemblyGantryBlock,
            s -> s.getBlock() instanceof KitTrussBlock, KitTrussBlock::join);
    private final boolean pickup;

    public KitTrussBlock(Properties properties, boolean pickup) {
        super(5, properties);
        this.pickup = pickup;
        var state = defaultBlockState();
        for (var side : SIDES) state = state.setValue(PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    static boolean pickup(BlockState state) {
        return docks(state) && !(state.getBlock() instanceof AssemblyOutfeedBlock);
    }

    static boolean docks(BlockState state) {
        return state.getBlock() instanceof KitTrussBlock beam && beam.pickup;
    }

    private static boolean port(BlockState state, Direction side) {
        if (state.getBlock() instanceof AssemblyGantryBlock) return side != Direction.DOWN;
        return state.getBlock() instanceof KitTrussBlock beam && (!beam.pickup || side != Direction.DOWN);
    }

    static boolean join(BlockState from, Direction face, BlockState to) {
        return (from.getBlock() instanceof KitTrussBlock || to.getBlock() instanceof KitTrussBlock)
                && port(from, face) && port(to, face.getOpposite());
    }

    static BlockState socket(BlockState state, Direction side, @Nullable BlockState other) {
        if (side == Direction.DOWN && state.getBlock() instanceof AssemblyGantryBlock) return state;
        boolean chute = side==Direction.DOWN && state.getBlock() instanceof AssemblyOutfeedBlock && BeltCrown.goodBed(other);
        if (side==Direction.DOWN && state.getBlock() instanceof AssemblyOutfeedBlock) state=state.setValue(AssemblyOutfeedBlock.BELT,chute);
        boolean connected = other != null && (side == Direction.DOWN && docks(state)
                ? chute || WorksCrateBlock.accepts(other) || other.getBlock() instanceof PalletRackBlock
                : join(state, side, other));
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), connected);
    }

    public static BlockState frame(Level level, BlockPos pos, BlockState state) {
        for (var side : SIDES) state = socket(state, side, PowerCableBlock.loaded(level, pos.relative(side)));
        return state;
    }

    static BlockState turn(BlockState state, Rotation rotation) {
        var rotated = state;
        for (var side : Direction.Plane.HORIZONTAL)
            rotated = rotated.setValue(PROPERTY_BY_DIRECTION.get(rotation.rotate(side)),
                    state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return rotated;
    }

    static BlockState flip(BlockState state, Mirror mirror) {
        var reflected = state;
        for (var side : Direction.Plane.HORIZONTAL)
            reflected = reflected.setValue(PROPERTY_BY_DIRECTION.get(mirror.mirror(side)),
                    state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return reflected;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return turn(state, rotation); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return flip(state, mirror); }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var pos = context.getClickedPos();
        return BeltLayout.inHoistWay(context.getLevel(), pos) ? null : frame(context.getLevel(), pos, defaultBlockState());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return socket(state, side, neighbor);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (old.is(this)) return;
        SHAPE.changed(level, pos);
        // Templates and /setblock can supply a raw default state rather than
        // a placement context. Let all the surrounding pieces settle first.
        if (level instanceof ServerLevel && frame(level, pos, state) != state) level.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var joined = frame(level, pos, state);
        if (joined != state) level.setBlock(pos, joined, Block.UPDATE_CLIENTS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        SHAPE.changed(level, pos);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return KitReach.describe(level, SHAPE.read(level, pos));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player) || player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer)
            viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
