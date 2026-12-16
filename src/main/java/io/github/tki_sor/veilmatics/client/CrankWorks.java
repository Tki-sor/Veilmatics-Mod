package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import com.mojang.blaze3d.vertex.VertexConsumer;

/// A slider and connecting rod on each side of the quartered crank.
/// Nothing here free-runs. The angular displacement is a receipt for
/// finished strokes, including simultaneous work behind a fork.
final class CrankWorks {
    private static final int TIN=0xffaabec6, DARK=0xff20313b, STEEL=0xff5a737e;
    private static final int HONEY=0xffefbf73, COPPER=0xffbb7141, BRONZE=0xff723f29;
    private static final int CREAM=0xfff5edce, JADE=0xff6ed9bf;

    private CrankWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double d2 = s.blockPos.distToCenterSqr(camera.pos);
        if (d2 > 56*56) return;
        var eye = SolidView.facing(camera.pos.x-s.blockPos.getX()-.5, camera.pos.y-s.blockPos.getY()-.5,
                camera.pos.z-s.blockPos.getZ()-.5, s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f,0,.5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f,.0625f,.0625f);
        poses.translate(-8,0,-8);
        float angle = (float)Math.toRadians(s.shaftAngle);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose,sink) -> {
            int light = s.lightCoords;
            int shaft = s.outlets & 7, inlet = s.outlets >>> 3 & 7;
            seat(eye,pose,sink,light,shaft,true);
            if (inlet != shaft) seat(eye,pose,sink,light,inlet,false);
            // The pair of valve covers remain visible above the drive even
            // where individual push rods are too small to draw.
            if (eye.y() > 14.86) {
                var lens = s.pilot;
                for (int i = 0; i < 2; i++) {
                    float x = i == 0 ? 4f : 12f;
                    LiquidMesh.cap(pose,sink,lens.light(light),x-1.09f,14.86f,9.52f,x+1.09f,11.4f,lens.top());
                }
            }
            boolean coarse = d2 > 26 * 26;
            if (coarse) {
                LiquidMesh.solid(eye,pose,sink,light,3.5f,3.5f,1.84f,12.5f,12.5f,3.5f,HONEY,BRONZE,DARK);
                LiquidMesh.solid(eye,pose,sink,light,3,3,6,13,11,10,TIN,STEEL,DARK);
                return;
            }
            // The pins are 90 degrees apart, so one never sits on a
            // dead centre while the other cylinder is changing over.
            for (int i = 0; i < 2; i++) {
                float axis = i == 0 ? 4f : 12f;
                float crank = angle + i * 1.5707963f;
                float dx = (float)Math.sin(crank) * 1.35f;
                float py = 5f + (float)Math.cos(crank) * 1.35f;
                float reach = (float)Math.sqrt(3.8f * 3.8f - dx * dx);
                float head = py + reach;
                float pin = axis + dx;
                var rod = pose.copy();
                float c = reach / 3.8f, sn = dx / 3.8f;
                rod.translate(pin,py,7.3f);
                rod.rotate(Axis.ZP, (float)Math.asin(sn));
                double ex = eye.x() - pin, ey = eye.y() - py;
                var frame = new SolidView(ex*c+ey*sn,-ex*sn+ey*c,eye.z()-7.3);
                LiquidMesh.solid(frame,rod,sink,light,-.44f,0,-.44f,.44f,3.8f,.44f,TIN,STEEL,DARK);
                LiquidMesh.solid(eye,pose,sink,light,pin-.65f,py-.65f,6.56f,pin+.65f,py+.65f,8.83f,CREAM,COPPER,BRONZE);
                LiquidMesh.solid(eye,pose,sink,light,axis-.82f,head-.46f,6.1f,axis+.82f,head+.46f,8.64f,HONEY,COPPER,BRONZE);
                LiquidMesh.solid(eye,pose,sink,light,axis-.39f,head+.46f,6.98f,axis+.39f,11.68f,7.71f,CREAM,TIN,STEEL);
                LiquidMesh.solid(eye,pose,sink,light,axis-.6f,13.72f,7.1f,axis+.6f,14.55f+(head-7.25f)*.36f,8.3f,
                        s.pilot.top(), COPPER, BRONZE);
            }
            double ox = eye.x()-8, oy = eye.y()-8;
            float sn = (float)Math.sin(angle), c = (float)Math.cos(angle);
            var wheel = pose.copy();
            wheel.translate(8,8,2.68f);
            wheel.rotate(Axis.ZP,angle);
            var local = new SolidView(ox*c+oy*sn,-ox*sn+oy*c,eye.z()-2.68);
            // The cast rim itself is stationary geometry. The spokes and
            // the off-centre balance block are the only rotating iron.
            LiquidMesh.solid(local,wheel,sink,light,-.55f,-4.5f,-.44f,.55f,4.5f,.44f,TIN,STEEL,DARK);
            LiquidMesh.solid(local,wheel,sink,light,-4.5f,-.54f,-.45f,4.5f,.54f,.45f,TIN,STEEL,DARK);
            LiquidMesh.solid(local,wheel,sink,light,-1.49f,2.88f,-.73f,1.49f,4.31f,.66f,CREAM,JADE,STEEL);
            LiquidMesh.solid(local,wheel,sink,light,-.9f,-2.25f,-.83f,.9f,-1.11f,.68f,HONEY,COPPER,BRONZE);
            if (d2 > 18*18) return;
            if (eye.y()>14.47) {
                LiquidMesh.cap(pose,sink,light,6.66f,14.49f,6.16f,9.34f,11.53f,DARK);
                if (s.level>0) LiquidMesh.cap(pose,sink,light,6.89f,14.51f,6.6f,9.11f,6.6f+s.level*4.54f,JADE);
            }
            if (s.boosted && s.phase < 1) {
                float y = (float)Math.sin(s.phase * Math.PI) * .69f;
                LiquidMesh.solid(eye,pose,sink,light,7.13f,12.8f,12.8f,8.87f,13.48f+y,14.58f,CREAM,COPPER,BRONZE);
            }
        });
        poses.popPose();
    }

    /// The outer cap follows the configured face, not the casing.
    private static void seat(SolidView eye, PoseStack.Pose pose, VertexConsumer sink,
                             int light, int face, boolean shaft) {
        float r = shaft ? 2.15f : 2.57f;
        float inner = shaft ? 2.4f : 1.96f;
        float min = (face & 1) == 0 ? .02f : 16 - inner;
        float max = (face & 1) == 0 ? inner : 15.98f;
        float a = 8-r, b = 8+r;
        int top = shaft ? TIN : HONEY, skin = shaft ? STEEL : COPPER;
        switch (face >> 1) {
            case 0 -> LiquidMesh.solid(eye,pose,sink,light,a,min,a,b,max,b,top,skin,DARK);
            case 1 -> LiquidMesh.solid(eye,pose,sink,light,a,a,min,b,b,max,top,skin,DARK);
            case 2 -> LiquidMesh.solid(eye,pose,sink,light,min,a,a,max,b,b,top,skin,DARK);
        }
    }
}
