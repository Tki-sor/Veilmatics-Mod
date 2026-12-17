package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;

/// A trolley carries a kit, not a cloud of item entities. When two paths
/// converge their remaining run shares one tray and a single visible sample.
final class KitShuttle {
    private KitShuttle() {}

    static void draw(TransferTrayRenderer.State state, PoseStack poses, SubmitNodeCollector out) {
        int light = state.lightCoords;
        for (int pending = state.carriers; pending != 0; pending &= pending - 1) {
            int slot = Integer.numberOfTrailingZeros(pending);
            long route = state.paths[slot];
            int span = (66 - Long.numberOfLeadingZeros(route)) / 3;
            float remaining = Math.min(span, .5F * state.arrival);
            int end = span - (int)Math.ceil(remaining);
            long shared = route >>> (end * 3);
            if (following(state, slot, shared)) continue;

            float x = 0, y = 14.12F, z = 0;
            for (int step = span - 1; step >= end; --step) {
                var side = Direction.from3DDataValue((int)(route >>> (step * 3) & 7) - 1);
                float distance = 16 * Math.min(1, remaining--);
                x += side.getStepX() * distance;
                y += side.getStepY() * distance;
                z += side.getStepZ() * distance;
            }
            if (!state.preview && state.blockPos.getY() + (6 + y) / 16 >= WorkshopCutaway.ceiling() + 1F) continue;
            var eye = state.railEye.relativeTo(x, y, z);
            boolean near = state.near;
            poses.pushPose();
            poses.translate(x, y, z);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, v) -> {
                LiquidMesh.solid(eye, m, v, light, -3.15F, -1.04F, -2.96F, 3.15F, -.08F, 2.96F,
                        0xFF52646B, 0xFF213B46, 0xFF0D212A);
                var lens = RunLight.WORK.still();
                for (int sign = -1; sign <= 1; sign += 2) {
                    float pin = sign * 2.79F;
                    LiquidMesh.solid(eye, m, v, light, pin - .38F, -.49F, -1.49F, pin + .38F, 2.78F, 1.49F,
                            0xFFE3AC65, 0xFFB96A39, 0xFF683D2B);
                    LiquidMesh.solid(eye, m, v, lens.light(light), pin - .39F, 1.01F, -1.52F, pin + .39F, 1.68F, 1.52F,
                            lens.top(), lens.side(), lens.shade());
                }
            });
            if (near && state.icons[slot] != null)
                CarriedPart.bed(state.icons[slot], poses, out, light, 4.75F, 2.06F, false);
            poses.popPose();
        }
    }

    private static boolean following(TransferTrayRenderer.State state, int slot, long shared) {
        for (int earlier = state.carriers & ((1 << slot) - 1); earlier != 0; earlier &= earlier - 1) {
            long path = state.paths[Integer.numberOfTrailingZeros(earlier)];
            int span = (66 - Long.numberOfLeadingZeros(path)) / 3;
            int shift = Math.max(0, span - (int)Math.ceil(.5F * state.arrival)) * 3;
            if ((path >>> shift) == shared) return true;
        }
        return false;
    }
}
