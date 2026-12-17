package io.github.tki_sor.veilmatics.server;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A gravity channel with a catch pocket over a real bin. The table supplies
/// the wash; mats have no private inventory, energy store or fluid source.
public final class RecoverySluiceBlock extends Block implements PowerProbeItem.LocalReadout {
    public enum Outlet implements StringRepresentable {
        END, STRAIGHT, LEFT, RIGHT;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final int LIMIT = 3, RINSE_MB = 125;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Outlet> OUTLET = EnumProperty.create("outlet", Outlet.class);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    static final PlantShape LINE = new PlantShape(LIMIT, LIMIT, s -> s.getBlock() instanceof RiffleBlock,
            s -> s.getBlock() instanceof RecoverySluiceBlock,
            (a, face, b) -> face.getAxis().isHorizontal() && (b.getValue(FACING) == face.getOpposite()
                    || a.getBlock() instanceof RecoverySluiceBlock && a.getValue(FACING) == face));
    static final int INVALID = -1;
    private static final VoxelShape PAN = Shapes.or(
            box(1.4, 0, 1.15, 3.55, 3.38, 14.85), box(12.45, 0, 1.15, 14.6, 3.38, 14.85),
            box(3.42, 2.65, .25, 12.58, 4.17, 15.75), box(5.5, .3, 6.7, 10.5, 2.95, 11),
            box(2.3, 3.25, 0, 4.1, 8.1, 1.58), box(11.9, 3.25, 0, 13.7, 8.1, 1.58),
            box(4.1, 4.14, 0, 11.9, 4.69, 1.73));
    private static final VoxelShape WEST_RIM = box(1.62, 3.35, .55, 4.12, 8.14, 15.76);
    private static final VoxelShape EAST_RIM = box(11.88, 3.35, .55, 14.38, 8.14, 15.76);
    private static final VoxelShape LEFT = Shapes.or(PAN, WEST_RIM,
            box(11.88, 3.35, .55, 14.38, 8.14, 6.47), box(11.88, 3.35, 13.18, 14.38, 8.14, 15.76),
            box(2.4, 3.25, 14.13, 13.6, 8.14, 15.99), box(11.8, 4.14, 6.48, 16, 4.69, 13.16),
            box(11.82, 4.69, 5.42, 16, 7.76, 6.47), box(11.82, 4.69, 13.17, 16, 7.76, 14.18));
    private static final VoxelShape RIGHT = Shapes.or(PAN, EAST_RIM,
            box(1.62, 3.35, .55, 4.12, 8.14, 6.47), box(1.62, 3.35, 13.18, 4.12, 8.14, 15.76),
            box(2.4, 3.25, 14.13, 13.6, 8.14, 15.99), box(0, 4.14, 6.48, 4.2, 4.69, 13.16),
            box(0, 4.69, 5.42, 4.18, 7.76, 6.47), box(0, 4.69, 13.17, 4.18, 7.76, 14.18));
    private static final VoxelShape BASE = Shapes.or(PAN, WEST_RIM, EAST_RIM,
            box(2.3, 3.25, 14.13, 4.1, 8.14, 15.99), box(11.9, 3.25, 14.13, 13.7, 8.14, 15.99));
    private static final Map<Outlet, Map<Direction, VoxelShape>> SHAPE = Map.of(
            Outlet.END, Shapes.rotateHorizontal(Shapes.or(BASE, box(4.1, 3.89, 15.16, 11.9, 5.54, 15.9),
                    box(5.5, 2.74, 15.58, 10.5, 4.1, 16))),
            Outlet.STRAIGHT, Shapes.rotateHorizontal(Shapes.or(BASE, box(4.1, 4.15, 14.24, 11.9, 4.67, 16))),
            Outlet.LEFT, Shapes.rotateHorizontal(LEFT), Outlet.RIGHT, Shapes.rotateHorizontal(RIGHT));

    public RecoverySluiceBlock(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(OUTLET, Outlet.END).setValue(ACTIVE, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OUTLET, ACTIVE);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(OUTLET)).get(state.getValue(FACING));
    }
    private static boolean seat(BlockState s) {
        return s.getBlock() instanceof RiffleBlock || s.getBlock() instanceof RecoverySluiceBlock;
    }
    private static Outlet outlet(BlockGetter level, BlockPos pos, Direction inlet) {
        for (var d : Direction.Plane.HORIZONTAL) {
            if (d == inlet) continue;
            var next = level instanceof Level world ? PowerCableBlock.loaded(world, pos.relative(d)) : level.getBlockState(pos.relative(d));
            if (next == null || !(next.getBlock() instanceof RecoverySluiceBlock) || next.getValue(FACING) != d.getOpposite()) continue;
            Direction flow = inlet.getOpposite();
            return d == flow ? Outlet.STRAIGHT : d == flow.getCounterClockWise() ? Outlet.LEFT : Outlet.RIGHT;
        }
        return Outlet.END;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var p = ctx.getClickedPos();
        var d = ctx.getClickedFace().getOpposite();
        if (!d.getAxis().isHorizontal() || !seat(ctx.getLevel().getBlockState(p.relative(d)))) d = ctx.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, d).setValue(OUTLET, outlet(ctx.getLevel(), p, d));
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) {
        var out = s.getValue(OUTLET);
        if (m != Mirror.NONE && (out == Outlet.LEFT || out == Outlet.RIGHT))
            s = s.setValue(OUTLET, out == Outlet.LEFT ? Outlet.RIGHT : Outlet.LEFT);
        return rotate(s, m.getRotation(s.getValue(FACING)));
    }
    @Override protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks,
            BlockPos p, Direction side, BlockPos neighbor, BlockState adjacent, RandomSource random) {
        return side.getAxis().isHorizontal() ? s.setValue(OUTLET, outlet(level, p, s.getValue(FACING))) : s;
    }
    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState old, boolean moved) {
        if (!old.is(this) || s.getValue(FACING) != old.getValue(FACING)) LINE.changed(l, p);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState s, ServerLevel l, BlockPos p, boolean moved) {
        LINE.changed(l, p);
    }

    /// The walk enforces one inlet per mat. A fork cannot get two doses of
    /// water from a single stream; two mats must never claim the same upstream bay.
    static int length(PlantShape.View view, Function<BlockPos, @Nullable BlockState> at) {
        if (view.status() == PlantShape.Status.EMPTY) return 0;
        if (!view.active()) return INVALID;
        var used = new HashSet<BlockPos>();
        for (var pos : view.parts()) {
            var s = at.apply(pos);
            if (s == null || !(s.getBlock() instanceof RecoverySluiceBlock)
                    || !used.add(pos.relative(s.getValue(FACING)))) return INVALID;
        }
        return view.parts().size();
    }

    static void indicate(ServerLevel level, List<BlockPos> parts, boolean flowing) {
        for (var pos : parts) {
            var s = PowerCableBlock.loaded(level, pos);
            if (s == null || !(s.getBlock() instanceof RecoverySluiceBlock block) || s.getValue(ACTIVE) == flowing) continue;
            level.setBlock(pos, s.setValue(ACTIVE, flowing), Block.UPDATE_CLIENTS);
            if (flowing) level.scheduleTick(pos, block, 20);
        }
    }
    /// Only flowing mats get this watchdog. Losing their table or the middle
    /// of a run stops the visible flow without ever force-loading the head.
    @Override protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!s.getValue(ACTIVE)) return;
        var view = LINE.read(level, pos);
        var host = !view.active() || view.owner() == null ? null : ProcessBuffer.get(level, view.owner(), false);
        if (host == null || host.mode() != ProcessBuffer.RUNNING || (host.recipe() & RiffleBlock.CRUSHED) == 0
                || length(view, p -> PowerCableBlock.loaded(level, p)) <= 0)
            level.setBlock(pos, s.setValue(ACTIVE, false), Block.UPDATE_CLIENTS);
        else level.scheduleTick(pos, this, 20);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var view = LINE.read(level, pos);
            if (view.owner() == null || !MachinePortsMenu.open(actor, view.owner()))
                actor.sendOverlayMessage(readStatus(server, pos, s));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState s) {
        var view = LINE.read(level, pos);
        int n = length(view, p -> PowerCableBlock.loaded(level, p));
        if (n <= 0) return Component.translatable("status.veilmatics.recovery_sluice.unbound");
        var bin = PowerCableBlock.loaded(level, pos.below());
        if (bin == null || !(bin.is(net.minecraft.world.level.block.Blocks.HOPPER) || WorksCrateBlock.accepts(bin)))
            return Component.translatable("status.veilmatics.recovery_sluice.bin");
        return Component.translatable("status.veilmatics.recovery_sluice.line", n, n * RINSE_MB);
    }
}
