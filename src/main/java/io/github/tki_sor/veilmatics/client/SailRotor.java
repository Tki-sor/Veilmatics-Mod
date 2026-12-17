package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Three deep sails nest into the back plate when the wind head has no work.
/// Each foil runs in a separate channel: no elastic texture stretching. From
/// below, the one ochre tip marks a complete turn of the entire mechanism.
final class SailRotor {
    static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/foldwing_sails.png");
    private static final KineticSkin ROOT = cut(0, 0, 6, 8);
    private static final KineticSkin MIDDLE = cut(6, 0, 12, 8);
    private static final KineticSkin BEARING = cut(12, 0, 16, 4);
    private static final KineticSkin BAND = cut(12, 4, 16, 8);
    private static final KineticSkin JADE = cut(0, 8, 6, 14);
    private static final KineticSkin OCHRE = cut(6, 8, 12, 14);
    private static final KineticSkin EDGE = cut(0, 14, 6, 16);
    private static final KineticSkin RAIL = cut(12, 8, 16, 12);
    private static final KineticSkin RIVET = cut(12, 12, 16, 16);

    private SailRotor() {}

    /// Installed ribs meet at shared edges; the skin is pitched along its
    /// radius, with one cloth deck or three individual copper shutters.
    static void assembled(PoseStack.Pose pose,VertexConsumer sink,HydroKinetics.State state){
        var plan=state.sail;int light=state.lightCoords;
        double th=state.turns*Math.TAU,c=Math.cos(th),s=Math.sin(th);
        var eye=new SolidView(state.eye.x()*c+state.eye.y()*s,state.eye.y()*c-state.eye.x()*s,state.eye.z());
        box(pose,sink,light,eye,-1.3f,-1.3f,5,1.3f,1.3f,16,BAND,BEARING);
        box(pose,sink,light,eye,-3,-3,14.5f,3,3,17.4f,BEARING,BAND);
        long cells=plan.cells();
        for(long rest=cells;rest!=0;rest&=rest-1){
            int i=Long.numberOfTrailingZeros(rest),x=i%7-3,y=i/7-3;float a=x*16,b=y*16;
            boolean metal=(plan.louvers()&(1L<<i))!=0;
            boolean radial=Math.abs(x)>Math.abs(y);
            // A two-pixel spar reaches into each neighbour, rather than
            // leaving isolated floating sheets at the corners of a bent sail.
            for(int j=0;j<4;j++){
                int dx=(j==0?1:j==1?-1:0),dy=(j==2?1:j==3?-1:0);int nx=x+dx,ny=y+dy;
                if((nx!=0||ny!=0)&&(cells&io.github.tki_sor.veilmatics.simulation.SailPlan.bit(nx,ny))==0)continue;
                float a2=a+dx*(nx==0&&ny==0?16:8),b2=b+dy*(nx==0&&ny==0?16:8);
                box(pose,sink,light,eye,Math.min(a,a2)-.65f,Math.min(b,b2)-.65f,14,Math.max(a,a2)+.65f,Math.max(b,b2)+.65f,15.4f,BEARING,ROOT);
            }
            if((plan.trim()&(1L<<i))!=0){
                box(pose,sink,light,eye,a-2.7f,b-2.7f,14.6f,a+2.7f,b+2.7f,17.6f,BEARING,BEARING);
                box(pose,sink,light,eye,a-1.1f,b-1.1f,17.6f,a+1.1f,b+1.1f,18.2f,BAND,ROOT);
                continue;
            }
            var tint=metal?OCHRE:MIDDLE;
            if(state.far){
                box(pose,sink,light,eye,a-6.8f,b-6.8f,15.5f,a+6.8f,b+6.8f,17,metal?BAND:EDGE,tint);
            }else if(metal){
                for(int j=0;j<3;j++){
                    float inset=-6.7f+4.9f*j,z=15.6f+.45f*j;
                    float x0=radial?a-6.8f:a+inset,y0=radial?b+inset:b-6.8f;
                    box(pose,sink,light,eye,x0,y0,z,radial?a+6.8f:x0+3.9f,radial?y0+3.9f:b+6.8f,z+.65f,ROOT,OCHRE);
                }
            }else{
                box(pose,sink,light,eye,a-6.9f,b-6.9f,15.5f,a+6.9f,b+6.9f,16.2f,EDGE,MIDDLE);
                // A translucent-looking broad weave is from the established
                // ivory atlas, bordered only on the leading edge.
                if(radial)box(pose,sink,light,eye,a-7,b-7,15.3f,a+7,b-5.9f,16.7f,BAND,ROOT);
                else box(pose,sink,light,eye,a-7,b-7,15.3f,a-5.9f,b+7,16.7f,BAND,ROOT);
            }
        }
    }

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State state) {
        int light = state.lightCoords;
        float reach = state.extension * 5.75f;
        double theta = state.turns * Math.TAU;
        double c = Math.cos(theta), s = Math.sin(theta);
        double x = state.eye.x() * c + state.eye.y() * s;
        double y = state.eye.y() * c - state.eye.x() * s;
        var eye = new SolidView(x, y, state.eye.z());
        var blade = pose.copy();
        for (int i = 0; i < 3; i++) {
            var tip = i == 0 ? OCHRE : JADE;
            if (state.far) {
                box(blade, sink, light, eye, -1.67f, 1.15f, 4.62f, 1.35f, 5.5f + reach * 2, 6.34f, EDGE, MIDDLE);
                box(blade, sink, light, eye, -1.12f, 5.5f + reach * 2, 5f, 1.84f, 7.58f + reach * 2, 6.8f, tip, tip);
            } else {
                // Broad ivory leading edge, a hollow cheek and a striped tip.
                box(blade, sink, light, eye, -1.72f, 1.45f, 4.15f, 1.22f, 7.64f, 5.17f, BAND, ROOT);
                box(blade, sink, light, eye, -1.39f, 1.73f + reach, 5.17f, 1.64f, 7.62f + reach, 6.28f, BAND, MIDDLE);
                float slide = 2 * reach;
                box(blade, sink, light, eye, -1.02f, 1.74f + slide, 6.28f, 1.56f, 5.57f + slide, 7.16f, EDGE, ROOT);
                box(blade, sink, light, eye, -.83f, 5.57f + slide, 6.23f, 1.98f, 7.53f + slide, 7.26f, EDGE, tip);
                if (state.close) {
                    box(blade, sink, light, eye, -2.13f, 2.82f, 4.36f, -1.72f, 7.42f, 5.2f, RIVET, BEARING);
                    box(blade, sink, light, eye, -1.62f, 2.25f + reach, 5.26f, -1.39f, 7.43f + reach, 6.23f, RIVET, RAIL);
                    box(blade, sink, light, eye, -.67f, 2.24f + slide, 7.16f, .87f, 3f + slide, 7.49f, RIVET, RIVET);
                }
            }
            blade.rotateDegrees(Axis.ZP, 120);
            double next = -.5 * x + .8660254 * y;
            y = -.5 * y - .8660254 * x;
            x = next;
            eye = new SolidView(x, y, eye.z());
        }
        box(pose, sink, light, eye, -1.76f, -1.76f, 3.57f, 1.76f, 1.76f, 7.35f, RIVET, BEARING);
        box(pose, sink, light, eye, -1.22f, -1.22f, 7.35f, 1.22f, 1.22f, 7.66f, RAIL, BAND);
        var sight = state.live ? JADE : RAIL;
        var lens = (state.live ? RunLight.WORK : RunLight.OFF).still();
        box(pose, sink, lens.light(light), eye, -.90f, -.90f, 7.66f, .90f, .90f, 7.93f, sight, sight);
    }
}
