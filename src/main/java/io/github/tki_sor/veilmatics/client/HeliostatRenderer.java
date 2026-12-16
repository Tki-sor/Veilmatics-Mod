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
import io.github.tki_sor.veilmatics.simulation.SolarOptics;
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

/// The receiver decides which dishes can see it. Emptying the hot drum can
/// engage a parked drive without an extra ticker or a packet for every seat.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HeliostatRenderer implements BlockEntityRenderer<Mount, HeliostatRenderer.State> {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/sun_prism.png");
    private final WeakHashMap<Mount, Head> heads = new WeakHashMap<>();

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SUN_GIMBAL.getId(),
                () -> (BlockEntityRendererProvider<Mount, State>) context -> new HeliostatRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        float pitch, roll, shine, load, glint;
        boolean close;
    }

    /// Match the lifetime of one visible mount. Never retain the level or
    /// the block entity when a player leaves that scene.
    private static final class Head {
        long next;
        double movedAt = -1;
        int ray = -1;
        float pitch, roll, pitchTarget, rollTarget;
        float shine, load, sky, absorbed, glint;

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
            shine += amount * (sky - shine);
            load += amount * (absorbed - load);
            dest.shine = shine;
            dest.load = load;
            dest.glint = glint;
        }

        void aim(Level level, Mount mount) {
            var foot = mount.getBlockPos();
            sky = absorbed = 0;
            pitchTarget = -4;
            rollTarget = 0;
            int target = SolarField.aim(level, foot, ray);
            if (target == 0) return;
            int d = target & 15, h = target >>> 4;
            int x = d * SolarArc.east(ray), z = d * SolarArc.south(ray);
            var seat = foot.offset(x, 0, z);
            if (!(level.getBlockEntity(seat) instanceof ProcessBuffer receiver)) return;
            int strength = receiver.solarStrength(SolarArc.opposite(ray), d, h);
            if (strength == 0) return;
            int watts = receiver.collectedW();
            double degrees = SolarField.bearing(level, seat);
            var aim = SolarOptics.aim(ray, d, h, degrees, watts > 0);
            pitchTarget = aim.pitch();
            rollTarget = aim.roll();
            sky = aim.opening() * strength / SolarArc.LIGHT;
            absorbed = watts > 0 ? aim.opening() : 0;
            // A single cut of the sky sweeps across the foil as the bearings turn.
            glint = (float) (.5 + .39 * Math.sin(Math.toRadians(degrees) * 1.6 + ray * .86 + d * .43));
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
        state.shine = state.load = state.glint = 0;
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
        float daylight = state.shine, heated = daylight * state.load;
        int paint = 0xFF000000 | (int) (121 + 93 * daylight + 41 * heated) << 16
                | (int) (142 + 84 * daylight + 29 * heated) << 8 | (int) (161 + 81 * daylight + 13 * heated);
        for (int face = 0; face < LiquidMesh.FACES.length; face++) {
            int[] corners = LiquidMesh.FACES[face];
            int tint = face == 1 ? paint : face == 0 ? 0xFF465261 : face <= 3 ? 0xFFCC843C : 0xFFA7552E;
            for (int i = 0; i < 4; i++) {
                int v = corners[i];
                float u = (v & 1) == 0 ? 0 : 1, w = (v & 4) == 0 ? 0 : 1;
                sink.addVertex(pose, (u - .5f) * 13, (v & 2) == 0 ? -.62f : .43f, (w - .5f) * 10.5f)
                        .setColor(tint).setUv(face == 1 ? u : LiquidMesh.WHITE, face == 1 ? w : LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, corners[4], corners[5], corners[6]);
            }
        }
        if (state.close) {
            // Two retaining shoes are pinned underneath the sheet. They keep a
            // visible silhouette as the reflector leans away from the camera.
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = 2.65f * sign;
                LiquidMesh.volume(pose, sink, light, x - .55f, -1.55f, -4.4f, x + .55f, -.61f, 4.4f,
                        0xff9b6744, 0xff374b54, 0xff182533);
            }
            LiquidMesh.cap(pose, sink, light, -.24f, .46f, -5.23f, .24f, 5.23f, 0xFF774129);
            LiquidMesh.cap(pose, sink, light, -.19f, .48f, -5.23f, .06f, 5.23f, 0xFFE5AC62);
            float hot = state.load * state.shine;
            if (hot > .2f) {
                float x = state.glint * 8 - 4;
                // Broad specular facet, never a forest of additive beams.
                int color = 0xff000000 | (int) (131 + 124 * hot) << 16
                        | (int) (173 + 80 * hot) << 8 | (int) (190 + 28 * hot);
                LiquidMesh.cap(pose, sink, light, x - 1.8f, .44f, -1.7f, x - .82f, 2.6f, color);
                LiquidMesh.cap(pose, sink, light, x - .82f, .44f, -3.2f, x + .17f, .9f, color);
                LiquidMesh.cap(pose, sink, light, x + .17f, .44f, -4.2f, x + 1.04f, -2.1f, color);
            }
        }
    }
}
