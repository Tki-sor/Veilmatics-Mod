package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/// A specimen carries one long teal slip; stock for a gripper carries two
/// copper tabs. Both sit in the edge of the moving shoe, not above an item.
final class DispatchPaper {
    private DispatchPaper() {}

    static void dock(DispatchSlip slip, PoseStack poses, SubmitNodeCollector out, int light) {
        if (slip == DispatchSlip.NONE) return;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, mesh) -> draw(slip, pose, mesh, light, 1));
    }

    static void draw(DispatchSlip slip, PoseStack.Pose pose, VertexConsumer out, int light, float pixel) {
        if (slip == DispatchSlip.NONE) return;
        // The belt already submits this strip of the shoe. Leave the other
        // edge untouched, so a stopped shoe still has its unlit indicator.
        float left = -4.14F * pixel, right = -3.12F * pixel;
        float top = .14F * pixel;
        LiquidMesh.cap(pose, out, light, left, .112F*pixel, -1.82F*pixel, right, 1.82F*pixel, 0xff233a40);
        if (slip == DispatchSlip.KIT) {
            LiquidMesh.cap(pose, out, light, left, top, -1.68F*pixel, right, -.32F*pixel, 0xffedb16e);
            LiquidMesh.cap(pose, out, light, left, top, .32F*pixel, right, 1.68F*pixel, 0xffedb16e);
        } else {
            LiquidMesh.cap(pose, out, light, left, top, -1.68F*pixel, right, 1.68F*pixel, 0xff70ddcc);
            LiquidMesh.cap(pose, out, light, left, .17F*pixel, -1.68F*pixel, right, -.92F*pixel, 0xffd2eee2);
        }
    }
}
