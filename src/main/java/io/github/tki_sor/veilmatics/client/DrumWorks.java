package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import io.github.tki_sor.veilmatics.simulation.PressureBank;

/// The lifted bell is a direct reading: each rib covers one paid stroke.
/// The two poppets have opposite travel on intake and release.
final class DrumWorks {
    private static final int TIN=0xffaabec6, DARK=0xff20313b, STEEL=0xff5a737e;
    private static final int HONEY=0xffefbf73, COPPER=0xffbb7141, BRONZE=0xff723f29;
    private static final int CREAM=0xfff5edce, JADE=0xff6ed9bf;

    private DrumWorks() {}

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
        var bank=PressureBank.read(s.recipe);
        float drift=1-s.phase;
        float fraction=s.active ? drift*drift*(s.boosted?-1:1) : 0;
        float lift=Math.clamp(bank.strokes()+fraction,0,PressureBank.SLOTS);
        float crown=4.8f+.98f*lift;
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,sink)->{
            int light=s.lightCoords;
            if (eye.y()>15.98f) {
                // A held charge shows its real detent, not a permanent
                // admission light after the last pressure change.
                var lens=(s.active && s.phase < 1 ? RunLight.WORK
                        : bank.strokes() == PressureBank.SLOTS ? RunLight.FULL
                        : bank.strokes() > 0 ? RunLight.IDLE : RunLight.OFF).still();
                LiquidMesh.cap(pose,sink,lens.light(light),6.35f,15.98f,7.03f,9.65f,8.97f,lens.top());
            }
            if (d2>30*30) {
                LiquidMesh.solid(eye,pose,sink,light,3.2f,3.65f,3.2f,12.8f,crown,12.8f,TIN,STEEL,DARK);
            } else {
                LiquidMesh.solid(eye,pose,sink,light,4.25f,3.8f,4.25f,11.75f,crown,11.75f,TIN,DARK,DARK);
                for(int i=0;i<bank.strokes();i++) {
                    float y=4.72f+.98f*i;
                    float top=Math.min(y+.74f,crown-.06f);
                    if(top<=y) continue;
                    boolean high=bank.expanded(i);
                    int tip=high ? HONEY : TIN, side=high ? COPPER : STEEL, shadow=high ? BRONZE : DARK;
                    LiquidMesh.solid(eye,pose,sink,light,3.12f,y,4.13f,12.88f,top,11.87f,tip,side,shadow);
                    LiquidMesh.solid(eye,pose,sink,light,4.13f,y,3.12f,11.87f,top,4.13f,tip,side,shadow);
                    LiquidMesh.solid(eye,pose,sink,light,4.13f,y,11.87f,11.87f,top,12.88f,tip,side,shadow);
                }
            }
            LiquidMesh.solid(eye,pose,sink,light,3.16f,crown,3.84f,12.84f,crown+.87f,12.16f,CREAM,HONEY,BRONZE);
            LiquidMesh.solid(eye,pose,sink,light,3.84f,crown,3.16f,12.16f,crown+.87f,3.84f,CREAM,HONEY,BRONZE);
            LiquidMesh.solid(eye,pose,sink,light,3.84f,crown,12.16f,12.16f,crown+.87f,12.84f,CREAM,HONEY,BRONZE);
            LiquidMesh.solid(eye,pose,sink,light,6.6f,crown+.87f,6.6f,9.4f,14.6f,9.4f,TIN,STEEL,DARK);
            LiquidMesh.solid(eye,pose,sink,light,6.76f,crown+.24f,1.83f,9.24f,crown+.82f,3.16f,CREAM,JADE,DARK);
            if (d2>24*24) return;
            for (int i=0;i<2;i++) {
                float x=i==0 ? 5.2f : 10.8f;
                float shift=s.active && s.boosted==(i==0) ? 1.18f*(float)Math.sin(s.phase*Math.PI) : 0;
                LiquidMesh.solid(eye,pose,sink,light,x-.34f,2.25f,1.09f,x+.34f,4.36f+shift,1.77f,TIN,STEEL,DARK);
                LiquidMesh.solid(eye,pose,sink,light,x-.74f,4.36f+shift,.7f,x+.74f,5+shift,2.16f,
                        CREAM,i==0 ? COPPER : JADE,DARK);
            }
            float x=5+3*s.mode;
            LiquidMesh.solid(eye,pose,sink,light,x-.88f,2.02f,.09f,x+.88f,3.11f,.81f,CREAM,s.mode==2?HONEY:JADE,DARK);
        });
        poses.popPose();
    }
}
