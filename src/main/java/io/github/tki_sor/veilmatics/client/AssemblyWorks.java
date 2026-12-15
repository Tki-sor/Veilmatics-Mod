package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;

/// A clamping arm and a second placement arm share a fixed die. The clutch follows
/// server-paid work. An idle table has no moving links, orbit, light chase or output.
final class AssemblyWorks {
    private static final int GOLD = 0xFFFFCC78, COPPER = 0xFFC06E3B, DARK = 0xFF192A3B;
    private static final int STEEL = 0xFF66889A, PEARL = 0xFFD6EADB, INK = 0xFF101E2B;
    private static final int MINT = 0xFF64E1C3, LILAC = 0xFFCBABFF, VIOLET = 0xFF725997;
    private static final int BLOCKED = 0xFFFF633D;

    private AssemblyWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        boolean detail = distance < 18 * 18;
        boolean near = distance < 34 * 34;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case SOUTH -> 180f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            var table = new Table(pose, pose.copy(), sink, s.lightCoords);
            table.indicators(s, near);
            table.arm(AssemblyMotion.arm(false, s.phase), false, near, detail);
            table.arm(AssemblyMotion.arm(true, s.phase), true, near, detail);
            if (s.active && near) table.place(s, detail);
        });
        poses.popPose();
    }

    private record Table(PoseStack.Pose pose, PoseStack.Pose scratch, VertexConsumer sink, int light) {
        /// All positions are centres in the same 16-unit space as the baked shoulders.
        private void box(float x, float y, float z, float w, float h, float d, int top, int sides) {
            LiquidMesh.volume(pose, sink, light, x-w/2, y-h/2, z-d/2, x+w/2, y+h/2, z+d/2, top, sides, INK);
        }

        private void lamp(float x, float y, float z, float w, float h, float d, int rgb, int glow) {
            LiquidMesh.volume(pose, sink, LightCoordsUtil.lightCoordsWithEmission(light, glow),
                    x-w/2, y-h/2, z-d/2, x+w/2, y+h/2, z+d/2, rgb, rgb, DARK);
        }

        private void link(float x, float z, float x2, float z2, float y, int plate, boolean detail) {
            scratch.set(pose);
            scratch.translate(x,y,z);
            scratch.rotate(Axis.YP, (float) Math.atan2(x2-x, z2-z));
            LiquidMesh.volume(scratch, sink, light, -.67f,0,0, .67f,1.02f,AssemblyMotion.LINK, plate,STEEL,DARK);
            if (detail) {
                LiquidMesh.cap(scratch, sink, light, -.45f,1.035f,.77f,.36f,3.37f,DARK);
                LiquidMesh.cap(scratch, sink, light, -.34f,1.051f,.92f,-.12f,3.23f,GOLD);
            }
        }

        private void arm(AssemblyMotion.Arm arm, boolean right, boolean near, boolean detail) {
            float sx = arm.anchorX(), sz = AssemblyMotion.SHOULDER_Z;
            float ex = arm.elbowX(), ez = arm.elbowZ();
            float x = arm.jawX(), y = arm.jawY(), z = arm.jawZ();
            int top = right ? PEARL : GOLD, metal = right ? STEEL : COPPER;
            link(sx,sz,ex,ez,11.91f,top,detail);
            link(ex,ez,x,z,10.34f,top,detail);
            box(ex,11.60f,ez,2.09f,3.37f,2.09f,metal,DARK);
            box(x,10.63f,z,1.61f,2.22f,1.78f,top,metal);
            if (!near) return;
            box(sx,12.52f,sz,1.87f,1.65f,1.87f,metal,DARK);
            box(ex,13.25f,ez,1.58f,.58f,1.61f,top,metal);
            box(x,(y+9.55f)/2,z,.65f,9.55f-y,.74f,PEARL,STEEL);
            box(x,y+.22f,z,1.35f,.56f,1.11f,top,metal);
            if (!detail) return;
            box(sx,13.46f,sz,1.13f,.29f,1.17f,PEARL,STEEL);
            box(ex,13.62f,ez,.82f,.31f,.82f,STEEL,DARK);
            for (int i = -1; i <= 1; i += 2) {
                box(x,y-.24f,z+i*.64f,.68f,.71f,.34f,top,metal);
            }
        }

        private void place(VesselRenderer.State s, boolean detail) {
            float p = s.phase;
            if (p <= .01f || p >= .987f) return;
            float edge = s.ejecting ? AssemblyMotion.discharge(p) : 0;
            float press = AssemblyMotion.joint(p);
            var side = Port.product(s.outlets);
            float x = 8 + side.x * 6.42f * edge;
            float y = 6.06f + .62f * (1 - press) + edge * (side.y > 0 ? 8.11f : side.y < 0 ? -5.71f : .77f);
            float z = 6.26f + (1.74f + side.z * 6.47f) * edge;
            int family = s.recipe;
            boolean crystal = family == 1 || family == 4;
            boolean iron = family == 2 || family == 6;
            boolean split = s.quartet && p > .51f;
            int upper = crystal ? LILAC : iron ? PEARL : GOLD;
            int sideColor = crystal ? VIOLET : iron ? STEEL : COPPER;
            // The four-die operation uses an actual charged cell, not four fake grid draws.
            box(x,y-.30f,z,3.10f,.48f,2.93f,STEEL,DARK);
            if (split) {
                for (int i = 0; i < 4; i++)
                    box(x+(i%2-.5f)*1.46f,y+.18f,z+(i/2-.5f)*1.32f,1.15f,.51f,1.04f,LILAC,VIOLET);
                if (edge > 0) {
                    var empty = Port.residue(s.outlets);
                    box(8+empty.x*6.36f*edge, 8.21f+empty.y*6.7f*edge,
                            10.02f + (empty.z*6.41f - 2.02f)*edge,1.47f,.69f,1.01f,PEARL,STEEL);
                }
            } else {
                box(x,y+.13f,z,2.53f,.46f,2.18f,p < .45f ? PEARL : upper,p < .45f ? STEEL : sideColor);
            }
            if (!detail) return;
            if (crystal && p < .61f) {
                float down = CellMotion.eased(p, .12f, .46f);
                float height = 10.33f - 3.68f * down;
                box(8,height,6.26f,1.13f,1.38f,1.13f,LILAC,VIOLET);
                lamp(8,height+.67f,6.26f,.72f,.31f,.67f,0xFFF4DEFF,6);
            }
            if (press > .02f) {
                // Only during contact: four etched arcs lead into the die.
                for (int i = 0; i < 4; i++) {
                    scratch.set(pose);
                    scratch.translate(8,5.51f,6.26f);
                    scratch.rotate(Axis.YP, (i + p * 2f) * 1.5707964f);
                    int tint = LightCoordsUtil.lightCoordsWithEmission(light, Math.round(press*9));
                    LiquidMesh.cap(scratch, sink, tint, -1.61f,0,2.43f,1.63f,2.83f,crystal ? LILAC : MINT);
                    LiquidMesh.cap(scratch, sink, tint, -.27f,0,2.90f,.27f,3.35f,PEARL);
                }
            }
        }

        private void indicators(VesselRenderer.State s, boolean near) {
            switch (s.mode) {
                case ProcessBuffer.RUNNING -> {
                    lamp(8,7.96f,11.45f,3.33f,.34f,.67f,s.quartet ? LILAC : MINT,7);
                    if (s.boosted) lamp(8,8.03f,12.45f,2.50f,.45f,.52f,MINT,7);
                }
                case ProcessBuffer.JAMMED -> {
                    lamp(8,8.14f,11.51f,3.65f,.79f,.89f,BLOCKED,10);
                    if (!near) return;
                    var path = Port.blocked(s.outlets);
                    for (int i = -1; i <= 1; i++) {
                        float x = 8 + path.x * 7.17f + (path.x == 0 ? i*1.50f : 0);
                        float z = 8 + path.z * 7.13f + (path.x != 0 ? i*1.50f : 0);
                        lamp(x, path.y > 0 ? 12.87f : path.y < 0 ? 6.64f : 7.82f,z,
                                .78f,path.y != 0 ? .73f : 2.25f,.81f,BLOCKED,9);
                    }
                }
                case ProcessBuffer.UNPOWERED -> {
                    for (float x = 3; x <= 13; x += 10)
                        lamp(x,13.94f,12.5f,1.53f,.55f,1.43f,GOLD,9);
                }
                case ProcessBuffer.NO_STOCK -> lamp(8,7.93f,11.43f,1.49f,.36f,.64f,STEEL,2);
                case ProcessBuffer.PAUSED -> {
                    lamp(7.36f,8,11.5f,.66f,.47f,.92f,PEARL,4);
                    lamp(8.64f,8,11.5f,.66f,.47f,.92f,PEARL,4);
                }
            }
        }
    }
}
