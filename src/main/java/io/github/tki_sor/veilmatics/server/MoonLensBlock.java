package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// One wheel over the vessel looks sideways. Its opposite in the yard
/// tips moonlight down that sightline. These are optics, not reservoirs.
public final class MoonLensBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final String STATUS = "status.veilmatics.moon_lens.";
    private static final int LIM = 16, PASS = 81;
    private static final int BLIND = -1, OBSTACLE = -2, REVERSE = -3, TWINS = -4, OFFLINE = -5,
            SHADED = -6, BUSY = -7, WRONG_SKY = -8;
    private static final VoxelShape SHAPE = Shapes.or(
            box(2,0,2,14,4,14), box(1,4,1,15,10,15), box(3,10,3,13,14,13));

    public MoonLensBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public Eye newBlockEntity(BlockPos pos, BlockState state) { return new Eye(pos, state); }

    /// No ticker. The yard eye interlocks both beams for exactly one exposure,
    /// even if the redstone edge lands between two staggered vessel ticks.
    public static final class Eye extends BlockEntity {
        private long last = Long.MIN_VALUE;
        private int distance;
        private @Nullable Direction beam;

        public Eye(BlockPos pos, BlockState state) {
            super(ContentRegistry.MOON_EYE.get(), pos, state);
        }

        boolean used(long now) {
            return last != Long.MIN_VALUE && now >= last && now - last < MoonCycle.STEP;
        }

        private void blink(long now, Direction beam, int distance) {
            this.last = now;
            nextCheck = now;
            this.distance = distance;
            this.beam = beam;
        }

        private long nextCheck;
        private @Nullable Direction aim;
        private @Nullable BlockState viewed;
        private boolean down;

        public Direction renderSide(Level level, boolean receiving) {
            var state = getBlockState();
            long now = level.getGameTime();
            if (aim == null || viewed != state || now >= nextCheck || receiving != down) {
                aim = side(level, getBlockPos(), state, receiving);
                nextCheck = now + 4;
                down = receiving;
                viewed = state;
            }
            return aim;
        }

        public int distance() { return distance; }
        public @Nullable Direction beam() { return beam; }

        public float age(long now, float fraction) {
            return used(now) ? (now - last + fraction) / MoonCycle.STEP : 1;
        }
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING);
    }

    private static boolean window(BlockState state) {
        return state.isAir() || state.getFluidState().isEmpty() && (state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE)
                || state.getBlock() instanceof StainedGlassBlock || state.getBlock() instanceof StainedGlassPaneBlock);
    }

    public static boolean receiver(Level level, BlockPos pos) {
        var base = PowerCableBlock.loaded(level, pos.below());
        return base != null && base.getBlock() instanceof MoonInfuserBlock;
    }

    /// The observer looks out from the etched moon above the infuser. A
    /// powered collector opens its rear shutter instead of its front shutter.
    public static Direction side(Level level, BlockPos pos, BlockState state, boolean receiver) {
        Direction front = state.getValue(FACING);
        return !receiver && level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS) && level.hasNeighborSignal(pos)
                ? front.getOpposite() : front;
    }

    /// Return the first opposite lens in front of us. A solid wall, a second
    /// inlet or an unloaded column stops the ray; it never jumps to a farther one.
    private static int sight(Level level, BlockPos from, Direction face, boolean receiving) {
        var at = from.mutable();
        for (int distance = 1; distance <= LIM; distance++) {
            at.move(face);
            var next = PowerCableBlock.loaded(level, at);
            if (next == null || !level.getWorldBorder().isWithinBounds(at)) return OFFLINE;
            if (window(next)) continue;
            if (!(next.getBlock() instanceof MoonLensBlock)) return OBSTACLE;
            boolean end = receiver(level, at);
            if (receiving == end) return TWINS;
            if (!end && !level.isAreaLoaded(at, PowerDisconnectBlock.SIGNAL_RADIUS)) return OFFLINE;
            if (side(level, at, next, end) != face.getOpposite()) return REVERSE;
            return distance;
        }
        return BLIND;
    }

    private static int path(ServerLevel level, BlockPos from, BlockState state, boolean receiving, boolean reserve) {
        if (level.dimension() != Level.OVERWORLD) return WRONG_SKY;
        if (!receiving && !level.isAreaLoaded(from, PowerDisconnectBlock.SIGNAL_RADIUS)) return OFFLINE;
        Direction face = side(level, from, state, receiving);
        int distance = sight(level, from, face, receiving);
        if (distance < 0) return distance;
        var other = from.relative(face, distance);
        if (!PowerCableBlock.activePosition(level, other)) return OFFLINE;
        var yard = receiving ? other : from;
        if (!SkyExposure.above(level, yard)) return SHADED;
        if (reserve) {
            if (!(TransportBlockEntity.present(level, yard) instanceof Eye eye)) return OFFLINE;
            if (eye.used(level.getGameTime())) return BUSY;
        }
        return distance;
    }

    /// Zero is the old, direct overhead sky path. A lens replaces rather
    /// than augments it. Inspections have no side effects or stored charge.
    static int skyPath(ServerLevel level, BlockPos machine, boolean reserve) {
        var roof = machine.above();
        var lens = PowerCableBlock.loaded(level, roof);
        if (lens != null && lens.getBlock() instanceof MoonLensBlock)
            return path(level, roof, lens, true, reserve);
        return SkyExposure.above(level, machine) ? 0 : SHADED;
    }

    static void collected(ServerLevel level, BlockPos machine, int distance) {
        if (distance <= 0) return;
        var roof = machine.above();
        var lens = PowerCableBlock.loaded(level, roof);
        if (lens == null || !(lens.getBlock() instanceof MoonLensBlock)) return;
        var dir = lens.getValue(FACING);
        var yard = roof.relative(dir, distance);
        if (TransportBlockEntity.present(level, yard) instanceof Eye source) {
            source.last = level.getGameTime();
            level.blockEvent(roof, lens.getBlock(), PASS, distance);
        }
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        if (type != PASS || data < 1 || data > LIM) return false;
        if (level.isClientSide()) {
            var dir = state.getValue(FACING);
            if (!receiver(level, pos) || sight(level, pos, dir, true) != data) return false;
            var yard = pos.relative(dir, data);
            if (level.getBlockEntity(pos) instanceof Eye down) down.blink(level.getGameTime(), dir, data);
            if (level.getBlockEntity(yard) instanceof Eye up) up.blink(level.getGameTime(), dir.getOpposite(), data);
        }
        return true;
    }

    public static BlockState align(Level level, BlockPos pos, BlockState state, Direction facing) {
        boolean down = receiver(level, pos);
        boolean flipped = !down && side(level, pos, state, false) != state.getValue(FACING);
        Direction best = facing, direction = facing;
        int shortest = LIM + 1;
        for (int i = 0; i < 4; i++) {
            int d = sight(level, pos, direction, down);
            if (d > 0 && d < shortest) {
                best = direction;
                shortest = d;
            }
            direction = direction.getClockWise();
        }
        return state.setValue(FACING, flipped ? best.getOpposite() : best);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer viewer)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer, server, pos) || !level.isAreaLoaded(pos, 2)) return InteractionResult.FAIL;
        Direction dir = state.getValue(FACING);
        var next = state.setValue(FACING, player.isSecondaryUseActive() ? dir.getCounterClockWise() : dir.getClockWise());
        level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        viewer.sendOverlayMessage(readStatus(server, pos, next));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        boolean down = receiver(level, pos);
        int d = path(level, pos, state, down, false);
        Direction dir = side(level, pos, state, down);
        Component body = Component.translatable(STATUS + (down ? "receiver" : "collector"), PrismMirrorBlock.side(dir));
        String label = switch (d) {
            case OFFLINE -> "out";
            case WRONG_SKY -> "world";
            case BLIND -> "gap";
            case OBSTACLE -> "block";
            case REVERSE -> "turn";
            case TWINS -> "pair";
            case SHADED -> "shade";
            default -> MoonCycle.open(level.getOverworldClockTime()) ? "line" : "day";
        };
        return body.copy().append(" · ").append(d > 0 ? Component.translatable(STATUS + label, d)
                : Component.translatable(STATUS + label));
    }
}
