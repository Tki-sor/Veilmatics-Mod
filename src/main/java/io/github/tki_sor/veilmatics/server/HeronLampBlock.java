package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.TRANSFER_TRAY;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A warm task light with a folding inspection mirror. A machine operator can
/// see the receiving bay from across the workshop, or read its comparator at
/// gantry height without occupying the carriage route. The shutters repeat
/// public fill levels, never an inventory, item, recipe, or neighbour command.
public final class HeronLampBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<AttachFace> MOUNT = BlockStateProperties.ATTACH_FACE;
    public static final int FOLDED = 0, PLUMB = 1, OUTBOARD = 2;
    public static final IntegerProperty AIM = IntegerProperty.create("aim", FOLDED, OUTBOARD);
    // An open circuit, different from an empty, visible platform.
    static final int BLIND = 16;
    static final int REACH = 6;
    public static final IntegerProperty GAUGE = IntegerProperty.create("gauge", 0, BLIND);
    private static final Map<AttachFace, Map<Direction, VoxelShape>> OUTLINES = outlines();

    public HeronLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(MOUNT, AttachFace.FLOOR).setValue(AIM, FOLDED).setValue(GAUGE, BLIND));
    }

    private static Map<AttachFace, Map<Direction, VoxelShape>> outlines() {
        var head = Shapes.or(box(1, 6, 0, 15, 12, 7), box(5, 8, 6, 11, 15, 14));
        return Map.of(
                AttachFace.FLOOR, Shapes.rotateHorizontal(Shapes.or(head,
                        box(3, 0, 6, 13, 2, 16), box(5, 2, 9, 11, 10, 15))),
                AttachFace.CEILING, Shapes.rotateHorizontal(Shapes.or(head, box(4, 12, 7, 12, 16, 15))),
                AttachFace.WALL, Shapes.rotateHorizontal(Shapes.or(head, box(4, 7, 12, 12, 15, 16))));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MOUNT, AIM, GAUGE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.get(state.getValue(MOUNT)).get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        var mount = switch (side) {
            case UP -> AttachFace.FLOOR;
            case DOWN -> AttachFace.CEILING;
            default -> AttachFace.WALL;
        };
        return defaultBlockState().setValue(MOUNT, mount)
                .setValue(FACING, mount == AttachFace.WALL ? side : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) arm(server, pos, state);
    }

    static void arm(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(AIM) != FOLDED) {
            // Stagger a row of lights recreated together by a module.
            level.scheduleTick(pos, state.getBlock(), 1 + Math.floorMod(31 * pos.getX() + pos.getZ(), 10));
        }
    }

    private static boolean aperture(BlockState state) {
        // These are open-frame steelwork, never a nearby container. Everything
        // else (including belts, roofs and walls) really obstructs the mirror.
        return state.isAir() || state.getBlock() instanceof CraneRailBlock
                || state.getBlock() instanceof CraneStopBlock;
    }

    static int observe(ServerLevel world, BlockPos post, BlockState state) {
        int aim = state.getValue(AIM);
        if (aim == FOLDED) return BLIND;
        var top = aim == PLUMB ? post : post.relative(state.getValue(FACING));
        if (!FreightBay.online(world, top)) return BLIND;
        if (aim == OUTBOARD && !aperture(world.getBlockState(top))) return BLIND;
        for (int depth = 1; depth <= REACH; depth++) {
            var pos = top.below(depth);
            if (world.isOutsideBuildHeight(pos)) break;
            var below = world.getBlockState(pos);
            if (aperture(below)) continue;
            var entity = TransportBlockEntity.present(world, pos);
            // Limit observation to real receiving berths. In particular, a
            // recipe-driven TransferTrayBlock is NOT a plain transfer tray.
            boolean bin = below.getBlock() instanceof WorksCrateBlock
                    && entity instanceof BarrelBlockEntity barrel && barrel.getLootTable() == null;
            if (!bin && !(below.is(TRANSFER_TRAY.get()) && entity instanceof TransferTrayEntity)
                    && !(below.getBlock() instanceof WeighPanBlock && entity instanceof WeighPanEntity)) return BLIND;
            return Math.clamp(below.getAnalogOutputSignal(world, pos, Direction.UP), 0, 15);
        }
        return BLIND;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        int value = state.getValue(GAUGE);
        return value == BLIND || state.getValue(AIM) == FOLDED ? 0 : value;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(AIM) == FOLDED) return;
        int value = observe(level, pos, state);
        if (PowerCableBlock.loaded(level, pos) != state) return;
        level.scheduleTick(pos, this, 10);
        if (value != state.getValue(GAUGE) && level.setBlock(pos, state.setValue(GAUGE, value),
                UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            var next = state.cycle(AIM);
            next = next.setValue(GAUGE, observe(server, pos, next));
            if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            arm(server, pos, next);
            ComparatorOutput.update(server, pos, this);
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .39F, .64F + .13F * next.getValue(AIM));
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int aim = state.getValue(AIM);
        if (aim == FOLDED) return Component.translatable("status.veilmatics.heron.work");
        int value = state.getValue(GAUGE);
        var direction = Component.translatable(aim == PLUMB ? "status.veilmatics.heron.below" : "status.veilmatics.heron.reach");
        String mode = value == BLIND ? "blind" : value == 0 ? "clear" : value == 15 ? "full" : "arrival";
        String key = "status.veilmatics.heron." + mode;
        return mode.equals("arrival") ? Component.translatable(key, direction, value) : Component.translatable(key, direction);
    }
}
