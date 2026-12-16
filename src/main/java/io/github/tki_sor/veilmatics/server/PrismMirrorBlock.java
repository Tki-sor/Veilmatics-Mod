package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// No block entity, no polling and no global network. Either lens can accept
/// the arriving wave. The last face touched is retained when fitting the next.
public class PrismMirrorBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Turn> FOLD = EnumProperty.create("fold", Turn.class);

    public enum Turn implements StringRepresentable {
        DOWN_NORTH(Direction.DOWN, Direction.NORTH),
        DOWN_SOUTH(Direction.DOWN, Direction.SOUTH),
        DOWN_WEST(Direction.DOWN, Direction.WEST),
        DOWN_EAST(Direction.DOWN, Direction.EAST),
        UP_NORTH(Direction.UP, Direction.NORTH),
        UP_SOUTH(Direction.UP, Direction.SOUTH),
        UP_WEST(Direction.UP, Direction.WEST),
        UP_EAST(Direction.UP, Direction.EAST),
        NORTH_DOWN(Direction.NORTH, Direction.DOWN),
        NORTH_UP(Direction.NORTH, Direction.UP),
        NORTH_WEST(Direction.NORTH, Direction.WEST),
        NORTH_EAST(Direction.NORTH, Direction.EAST),
        SOUTH_DOWN(Direction.SOUTH, Direction.DOWN),
        SOUTH_UP(Direction.SOUTH, Direction.UP),
        SOUTH_WEST(Direction.SOUTH, Direction.WEST),
        SOUTH_EAST(Direction.SOUTH, Direction.EAST),
        WEST_DOWN(Direction.WEST, Direction.DOWN),
        WEST_UP(Direction.WEST, Direction.UP),
        WEST_NORTH(Direction.WEST, Direction.NORTH),
        WEST_SOUTH(Direction.WEST, Direction.SOUTH),
        EAST_DOWN(Direction.EAST, Direction.DOWN),
        EAST_UP(Direction.EAST, Direction.UP),
        EAST_NORTH(Direction.EAST, Direction.NORTH),
        EAST_SOUTH(Direction.EAST, Direction.SOUTH);

        private static final Turn[] TURNS = values();
        private final Direction first;
        private final Direction last;
        private final VoxelShape shape;

        Turn(Direction first, Direction last) {
            this.first = first;
            this.last = last;
            this.shape = Shapes.or(box(3, 3, 3, 13, 13, 13), lens(first), lens(last));
        }

        private static VoxelShape lens(Direction face) {
            int x = face.getStepX(), y = face.getStepY(), z = face.getStepZ();
            return box(4 + 3 * x, 4 + 3 * y, 4 + 3 * z, 12 + 3 * x, 12 + 3 * y, 12 + 3 * z);
        }

        public Direction first() { return first; }
        public Direction last() { return last; }
        VoxelShape shape() { return shape; }
        Turn other() { return join(first, last.getOpposite()); }

        public @Nullable Direction exit(Direction port) {
            return port == first ? last : port == last ? first : null;
        }

        public Turn fit(Direction face) {
            if (face == last) return this;
            return join(face.getAxis() == last.getAxis() ? first : last, face);
        }

        public static Turn join(Direction a, Direction b) {
            for (var turn : TURNS) if (turn.first == a && turn.last == b) return turn;
            throw new IllegalArgumentException("A right-angle mirror needs two perpendicular sockets");
        }

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    /// A two-socket mirror has no movable shutter. Its indexed sibling has
    /// a physical third socket opposite the second; only one wing conducts.
    public static Turn active(BlockState state) {
        var pair = state.getValue(FOLD);
        return state.getBlock() instanceof PrismSelectorBlock
                && state.getValue(PrismSelectorBlock.SECOND) ? pair.other() : pair;
    }

    public PrismMirrorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FOLD, Turn.NORTH_EAST));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FOLD);
    }

    /// Snap only an unambiguous final corner. Three visible terminals,
    /// parallel sockets or a route out of range leave the manual bend alone.
    public static @Nullable Turn align(Level level, BlockPos gap) {
        Direction a = null, b = null;
        MoonPath first = null;
        for (Direction face : Direction.values()) {
            var path = MoonPath.follow(level, gap, face);
            if (!path.terminal()) continue;
            if (first == null) {
                first = path;
                a = face;
            } else {
                if (b != null || a.getAxis() == face.getAxis() || !first.joinable(path)) return null;
                b = face;
            }
        }
        if (first == null) return MoonLensBlock.fit(level, gap);
        return b == null ? null : Turn.join(a, b);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var turn = align(context.getLevel(), context.getClickedPos());
        if (turn != null) return defaultBlockState().setValue(FOLD, turn);
        var first = context.getClickedFace().getOpposite();
        var next = context.getHorizontalDirection();
        if (first.getAxis() == next.getAxis()) next = Direction.UP;
        return defaultBlockState().setValue(FOLD, Turn.join(first, next));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FOLD).shape;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        var turn = state.getValue(FOLD);
        return state.setValue(FOLD, Turn.join(rotation.rotate(turn.first()), rotation.rotate(turn.last())));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        var turn = state.getValue(FOLD);
        return state.setValue(FOLD, Turn.join(mirror.mirror(turn.first()), mirror.mirror(turn.last())));
    }

    static Component side(Direction face) {
        return Component.translatable("machine_ports.veilmatics.world." + face.getSerializedName());
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var turn = state.getValue(FOLD);
        var first = MoonPath.follow(level, pos, turn.first());
        var last = MoonPath.follow(level, pos, turn.last());
        if (!first.terminal() || !last.terminal())
            return Component.translatable("status.veilmatics.prism.mirror", side(turn.first()), side(turn.last()));
        if (!first.joinable(last)) return Component.translatable("status.veilmatics.prism.path.limit");
        if (first.linked() == last.linked()) return Component.translatable("status.veilmatics.prism.same_role");
        int length = first.flight().distance() + last.flight().distance();
        int turns = first.flight().turns() + last.flight().turns() + 1;
        return Component.translatable("status.veilmatics.prism.through",
                side(first.linked() ? turn.last() : turn.first()), side(first.linked() ? turn.first() : turn.last()),
                length, EngineeringUnits.duration(PrismFlight.travelTicks(length, turns) / 20.0));
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !held.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !pos.equals(hit.getBlockPos()))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (PowerCableBlock.loaded(server, pos) != state || !level.isAreaLoaded(pos, 2))
                return InteractionResult.FAIL;
            var calibration = player.isSecondaryUseActive() ? align(server, pos) : null;
            var fitted = state.setValue(FOLD, calibration != null ? calibration : state.getValue(FOLD).fit(hit.getDirection()));
            if (state != fitted && !level.setBlock(pos, fitted, UPDATE_ALL)) return InteractionResult.FAIL;
            player.sendOverlayMessage(readStatus(server, pos, fitted));
        }
        return InteractionResult.SUCCESS;
    }
}
