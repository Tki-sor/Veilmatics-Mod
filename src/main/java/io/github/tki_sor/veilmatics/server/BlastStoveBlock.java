package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A stove belongs to precisely one course, even when the next furnace is two
/// blocks away. The vertical seams join visually but never share that ownership.
public class BlastStoveBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty HEAD = BooleanProperty.create("hood");
    public static final BooleanProperty FOOT = BooleanProperty.create("heel");
    private static final Direction[] RADIAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final VoxelShape[] SHAPES = {
            box(1, 0, 3, 15, 16, 16), box(0, 0, 1, 13, 16, 15),
            box(1, 0, 0, 15, 16, 13), box(3, 0, 1, 16, 16, 15)
    };

    private final boolean winding;

    public BlastStoveBlock(Properties properties) { this(properties, false); }

    public static final class Jacket extends BlastStoveBlock implements PowerInlet {
        public Jacket(Properties properties) { super(properties, true); }

        static void refreshCoolant(ServerLevel level, BlockPos base, Direction face) {
            if (!face.getAxis().isHorizontal()) return;
            for (int n = 1; n <= io.github.tki_sor.veilmatics.simulation.HotBlast.MAX; n++) {
                var course = base.above(n);
                var wall = PowerCableBlock.loaded(level,course);
                if (wall == null || !(wall.getBlock() instanceof BlastSectionBlock)) break;
                var at = course.relative(face);
                var jacket = PowerCableBlock.loaded(level,at);
                if (jacket == null || !(jacket.getBlock() instanceof Jacket) || jacket.getValue(FACING) != face) continue;
                FluidPipeBlock.refreshMachinePorts(level,at,jacket);
                LoomContact.refresh(level,at);
            }
        }

        /// A cooling jacket uses the furnace's existing tank on its configured inlet side.
        static @Nullable BlockPos coolant(ServerLevel level, BlockPos pos, Direction face) {
            var shell = PowerCableBlock.loaded(level,pos);
            if (shell == null || !(shell.getBlock() instanceof Jacket) || shell.getValue(FACING) != face) return null;
            var course = pos.relative(face.getOpposite());
            var wall = PowerCableBlock.loaded(level,course);
            if (wall == null || !(wall.getBlock() instanceof BlastSectionBlock)) return null;
            var base = BlastSectionBlock.foot(level,course);
            if (base == null) return null;
            return MachinePorts.resolve(level,base,level.getBlockState(base)).side(MachinePorts.Role.WATER) == face ? base : null;
        }

        @Override public boolean acceptsPower(BlockState state, Direction face) {
            return face == state.getValue(FACING);
        }
    }

    private BlastStoveBlock(Properties properties, boolean winding) {
        super(properties);
        this.winding = winding;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HEAD, true).setValue(FOOT, true));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HEAD, FOOT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[(state.getValue(FACING).get2DDataValue() + 2) & 3];
    }

    public static Direction radial(int bit) { return RADIAL[bit & 3]; }

    boolean joined(@Nullable BlockState state, Direction side) {
        return state != null && state.is(this) && state.getValue(FACING) == side;
    }

    /// The caller has measured the column. A missing neighbouring chunk is not
    /// an empty wing: skip the heat instead of covertly shrinking its batch.
    static int banks(Level level, BlockPos base, int height) {
        int both = mounts(level, base, height);
        return both < 0 ? -1 : both & 0xfff;
    }

    static int mounts(Level level, BlockPos base, int height) {
        int mask = 0;
        for (int bit = 0; bit < height * 4; bit++) {
            var side = radial(bit);
            var state = PowerCableBlock.loaded(level, base.above(1 + bit / 4).relative(side));
            if (state == null) return -1;
            if (state.getBlock() instanceof BlastStoveBlock bank && bank.joined(state, side))
                mask |= 1 << (bit + (bank.winding ? 12 : 0));
        }
        return mask;
    }

    @FunctionalInterface
    private interface Tap { boolean visit(BlockPos pos, BlockState state, Direction face); }

    private static void atJackets(ServerLevel level, BlockPos base, BlockState body, int mask, Tap test) {
        while (mask != 0 && level.getBlockState(base) == body) {
            int bit = Integer.numberOfTrailingZeros(mask);
            mask &= mask - 1;
            var face = radial(bit);
            var tap = base.above(1 + bit / 4).relative(face);
            var state = PowerCableBlock.loaded(level,tap);
            if (state == null || !(state.getBlock() instanceof Jacket) || state.getValue(FACING) != face) continue;
            var wire = PowerCableBlock.loaded(level,tap.relative(face));
            if (wire != null && (PowerCableBlock.isSource(wire) || PowerCableBlock.isConductor(wire) || Conduits.is(wire))
                    && test.visit(tap,state,face)) return;
        }
    }

    /// Read only the outward terminal of fitted windings; signal propagation
    /// itself is event-driven and does not run a new network search here.
    static boolean interlocked(ServerLevel level, BlockPos base, int mask) {
        while (mask != 0) {
            int bit = Integer.numberOfTrailingZeros(mask);
            mask &= mask - 1;
            var face = radial(bit);
            var jacket = base.above(1 + bit / 4).relative(face);
            if (SignalLanes.held(level,jacket,face)) return true;
        }
        return false;
    }

    static void drawAtJackets(ServerLevel level, BlockPos base, BlockState body, int mask, PowerDispatch bill) {
        atJackets(level,base,body,mask,(tap,state,face) -> {
            PowerCableBlock.drawAt(level,tap,state,face,base,bill);
            return bill.full();
        });
    }

    static PowerCableBlock.Reading inspect(ServerLevel level, BlockPos base, BlockState body, PowerCableBlock.Reading baseLine) {
        var column = BlastFoundryBlock.column(level,base,body);
        int equipment = column.ready() ? mounts(level,base,column.courses()) : 0;
        if (equipment <= 0 || equipment >>> 12 == 0) return baseLine;
        var result = new PowerCableBlock.Reading[]{baseLine};
        atJackets(level,base,body,equipment >>> 12,(tap,state,face) -> {
            var line = PowerCableBlock.inspect(level,tap);
            if (line == null) return false;
            if (line.source() != null || result[0] == baseLine) result[0] = line;
            return line.source() != null;
        });
        return result[0];
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return preview(context.getLevel(), context.getClickedPos(), context.getClickedFace());
    }

    public @Nullable BlockState preview(Level level, BlockPos pos, Direction preference) {
        Direction side = preference.getAxis().isHorizontal() && course(level, pos, preference) ? preference : null;
        if (side == null) for (var face : RADIAL) {
            if (!course(level, pos, face)) continue;
            if (side != null) return null;
            side = face;
        }
        if (side == null) return null;
        return defaultBlockState().setValue(FACING, side)
                .setValue(HEAD, !joined(PowerCableBlock.loaded(level, pos.above()), side))
                .setValue(FOOT, !joined(PowerCableBlock.loaded(level, pos.below()), side));
    }

    private static boolean course(Level level, BlockPos pos, Direction side) {
        var state = PowerCableBlock.loaded(level, pos.relative(side.getOpposite()));
        return state != null && state.getBlock() instanceof BlastSectionBlock;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var back = state.getValue(FACING).getOpposite();
        return level.getBlockState(pos.relative(back)).getBlock() instanceof BlastSectionBlock;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
        var face = state.getValue(FACING);
        if (side == face.getOpposite() && !(other.getBlock() instanceof BlastSectionBlock))
            return Blocks.AIR.defaultBlockState();
        if (side == Direction.UP) return state.setValue(HEAD, !joined(other, face));
        if (side == Direction.DOWN) return state.setValue(FOOT, !joined(other, face));
        return state;
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var side = state.getValue(FACING);
        var target = pos.relative(side.getOpposite());
        var section = PowerCableBlock.loaded(level, target);
        if (section != null && section.getBlock() instanceof BlastSectionBlock part)
            return part.readStatus(level, target, section);
        return Component.translatable(BlastFoundryBlock.KEY + "missing");
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
