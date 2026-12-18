package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.*;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// An open double-roll mill: the hopper and bearing housing are baked.
/// Exposed toothed cheeks and two real, independently routed chutes share
/// one submission. A stopped or empty station never invents falling ore.
final class HeavyCrusherWorks {
    private static final int IRON=0xff97a8aa, STEEL=0xff566c74, SH=0xff2b3b43, COPPER=0xffbb865f, BRONZE=0xff82573e;
    static int joints(Level l,BlockPos p,Direction front){
        int mask=0;var here=l.getBlockState(p);
        for(int i=0;i<4;i++){
            var q=p.relative(front);
            if(ChunkView.loaded(l,q)){
                var s=l.getBlockState(q);
                if(s.getBlock() instanceof OreCrusherBlock && s.getValue(OreCrusherBlock.TRAINED)
                    &&(s.getBlock() instanceof CrusherRollBlock && s.getValue(OreCrusherBlock.FACING)==front.getOpposite()
                    || here.getBlock() instanceof CrusherRollBlock && here.getValue(OreCrusherBlock.FACING)==front))
                    mask|=1<<i;
            }
            front=front.getClockWise();
        }
        return mask;
    }
    private static SolidView yaw(SolidView e,float degrees){double a=Math.toRadians(degrees),c=Math.cos(a),s=Math.sin(a);return new SolidView(e.x()*c-e.z()*s,e.y(),e.x()*s+e.z()*c);}
    private static SolidView roll(SolidView e,float degrees){double a=Math.toRadians(degrees),c=Math.cos(a),s=Math.sin(a);return new SolidView(e.x()*c+e.y()*s,e.y()*c-e.x()*s,e.z());}
    static void load(VesselRenderer.State s,DeckIcons icons,Level l,boolean near){
        var feed=near?OreCrusherBlock.Feed.read(s.recipe):null;
        s.retired=feed==null||s.mode==ProcessBuffer.NO_STOCK?null:icons.icon(feed.input,l);
        s.reclaimed=feed==null||!s.ejecting?null:icons.icon(feed.product(),l);
        s.spare=feed!=null&&feed.ore()&&s.ejecting?icons.icon(net.minecraft.world.item.Items.SAND,l):null;
    }
    static void submit(VesselRenderer.State s,PoseStack ps,SubmitNodeCollector out,CameraRenderState cam){
        var eye=SolidView.facing(cam.pos.x-s.blockPos.getX()-.5,cam.pos.y-s.blockPos.getY()-.5,cam.pos.z-s.blockPos.getZ()-.5,s.facing.getStepX(),s.facing.getStepZ());
        boolean near=s.blockPos.distToCenterSqr(cam.pos)<25*25;
        var feed=OreCrusherBlock.Feed.read(s.recipe);
        float alpha=s.active&&!WorkshopMotion.reduced()?Math.clamp(s.time/PowerWindow.TICKS,0,1):1;
        float target=s.ejecting?1:s.phase;float pass=s.active?Math.clamp(target-(1-alpha)*PowerWindow.TICKS/OreCrusherBlock.CYCLE,0,1):target;
        ps.pushPose();ps.translate(.5,0,.5);ps.rotateDegrees(Axis.YP,switch(s.facing){case EAST->-90;case SOUTH->180;case WEST->90;default->0;});ps.scale(.0625f,.0625f,.0625f);ps.translate(-8,0,-8);
        out.submitCustomGeometry(ps,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            for(int d=0;d<4;d++)if((s.band & 1<<d)!=0){
                // Meet the neighbouring girder at the boundary; never cross a corner diagonally.
                var q=p.copy();q.translate(8,0,8);float a=-90f*d;q.rotateDegrees(Axis.YP,a);var e=yaw(eye.relativeTo(8,0,8),a);
                solid(e,q,v,s.lightCoords,-2.65f,2.15f,-8,2.65f,3.36f,-5.13f,STEEL,SH,SH);
                solid(e,q,v,s.lightCoords,-.86f,3.45f,-8,.86f,4.67f,-4.55f,COPPER,BRONZE,SH);
            }
            for(int side=0;side<2;side++){
                float x=side==0?5.05f:10.95f;
                float spin=(side==0?-1:1)*pass*360;
                if(near) for(int row=0;row<5;row++){
                    float z=2.7f+2.24f*row+side*.91f;
                    for(int k=0;k<6;k++){
                        float a=spin+k*60+(row%2)*17+side*30;
                        // At the top, the left drum goes east and the right goes west.
                        var q=p.copy();q.translate(x,7.65f,z);q.rotateDegrees(Axis.ZP,a);var e=roll(eye.relativeTo(x,7.65f,z),a);
                        solid(e,q,v,s.lightCoords,-.36f,1.57f,-.38f,.47f,3.10f,.38f,IRON,STEEL,SH);
                    }
                } else {
                    solid(eye,p,v,s.lightCoords,x-.64f,9.38f,2.3f,x+.64f,10.26f,13.05f,IRON,STEEL,SH);
                }
                if(near){
                    var q=p.copy();q.translate(x,7.61f,14.12f);q.rotateDegrees(Axis.ZP,spin+side*30);var e=roll(eye.relativeTo(x,7.61f,14.12f),spin+side*30);
                    for(int j=0;j<3;j++){var tooth=q.copy();tooth.rotateDegrees(Axis.ZP,j*60);var ge=roll(e,j*60);
                        solid(ge,tooth,v,s.lightCoords,-.37f,-2.35f,.1f,.37f,2.35f,.62f,COPPER,BRONZE,SH);}
                    solid(e,q,v,s.lightCoords,-.68f,-.68f,.62f,.68f,.68f,.93f,IRON,STEEL,SH);
                }
            }
            chute(s,p,v,eye,Port.product(s.outlets),false);
            chute(s,p,v,eye,Port.residue(s.outlets),true);
            if(feed==null||s.mode==ProcessBuffer.NO_STOCK)return;
            int stone=switch(feed){case COPPER->0xffb98062;case IRON->0xffbfaa9b;case STONE->0xff819396;case GRAVEL->0xffadaa97;};
            if(!s.ejecting || pass<.72f){
                if(s.retired!=null)return;
                float drop=Math.clamp((pass-.18f)/.54f,0,1),r=1.03f-.49f*drop;
                float y=11.8f-3.47f*drop;
                solid(eye,p,v,s.lightCoords,8-r,y,7.4f-r,8+r,y+r*1.4f,7.4f+r,stone,STEEL,SH);
            } else if(near && s.reclaimed==null){
                fragment(s,p,v,eye,Port.product(s.outlets),Math.clamp((pass-.68f)/.32f,0,1),stone);
                if(feed.ore())fragment(s,p,v,eye,Port.residue(s.outlets),Math.clamp((pass-.74f)/.26f,0,1),0xffd0b68d);
            }
        });
        if(feed!=null && s.mode!=ProcessBuffer.NO_STOCK){
            if((!s.ejecting||pass<.72f)&&s.retired!=null){
                float d=Math.clamp((pass-.18f)/.54f,0,1);
                part(feed.input,s.retired,ps,out,s.lightCoords,8,11.05f-3.73f*d,7.4f,3.6f-1.52f*d);
            } else if(s.ejecting&&pass>=.72f){
                if(s.reclaimed!=null)runout(feed.product(),s.reclaimed,Port.product(s.outlets),Math.clamp((pass-.68f)/.32f,0,1),ps,out,s.lightCoords,2.13f,-.55f);
                if(s.spare!=null)runout(net.minecraft.world.item.Items.SAND,s.spare,Port.residue(s.outlets),Math.clamp((pass-.74f)/.26f,0,1),ps,out,s.lightCoords,1.76f,1.15f);
            }
        }
        ps.popPose();
    }
    private static void part(net.minecraft.world.item.Item item,net.minecraft.client.renderer.item.ItemStackRenderState model,PoseStack ps,SubmitNodeCollector out,int light,float x,float y,float z,float span){
        ps.pushPose();ps.translate(x,y,z);CarriedPart.bed(model,ps,out,light,span,span,CarriedPart.upright(item,model));ps.popPose();
    }
    private static void runout(net.minecraft.world.item.Item item,net.minecraft.client.renderer.item.ItemStackRenderState model,Port o,float t,PoseStack ps,SubmitNodeCollector out,int light,float span,float lane){
        float x=8+o.x*7.5f*t-o.z*lane,y=4.12f+o.y*3.65f*t-1.60f*t,z=8+o.z*7.5f*t+o.x*lane;
        part(item,model,ps,out,light,x,y,z,span);
    }
    private static void chute(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView eye,Port o,boolean fines){
        float w=fines?1.17f:2.03f;int col=fines?BRONZE:STEEL,l=s.lightCoords;
        if(o.y!=0){
            float off=fines?11.15f:5.95f;float lo=o.y>0?3.9f:.03f,hi=o.y>0?10f:4.0f;
            for(int i=-1;i<=1;i+=2)solid(eye,p,v,l,off+i*w-.18f,lo,8-w,off+i*w+.18f,hi,8+w,col,SH,SH);
            return;
        }
        float a=o==Port.RIGHT?-90:o==Port.LEFT?90:o==Port.REAR?180:0;
        var q=p.copy();q.translate(8,4.28f,8);q.rotateDegrees(Axis.YP,a);q.rotateDegrees(Axis.XP,-17);
        var e=yaw(eye.relativeTo(8,4.28f,8),a).pitched(-17);float side=fines?1.15f:-.55f;
        solid(e,q,v,l,side-w,-.28f,-8.0f,side+w,0,-.89f,col,SH,SH);
        for(int i=-1;i<=1;i+=2)solid(e,q,v,l,side+i*w-.18f,0,-8.0f,side+i*w+.18f,.82f,-.9f,IRON,col,SH);
    }
    private static void fragment(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView eye,Port o,float t,int color){
        float x=8+o.x*7.6f*t,y=4.05f+o.y*3.65f*t-1.4f*t,z=8+o.z*7.6f*t;
        solid(eye,p,v,s.lightCoords,x-.45f,y,z-.38f,x+.46f,y+.48f,z+.43f,color,STEEL,SH);
    }
}
