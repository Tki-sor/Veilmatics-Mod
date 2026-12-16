package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.PairIndex;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// Two quarter-turn dogs follow the same bend as the item. The index plate
/// advances on successful discharge, not on a timer. Idle units hold still.
record PairingDrumFace(Direction exit, boolean brass, float turn, PairIndex index, boolean close) {
    private static final Identifier FIGURES = Identifier.fromNamespaceAndPath(
            Veilmatics.MOD_ID, "textures/block/pairing_drum_type.png");
    private static final int COPPER = 0xFFF0B778;
    private static final int ENAMEL = 0xFF87D6BA;

    static @Nullable PairingDrumFace capture(TransportBlockEntity drum, Vec3 camera,
                                            boolean loaded, long now, float partial) {
        var p = drum.getBlockPos();
        double dist = camera.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
        if (dist > 30 * 30) return null;
        var exit = TransportBlock.output(drum.getBlockState());
        var entry = drum.entrySide();
        boolean brass = entry == exit.getCounterClockWise();
        float stroke = 0;
        if (entry == exit.getClockWise() || brass) {
            float t = Math.clamp((now - drum.receivedAt() + partial) / drum.travelTicks(), 0F, 1F);
            if (!loaded) t = 1 - Math.min(1F, t * 1.75F);
            stroke = t * t * (3F - 2F * t);
        }
        return new PairingDrumFace(exit, brass, stroke, drum.indexPlate(), dist < 13 * 13);
    }

    void draw(PoseStack pose, SubmitNodeCollector collector, int light) {
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.rotateDegrees(Axis.YP, 180 - exit.toYRot());
        pose.scale(.0625F, .0625F, .0625F);
        pose.translate(-8, 0, -8);
        dog(pose, collector, light, true);
        dog(pose, collector, light, false);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            // A physical selector over the two engraved number drums.
            float x = index.brassNext() ? 6.7F : 9.3F;
            int shade = index.brassNext() ? COPPER : ENAMEL;
            LiquidMesh.volume(m, out, light, x - .5F, 11.1F, 12.4F, x + .5F, 12.1F, 13.3F,
                    shade, 0xFF705243, 0xFF1E2633);
            if (!close) return;
            float phase = index.automatic() ? .5F : (index.tooth() + .5F) / (index.brass() + index.enamel());
            float cursor = 2.3F + 11.4F * phase;
            LiquidMesh.cap(m, out, light, cursor - .33F, 10.07F, 11.58F,
                    cursor + .33F, 12.75F, 0xFFFFE2AB);
        });
        if (close) collector.submitCustomGeometry(pose, RenderTypes.entitySolid(FIGURES), (m, out) -> {
            numeral(m, out, light, 4, index.brass(), COPPER);
            numeral(m, out, light, 12, index.enamel(), ENAMEL);
        });
        pose.popPose();
    }

    private void dog(PoseStack pose, SubmitNodeCollector collector, int light, boolean copper) {
        pose.pushPose();
        pose.translate(copper ? 1.5F : 14.5F, 6, 1.5F);
        float travel = copper == brass ? turn : 0;
        pose.rotateDegrees(Axis.YP, travel * (copper ? 90F : -90F));
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, -.62F, .08F, 1.1F, .62F, .78F, 5.55F,
                    copper ? 0xFFCC814E : 0xFF578C85, 0xFF354557, 0xFF1C2A3A);
            LiquidMesh.volume(m, out, light, -.77F, .14F, 4.6F, .77F, .94F, 5.62F,
                    copper ? COPPER : ENAMEL, 0xFF405564, 0xFF142534);
            if (close) LiquidMesh.cap(m, out, light, -.24F, .8F, 1.6F, .24F, 3.7F, 0xFF232D37);
        });
        pose.popPose();
    }

    private static void numeral(PoseStack.Pose m, VertexConsumer out, int light, float x, int n, int ink) {
        if (n < 10) {
            digit(m, out, light, x - .72F, n == 0 ? 10 : n, ink);
        } else {
            digit(m, out, light, x - 1.68F, n / 10, ink);
            digit(m, out, light, x + .24F, n % 10, ink);
        }
    }

    private static void digit(PoseStack.Pose m, VertexConsumer out, int light, float x, int n, int ink) {
        float u = (n % 4 * 4) / 16F;
        float v = (n / 4 * 5) / 16F;
        for (int i = 0; i < 4; i++) {
            boolean left = i < 2, lower = i == 1 || i == 2;
            out.addVertex(m, left ? x : x + 1.44F, 12.035F, lower ? 15.7F : 13.3F)
                    .setColor(ink).setUv(u + (left ? .01F : 2.99F) / 16F, v + (lower ? 4.99F : .01F) / 16F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(m, 0, 1, 0);
        }
    }
}
