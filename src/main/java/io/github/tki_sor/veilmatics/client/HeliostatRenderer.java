package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.HeliostatBlock.Mount;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SolarField;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import java.util.WeakHashMap;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A dish follows the bisector of sunlight and the receiver. A full drum
/// parks the mirrors: seeing an empty bright sky is not enough to animate.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HeliostatRenderer implements BlockEntityRenderer<Mount, HeliostatRenderer.State> {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/sun_glass.png");
    private final WeakHashMap<Mount, Head> heads = new WeakHashMap<>();

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SUN_GIMBAL.getId(),
                () -> (BlockEntityRendererProvider<Mount, State>) context -> new HeliostatRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        float pitch, roll;
        boolean close, tracking;
    }

    /// Match the lifetime of one visible mount. Never retain the level or
    /// the block entity when a player leaves that scene.
    private static final class Head {
        long next;
        double movedAt = -1;
        int ray = -1;
        float pitch, roll, pitchTarget, rollTarget;
        boolean tracking;

        void read(Mount mount, Level level, State dest, float fraction) {
            long now = level.getGameTime();
            int index = mount.getBlockState().getValue(HeliostatBlock.AIM);
            if (now >= next || now < next - 12 || index != ray) {
                ray = index;
                next = now + 6 + Math.floorMod(mount.getBlockPos().hashCode(), 5);
                aim(level, mount);
            }
            double time = now + fraction;
            float amount = movedAt < 0 || time < movedAt ? 1 : (float) (1 - Math.exp(-.27 * (time - movedAt)));
            movedAt = time;
            pitch += amount * (pitchTarget - pitch);
            roll += amount * (rollTarget - roll);
            dest.pitch = pitch;
            dest.roll = roll;
            dest.tracking = tracking;
        }

        void aim(Level level, Mount mount) {
            var foot = mount.getBlockPos();
            tracking = false;
            pitchTarget = -4;
            rollTarget = 0;
            int target = SolarField.aim(level, foot, ray);
            if (target == 0) return;
            int d = target & 15, h = target >>> 4;
            int x = d * SolarArc.east(ray), z = d * SolarArc.south(ray);
            var seat = foot.offset(x, 0, z);
            if (!(level.getBlockEntity(seat) instanceof ProcessBuffer receiver)
                    || !receiver.reflects(SolarArc.opposite(ray), d, h)) return;
            double angle = Math.toRadians(SolarField.bearing(level, seat));
            double length = Math.sqrt(x * x + z * z + h * h);
            double dx = x / length - Math.sin(angle);
            double dy = h / length + Math.cos(angle);
            double dz = z / length;
            if (dy <= 0) return;
            tracking = true;
            // Rotate around two fixed pivots. No singular yaw or sudden 180°
            // orientation jump when the sun passes directly above the field.
            pitchTarget = (float) Math.toDegrees(Math.atan2(dz, dy));
            rollTarget = (float) Math.toDegrees(Math.atan2(-dx, Math.hypot(dy, dz)));
        }
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(Mount entity, Vec3 camera) {
        return entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(Mount mount, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(mount, state, partial, camera, overlay);
        state.tracking = false;
        state.pitch = state.roll = 0;
        state.close = mount.getBlockPos().distToCenterSqr(camera) < 24 * 24;
        var level = mount.getLevel();
        if (level != null) heads.computeIfAbsent(mount, k -> new Head()).read(mount, level, state, partial);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 10f/16f, .5f);
        poses.rotateDegrees(Axis.XP, state.pitch);
        poses.rotateDegrees(Axis.ZP, state.roll);
        poses.scale(1f/16, 1f/16, 1f/16);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(SHEET),
                (pose, sink) -> plate(pose, sink, state));
        poses.popPose();
    }

    private static void plate(PoseStack.Pose pose, VertexConsumer sink, State state) {
        int light = state.lightCoords;
        int paint = state.tracking ? 0xFFFFFFFF : 0xFF8193A1;
        for (int face = 0; face < LiquidMesh.FACES.length; face++) {
            int[] corners = LiquidMesh.FACES[face];
            int tint = face == 1 ? paint : face == 0 ? 0xFF465261 : face <= 3 ? 0xFFCC843C : 0xFFA7552E;
            for (int i = 0; i < 4; i++) {
                int v = corners[i];
                float u = (v & 1) == 0 ? 0 : 1, w = (v & 4) == 0 ? 0 : 1;
                sink.addVertex(pose, (u - .5f) * 13, (v & 2) == 0 ? -.62f : .43f, (w - .5f) * 10.5f)
                        .setColor(tint).setUv(face == 1 ? u : .655f, face == 1 ? w : .215f)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, corners[4], corners[5], corners[6]);
            }
        }
        if (state.close) {
            // A copper seam splits the glass. Its shape stays legible even
            // when the nearly level mirror lines up with the sun at midday.
            seam(pose, sink, light, -.28f, .46f, -5.25f, .28f, 5.25f, 0xFF774129);
            seam(pose, sink, light, -.23f, .48f, -5.25f, .05f, 5.25f, 0xFFF6C977);
            if (state.tracking) seam(pose, sink, light, -.41f, .49f, -.72f, .41f, .72f, 0xFFFFF3B5);
        }
    }

    private static void seam(PoseStack.Pose pose, VertexConsumer sink, int light,
                             float x, float y, float z, float x1, float z1, int colour) {
        for (int i = 0; i < 4; i++)
            sink.addVertex(pose, i < 2 ? x : x1, y, i == 1 || i == 2 ? z1 : z)
                    .setColor(colour).setUv(.655f, .215f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose, 0, 1, 0);
    }
}
