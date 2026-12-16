package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

/// The iron billet and finished sheet are baked into the authoritative block states.
/// Only moving tooling is transient. Joining a stopped mill never invents a stroke.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PressWorks {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_works"));
    private static final LinkedHashMap<BlockPos, Stroke> MOVING = new LinkedHashMap<>();
    // A powered stroke can be the last update before a portal. With no moving
    // presses in the destination we never enter extract's normal cleanup path.
    private static WeakReference<Level> current = new WeakReference<>(null);

    private PressWorks() {}

    private static void select(@Nullable Level level) {
        if (level == null || current.get() != level) {
            MOVING.clear();
            current = new WeakReference<>(level);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        select(null);
    }

    public static void step(ClientLevel level, BlockPos pos, BlockState after) {
        select(level);
        var previous = MOVING.remove(pos);
        int progress = after.getValue(MechanicalPressBlock.PROGRESS);
        if (progress == PressRule.EMPTY) return;
        long now = level.getGameTime();
        float origin = previous == null ? 0 : previous.extension(now, 0);
        int ticks = PressStroke.duration(progress, after.getValue(MechanicalPressBlock.UPGRADED));
        if (MOVING.size() >= 512) MOVING.pollFirstEntry();
        MOVING.put(pos.immutable(), new Stroke(now, origin, after, progress, ticks));
    }

    private record Stroke(long start, float from, BlockState expected, int progress, int ticks) {
        float extension(long now, float partial) {
            return PressStroke.extension(from, progress, (now - start + partial) / ticks);
        }
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        if (MOVING.isEmpty()) return;
        var level = event.getLevel();
        select(level);
        long now = level.getGameTime();
        var camera = event.getCamera().position();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Frame frame = null;
        for (var it = MOVING.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pos = entry.getKey();
            var stroke = entry.getValue();
            if (now < stroke.start || now - stroke.start >= stroke.ticks * 2L
                    || !level.hasChunkAt(pos) || level.getBlockState(pos) != stroke.expected) {
                it.remove();
                continue;
            }
            double distance = pos.distToCenterSqr(camera);
            if (pos.getY() > WorkshopCutaway.ceiling() || distance > 40 * 40
                    || !event.getFrustum().isVisible(new AABB(pos))) continue;
            float extension = stroke.extension(now, partial);
            if (extension < .015f) continue;
            if (frame == null) frame = new Frame();
            // The witness cleats are visible through the top opening, not through the casting.
            boolean close = distance <= 24 * 24 && camera.y > pos.getY() + .96;
            boolean alongZ = stroke.expected.getValue(MechanicalPressBlock.FACING).getAxis() == Direction.Axis.X;
            frame.heads.add(new Head((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y),
                    (float) (pos.getZ() - camera.z), extension, LightCoordsUtil.getLightCoords(level, pos), close, alongZ));
        }
        if (frame != null) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    private static final class Frame {
        final ArrayList<Head> heads = new ArrayList<>();
        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var head : heads) head.draw(pose, out);
        }
    }

    private record Head(float x, float y, float z, float extension, int light, boolean close, boolean alongZ) {
        void draw(PoseStack.Pose pose, VertexConsumer out) {
            float die = y + (10.15f - 5.57f * extension) / 16;
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .358f, die + .06f, z + .358f,
                    x + .642f, y + .716f, z + .642f, 0xfffdedce, 0xffaebcc3, 0xff675768);
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .242f, die + .025f, z + .242f,
                    x + .758f, die + .124f, z + .758f, 0xffffc57b, 0xffbd6341, 0xff663838);
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .262f, die, z + .262f,
                    x + .738f, die + .026f, z + .738f, 0xffb1baba, 0xff5c7479, 0xff243543);
            if (close) {
                float tip = PressStroke.wedgeTip(extension) / 16;
                float end = PressStroke.WEDGE_SEAT / 16;
                wedge(pose, out, end, tip);
                wedge(pose, out, 1 - tip, 1 - end);
            }
        }

        /// Two brass wedges slide in the transverse channel above the die. The square moon-steel
        /// crown, when fitted, straddles this channel; do not paint the wedges over its plate.
        private void wedge(PoseStack.Pose pose, VertexConsumer out, float from, float to) {
            float side = 6.95f / 16;
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + (alongZ ? side : from), y + 15.34f / 16,
                    z + (alongZ ? from : side), x + (alongZ ? 1 - side : to), y + 15.68f / 16,
                    z + (alongZ ? to : 1 - side), 0xffffbe6e, 0xffaa5334, 0xff703829);
        }
    }
}
