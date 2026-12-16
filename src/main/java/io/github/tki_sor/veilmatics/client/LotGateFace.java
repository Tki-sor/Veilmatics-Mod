package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.LotTicket;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The blade is sprung up while parked. Its brass lip sinks beneath the belt
/// only for an active lot. The left dog follows a real handoff (never wall time).
record LotGateFace(Direction exit, LotTicket order, boolean sampled, float recovery,
                   boolean close, RunLight.Lens lamp) {
    static @Nullable LotGateFace capture(TransportBlockEntity gate, Vec3 camera, boolean loaded,
                                         long now, float partial) {
        var p = gate.getBlockPos();
        double dist = camera.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
        if (dist > 36 * 36) return null;
        var order = gate.ticket();
        float t = Math.clamp((now - gate.receivedAt() + partial) / gate.travelTicks(), 0F, 1F);
        float recoil = !loaded && order.shipped() > 0 ? 1F - t : 0;
        var lamp = order.complete() ? RunLight.FULL.still() : !order.open() ? RunLight.OFF.still()
                : BeltContact.drive(gate, loaded, now, partial);
        return new LotGateFace(TransportBlock.output(gate.getBlockState()), order, gate.lotSampled(),
                recoil * recoil * (3F - 2F * recoil), dist < 18 * 18, lamp);
    }

    void draw(PoseStack pose, SubmitNodeCollector collector, int light, float advance) {
        float throwAmount = Math.max(recovery, advance);
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.rotateDegrees(Axis.YP, 180 - exit.toYRot());
        pose.scale(.0625F, .0625F, .0625F);
        pose.translate(-8, 0, -8);
        final int ink = order.complete() ? 0xffe4be82 : order.open() ? 0xffb3dcd2
                : order.paused() ? 0xffdb9b6d : 0xffc9c9b7;
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            if (!order.open()) {
                float end = order.complete() ? 8.35F + 2.45F * (1 - throwAmount) : 10.8F;
                LiquidMesh.volume(m, out, light, 2.1F, 6.8F, .53F, 13.9F, end, 1.55F,
                        0xFFFFDA8D, 0xFFAF6436, 0xFF5D3023);
                for (int x = 3; x <= 11; x += 4) LiquidMesh.volume(m, out, light, x, end - .77F, .50F,
                        x + 1.8F, end + .03F, 1.58F, 0xFF493932, 0xFF4C362D, 0xFF291E22);
            }
            LiquidMesh.cap(m, out, lamp.light(light), .64F, 10.08F, 3.05F, 2.1F, 4.42F, lamp.top());
            if (!close) return;
            if (sampled) LiquidMesh.cap(m, out, light, 12.1F, 11.65F, 13.17F, 15.35F, 13.59F, 0xFFFECB69);
            float z = 10.4F - 4.2F * throwAmount;
            LiquidMesh.volume(m, out, light, .45F, 9.2F, z, 2.31F, 10.32F, z + 1.5F,
                    0xFFFFD787, 0xFFB76935, 0xFF643A29);
            if (order.high()) LiquidMesh.cap(m, out, light, .7F, 10.04F, 12.36F, 1.95F, 13.12F, 0xffd6784f);
        });
        if (close) {
            pose.translate(13.76F, 11.60F, 8F);
            pose.rotateDegrees(Axis.YP, 90);
            pose.scale(1.48F, 1F, 1.32F);
            collector.submitCustomGeometry(pose, RenderTypes.entitySolid(EnamelType.FIGURES), (m, out) -> {
                int n = order.display();
                for (int i = 0; i < 3; i++) {
                    int place = i == 0 ? 100 : i == 1 ? 10 : 1;
                    EnamelType.digit(m, out, light, (i - 1) * 2.5F - .72F, .02F, 0, n / place % 10, ink);
                }
            });
        }
        pose.popPose();
    }
}
