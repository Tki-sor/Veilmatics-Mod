package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FlapBoardBlock;
import io.github.tki_sor.veilmatics.server.FlapBoardEntity;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.server.FlapBoardEntity.Face;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;


/// Two fixed half cards and a moving leaf per changing digit, in one
/// draw. The leaf has the old top painted on its front and the new
/// bottom on its reverse. The rightmost wheel trips the next escapement.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FlapBoardRenderer implements BlockEntityRenderer<FlapBoardEntity, FlapBoardRenderer.State> {
    private static final Identifier LETTERS =
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/flap_letters.png");
    private static final int[] BARS = {
            0xff774f40, 0xff77e7c8, 0xff56d8fc, 0xffffbd5c, 0xff8dc3ff, 0xffd1a7ed, 0xffffdf83, 0xffff9950,
            0xff93a7fc, 0xff78d8a2, 0xffffb38a, 0xffffd656, 0xff91efea, 0xff5ccde7, 0xffff8844, 0xff76e8c1
    };
    private static final int BRIGHT = 0xf000f0;
    private static final float WIDTH = 2.49f, HEIGHT = 3.19f, GAP = .075f;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.FLAP_REGISTER.getId(),
                () -> (BlockEntityRendererProvider<FlapBoardEntity, State>) ignored -> new FlapBoardRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        Face now = Face.BLANK, previous = Face.BLANK;
        Direction back = Direction.NORTH;
        boolean visible, close;
        float age;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FlapBoardEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        double range = pos.distToCenterSqr(eye);
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && range <= 48 * 48;
        if (!state.visible) return;
        state.close = range <= 22 * 22;
        state.back = unit.getBlockState().getValue(FlapBoardBlock.BACK);
        state.now = unit.current();
        state.previous = unit.previous();
        state.age = unit.age(level.getGameTime(), partial);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.back.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(0, 9, 0);
        poses.rotateDegrees(Axis.XP, 45);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LETTERS),
                (origin, out) -> draw(origin, out, state));
        poses.popPose();
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer out, State state) {
        var face = state.now;
        int light = face.connected() ? BRIGHT : state.lightCoords;
        for (int i = 0, place = 1; i < 5; ++i, place *= 10) {
            float x = 4.206f - 2.725f * i;
            int next = face.digit(place);
            int old = state.previous.digit(place);
            float turn = (state.age - i * .48f) / 3.7f;
            if (!state.close || next == old || turn >= 1) {
                leaf(pose, out, light, x, next, true, 0, 1, false);
                leaf(pose, out, light, x, next, false, 0, 1, false);
            } else if (turn <= 0) {
                leaf(pose, out, light, x, old, true, 0, 1, false);
                leaf(pose, out, light, x, old, false, 0, 1, false);
            } else {
                leaf(pose, out, light, x, next, true, 0, 1, false);
                leaf(pose, out, light, x, old, false, 0, 1, false);
                boolean top = turn < .5f;
                double angle = (top ? turn : turn - 1) * Math.PI;
                leaf(pose, out, light, x, top ? old : next, top,
                        (float)Math.sin(angle), (float)Math.cos(angle), true);
            }
        }
        int accent = BARS[face.icon()];
        if (face.bar() > 0) {
            float right = -6.55f + 11.51f * face.bar() / 15;
            mark(pose, out, -6.55f, right, 4.5f, 5.27f, accent);
        }
        int lamp = !face.connected() ? 0xff783528 : face.alarm() ? 0xffff6441 : accent;
        mark(pose, out, 5.51f, 6.37f, 4.5f, 5.27f, lamp);
        for (int j = 0; j < face.thousands(); j++) {
            float left = 5.58f - j * 1.11f;
            mark(pose, out, left, left + .78f, -5.32f, -4.48f, 0xffffa542);
        }
    }

    private static void mark(PoseStack.Pose pose, VertexConsumer out, float left, float right, float top,
                             float bottom, int color) {
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose, i < 2 ? left : right, .105f, i == 1 || i == 2 ? bottom : top)
                    .setColor(color).setUv(.969f, .969f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(BRIGHT).setNormal(pose, 0, 1, 0);
        }
    }

    private static void leaf(PoseStack.Pose pose, VertexConsumer out, int light, float x, int glyph,
                             boolean top, float sin, float cos, boolean moving) {
        float u = glyph % 4 * 4f, v = glyph / 4 * 5f;
        float lift = moving ? .139f : .065f;
        for (int i = 0; i < 4; i++) {
            boolean lower = i == 1 || i == 2;
            float z = top ? (lower ? -GAP : -HEIGHT) : (lower ? HEIGHT : GAP);
            float t = top ? (lower ? 2.45f : .035f) : (lower ? 4.965f : 2.55f);
            out.addVertex(pose, i < 2 ? x : x + WIDTH, lift - sin * z, cos * z)
                    .setColor(moving ? 0xffffebc5 : 0xffffffff)
                    .setUv((u + (i < 2 ? .035f : 2.965f)) / 16, (v + t) / 16)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, cos, sin);
        }
    }
}
