package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

public final class PlanPlacement {
    private static final Direction[] FACES = {Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, Direction.DOWN};
    private record Attempt(BlockPos pos, BlockState state, BlockHitResult hit) {}
    private static @Nullable Attempt active;

    private PlanPlacement() {}

    public static boolean authorized(InteractionHand hand, BlockHitResult hit, BlockPos target) {
        return hand == InteractionHand.MAIN_HAND && active != null && active.hit == hit && active.pos.equals(target);
    }

    static @Nullable BlockState preview(BlockPos pos, Direction.@Nullable Axis preferred, @Nullable Direction output) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof BlockItem item)) return null;
        var state = item.getBlock().defaultBlockState();
        if (state.is(ContentRegistry.MECHANICAL_PRESS.get()) || state.is(ContentRegistry.MOON_INFUSER.get())) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, player.getDirection().getOpposite());
        }
        if (state.is(ContentRegistry.BELT.get()) || state.is(ContentRegistry.SPLITTER.get())) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, output == null ? player.getDirection() : output);
        }
        if (preferred != null && state.hasProperty(BlockStateProperties.AXIS)) {
            state = state.setValue(BlockStateProperties.AXIS, preferred);
        }
        if (check(pos, state) != Status.READY) return state;
        var attempt = find(pos, preferred == null ? null : state);
        return attempt == null ? state : attempt.state;
    }

    static Status status(BlockPos pos, BlockState state, Map<BlockPos, BlockState> supports) {
        Status result = check(pos, state);
        if (result != Status.READY || find(pos, state) != null) return result;
        // Only funded cells may supply a hypothetical face. Never send this hit to useItemOn.
        if (supports.isEmpty() || !Minecraft.getInstance().level.getBlockState(pos).isAir()) return Status.BLOCKED;
        for (Direction face : FACES) {
            var support = pos.relative(face.getOpposite());
            for (int lift = 0; lift <= (canLift(state, face) ? 1 : 0); lift++) {
                var base = supports.get(support.below(lift));
                if (base == null || lift == 1 && supports.containsKey(support)) continue;
                var predicted = against(pos, face, base, state, lift);
                if (predicted != null && matches(predicted.state, state)) return Status.SUPPORT_NEEDED;
            }
        }
        return Status.BLOCKED;
    }

    static boolean place(BlockPos pos, BlockState state) {
        var mc = Minecraft.getInstance();
        if (active != null || PlacementAck.pending() || !CameraController.controlsActive() || !CameraController.planning()
                || check(pos, state) != Status.READY) return false;
        var attempt = find(pos, state);
        if (attempt == null) return false;
        var level = mc.level;
        int before = PlacementAck.sequence(level);
        active = attempt;
        try {
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, attempt.hit);
            return result.consumesAction() && matches(level.getBlockState(pos), state);
        } finally {
            active = null;
            PlacementAck.track(level, pos, before);
        }
    }

    private static boolean loaded(ClientLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    // Only known building blocks can serve as automatic right-click targets.
    private static boolean passive(Block block) {
        var type = block.getClass();
        return type == Block.class || type == RotatedPillarBlock.class || type == TransparentBlock.class
                || type == StairBlock.class || type == SlabBlock.class || block == Blocks.GRASS_BLOCK
                || block == ContentRegistry.SHAFT.get() || block == ContentRegistry.WATER_WHEEL.get();
    }

    // Machine progress is live state. Only the outlet and drive axis define the design.
    private static boolean matches(BlockState actual, BlockState planned) {
        if (!actual.is(planned.getBlock())) return false;
        if (planned.hasProperty(TransportBlock.SLOPE)
                && actual.getValue(TransportBlock.SLOPE) != planned.getValue(TransportBlock.SLOPE)) return false;
        if (planned.is(ContentRegistry.MECHANICAL_PRESS.get()) || planned.is(ContentRegistry.MOON_INFUSER.get())
                || planned.is(ContentRegistry.BELT.get())
                || planned.is(ContentRegistry.SPLITTER.get())) {
            return actual.getValue(BlockStateProperties.HORIZONTAL_FACING)
                    == planned.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        if (planned.is(ContentRegistry.SHAFT.get()) || planned.is(ContentRegistry.WATER_WHEEL.get())) {
            return actual.getValue(BlockStateProperties.AXIS) == planned.getValue(BlockStateProperties.AXIS);
        }
        return true;
    }

    private static Status check(BlockPos pos, BlockState state) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null || mc.gameMode == null || !loaded(level, pos)) return Status.BLOCKED;
        if (pos.equals(PlacementAck.position())) return Status.BLOCKED;
        var current = level.getBlockState(pos);
        if (state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT) != Slope.FLAT
                && (!loaded(level, pos.above()) || !level.isEmptyBlock(pos.above()))) return Status.BLOCKED;
        if (level.getBlockState(pos.below()).getValueOrElse(TransportBlock.SLOPE, Slope.FLAT) != Slope.FLAT)
            return Status.BLOCKED;
        if (current.is(state.getBlock())) return matches(current, state) ? Status.BUILT : Status.BLOCKED;
        if (!current.canBeReplaced() || current.hasBlockEntity()) return Status.BLOCKED;
        var stack = player.getMainHandItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item) || item.getBlock() != state.getBlock())
            return Status.MISSING;
        if ((item.getClass() != BlockItem.class && item.getClass() != TransportBlock.BeltItem.class) || (!passive(item.getBlock())
                && !state.is(ContentRegistry.MECHANICAL_PRESS.get()) && !state.is(ContentRegistry.BELT.get())
                && !state.is(ContentRegistry.MOON_INFUSER.get()) && !state.is(ContentRegistry.SLUICE.get())
                && !state.is(ContentRegistry.SPLITTER.get()) && !state.is(ContentRegistry.CHUTE.get()))
                || stack.has(DataComponents.CONSUMABLE) || stack.has(DataComponents.BLOCK_ENTITY_DATA)
                || stack.has(DataComponents.BLOCK_STATE) || !stack.isItemEnabled(level.enabledFeatures())
                || !player.isAlive() || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)
                || player.isUsingItem() || mc.gameMode.isDestroying() || player.getCooldowns().isOnCooldown(stack))
            return Status.BLOCKED;
        return WorkshopPicking.inReach(player.getEyePosition(), Vec3.atCenterOf(pos),
                player.blockInteractionRange() + Math.sqrt(3.0) / 2) ? Status.READY : Status.FAR;
    }

    private static @Nullable Attempt find(BlockPos pos, @Nullable BlockState state) {
        Direction.Axis preferred = state != null && state.hasProperty(BlockStateProperties.AXIS)
                ? state.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y;
        for (int pass = 0; pass < 2; pass++) {
            for (Direction face : FACES) {
                if ((face.getAxis() == preferred) != (pass == 0)) continue;
                for (int lift = 0; lift <= (canLift(state, face) ? 1 : 0); lift++) {
                    var attempt = against(pos, face, null, state, lift);
                    if (attempt != null && (state == null || matches(attempt.state, state))) return attempt;
                }
            }
        }
        return null;
    }

    private static boolean canLift(@Nullable BlockState state, Direction face) {
        return state != null && state.is(ContentRegistry.BELT.get()) && face.getAxis().isHorizontal();
    }

    private static @Nullable Attempt against(BlockPos pos, Direction face, @Nullable BlockState projected,
                                              @Nullable BlockState desired, int lift) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var support = pos.relative(face.getOpposite()).below(lift);
        if (!loaded(level, support) || !level.mayInteract(player, support)) return null;
        if (projected == null && support.equals(PlacementAck.position())) return null;
        var base = projected == null ? level.getBlockState(support) : projected;
        if (lift == 1) {
            var slope = base.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
            if (slope == Slope.FLAT || base.getValue(TransportBlock.FACING) != (slope == Slope.UP ? face : face.getOpposite())
                    || !level.isEmptyBlock(pos.below()) || !level.isEmptyBlock(support.above())
                    || !player.isWithinBlockInteractionRange(pos, 0.0)) return null;
        }
        // Transport blocks only transfer items and have no right-click interaction.
        boolean transport = base.is(ContentRegistry.SPLITTER.get()) || base.is(ContentRegistry.BELT.get()) || base.is(ContentRegistry.CHUTE.get());
        if (base.canBeReplaced() || !transport && (!passive(base.getBlock()) || base.hasBlockEntity())) return null;
        var shape = base.getShape(level, support, CollisionContext.of(player));
        if (shape.isEmpty()) return null;
        var bounds = shape.bounds().move(support);
        var eye = player.getEyePosition();
        var point = bounds.getCenter().with(face.getAxis(), face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                ? bounds.max(face.getAxis()) : bounds.min(face.getAxis()));
        // Aim at the output side of the support. The actual clipped hit must reproduce the preview.
        if (desired != null && (desired.is(ContentRegistry.BELT.get()) || desired.is(ContentRegistry.SPLITTER.get()))) {
            point = Vec3.atCenterOf(support).with(face.getAxis(), point.get(face.getAxis()))
                    .add(TransportBlock.placementOffset(face, desired.getValue(TransportBlock.FACING),
                            desired.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT)));
            if (face.getAxis().isHorizontal()) point = point.add(0, lift - 0.25, 0);
        }
        if (!WorkshopPicking.inReach(eye, point, player.blockInteractionRange())) return null;
        var end = point.add(point.subtract(eye).scale(0.001));
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (projected != null || lift == 1) {
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(support)) return null;
            hit = shape.clip(eye, end, support);
            if (hit == null) return null;
        }
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !hit.getBlockPos().equals(support)
                || hit.getDirection() != face || !WorkshopPicking.inReach(eye, hit.getLocation(), player.blockInteractionRange()))
            return null;
        var stack = player.getMainHandItem();
        var context = projected == null ? new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit)
                : new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit) {
                    // The future support occupies its own cell even though the live world still contains air.
                    { replaceClicked = false; }
                };
        if (!context.canPlace()) return null;
        if (projected != null && lift == 1) {
            context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit.withPosition(pos));
        } else {
            context = ((BlockItem) stack.getItem()).updatePlacementContext(context);
        }
        if (context == null || !context.canPlace() || !pos.equals(context.getClickedPos())
                || !player.mayUseItemAt(pos, face, stack)) return null;
        var placement = ((BlockItem) stack.getItem()).getBlock().getStateForPlacement(context);
        if (placement == null || !placement.canSurvive(level, pos)
                || !level.isUnobstructed(placement, pos, CollisionContext.placementContext(player))) return null;
        return new Attempt(pos, placement, hit);
    }
}
