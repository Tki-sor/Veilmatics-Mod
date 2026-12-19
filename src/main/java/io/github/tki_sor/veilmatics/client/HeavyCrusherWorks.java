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
                float x=side==0?CrusherThroat.LEFT_AXIS:CrusherThroat.RIGHT_AXIS;
                float spin=(side==0?-1:1)*pass*360;
                if(near) for(int row=0;row<CrusherThroat.ROWS;row++){
                    float z=CrusherThroat.FIRST_ROW+CrusherThroat.PITCH*row+side*CrusherThroat.STAGGER;
                    for(int k=0;k<6;k++){
                        float a=spin+k*60+(row%2)*17+side*30;
                        // At the top, the left drum goes east and the right goes west.
                        var q=p.copy();q.translate(x,CrusherThroat.AXIS_Y,z);q.rotateDegrees(Axis.ZP,a);var e=roll(eye.relativeTo(x,CrusherThroat.AXIS_Y,z),a);
                        solid(e,q,v,s.lightCoords,-.36f,1.57f,-CrusherThroat.TOOTH_HALF_WIDTH,.47f,CrusherThroat.TOOTH_RADIUS,CrusherThroat.TOOTH_HALF_WIDTH,IRON,STEEL,SH);
                    }
                } else {
                    solid(eye,p,v,s.lightCoords,x-.64f,9.38f,2.3f,x+.64f,10.26f,13.05f,IRON,STEEL,SH);
                }
                if(near){
                    var q=p.copy();q.translate(x,7.61f,14.12f);q.rotateDegrees(Axis.ZP,spin+side*30);var e=roll(eye.relativeTo(x,7.61f,14.12f),spin+side*30);
                    // Mating twelve-tooth wheels share the paid roll angle; tooth tips
                    // enter the opposing root instead of presenting two independent fans.
                    for(int j=0;j<6;j++){
                        float a=j*30+side*15;
                        var tooth=q.copy();tooth.rotateDegrees(Axis.ZP,a);var ge=roll(e,a);
                        solid(ge,tooth,v,s.lightCoords,-.59f,-2.55f,.10f,.59f,2.55f,.63f,STEEL,SH,SH);
                        solid(ge,tooth,v,s.lightCoords,-.36f,2.42f,.10f,.36f,3.02f,.64f,IRON,STEEL,SH);
                        solid(ge,tooth,v,s.lightCoords,-.36f,-3.02f,.10f,.36f,-2.42f,.64f,IRON,STEEL,SH);
                    }
                    solid(e,q,v,s.lightCoords,-.85f,-.85f,.64f,.85f,.85f,.85f,COPPER,BRONZE,SH);
                    solid(e,q,v,s.lightCoords,-.51f,-.51f,.85f,.51f,.51f,1.04f,IRON,STEEL,SH);
                }
            }
            chute(s,p,v,eye,Port.product(s.outlets),false);
            chute(s,p,v,eye,Port.residue(s.outlets),true);
            if(feed==null||s.mode==ProcessBuffer.NO_STOCK)return;
            int stone=switch(feed){case COPPER->0xffb98062;case IRON->0xffbfaa9b;case STONE->0xff819396;case GRAVEL->0xffadaa97;};
            if(!s.ejecting || pass<NIP){
                if(s.retired!=null)return;
                var at=bite(s.crusherFeed,pass);float r=at.span*.33f;
                solid(eye,p,v,s.lightCoords,at.x-r,at.y,at.z-r,at.x+r,at.y+r*1.50f,at.z+r,stone,STEEL,SH);
            } else if(s.reclaimed==null){
                fragment(s,p,v,eye,Port.product(s.outlets),pass,false,stone);
                if(feed.ore())fragment(s,p,v,eye,Port.residue(s.outlets),pass,true,0xffd0b68d);
            }
        });
        if(feed!=null && s.mode!=ProcessBuffer.NO_STOCK){
            if((!s.ejecting||pass<NIP)&&s.retired!=null){
                var at=bite(s.crusherFeed,pass);
                part(feed.input,s.retired,ps,out,s.lightCoords,at.x,at.y,at.z,at.span);
            } else if(s.ejecting&&pass>=NIP){
                if(s.reclaimed!=null)runout(feed.product(),s.reclaimed,Port.product(s.outlets),pass,ps,out,s.lightCoords,false);
                if(s.spare!=null)runout(net.minecraft.world.item.Items.SAND,s.spare,Port.residue(s.outlets),pass,ps,out,s.lightCoords,true);
            }
        }
        ps.popPose();
    }
    private static void part(net.minecraft.world.item.Item item,net.minecraft.client.renderer.item.ItemStackRenderState model,PoseStack ps,SubmitNodeCollector out,int light,float x,float y,float z,float span){
        ps.pushPose();ps.translate(x,y,z);CarriedPart.bed(model,ps,out,light,span,span,CarriedPart.upright(item,model));ps.popPose();
    }
    private static final float NIP=.77f;
    private record Track(float x,float y,float z,float span){}
    private static float lerp(float a,float b,float t){return a+(b-a)*t;}
    private static float t(float v,float a,float b){return Math.clamp((v-a)/(b-a),0f,1f);}
    // Coordinates in the formed station's orientation. The real feed face
    // chooses the hopper entry; the two break products share its final point.
    private static Track bite(Port feed,float pass){
        float in=t(pass,0,.28f),grip=t(pass,.28f,.60f),pull=t(pass,.60f,NIP);
        float shoulder=feed.x>0?10.40f:5.60f;
        float x=lerp(lerp(lerp(8+feed.x*6.9f,shoulder,in),lerp(shoulder,8,.67f),grip),8,pull);
        float z=lerp(lerp(8+feed.z*6.9f,8+feed.z*2.0f,in),8,grip);
        float startY=feed==Port.DOWN?4f:feed==Port.UP?15f:12.5f;
        float y=lerp(lerp(lerp(startY,10.65f,in),9.28f,grip),7.18f,pull);
        return new Track(x,y,z,3.48f-grip*.47f-pull*1.12f);
    }
    private static Track discharge(Port o,float pass,boolean fines){
        float drop=t(pass,NIP,.875f),slide=t(pass,.875f,1);
        float lane=fines?1.15f:-.55f;
        float x=8+(o.y==0?-o.z*lane:(fines?3.15f:-2.05f))*drop+o.x*7.5f*slide;
        float z=8+o.x*lane*drop+o.z*7.5f*slide;
        float y=lerp(7.18f,4.37f,drop*drop)+(o.y==0?-2.25f:o.y>0?5.2f:-4.0f)*slide;
        return new Track(x,y,z,fines?1.46f:1.90f);
    }
    private static void runout(net.minecraft.world.item.Item item,net.minecraft.client.renderer.item.ItemStackRenderState model,Port o,float pass,PoseStack ps,SubmitNodeCollector out,int light,boolean fines){
        var at=discharge(o,pass,fines);
        part(item,model,ps,out,light,at.x,at.y,at.z,at.span);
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
    private static void fragment(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView eye,Port o,float pass,boolean fines,int color){
        var a=discharge(o,pass,fines);float h=a.span*.28f;
        solid(eye,p,v,s.lightCoords,a.x-h,a.y,a.z-h,a.x+h,a.y+h,a.z+h,color,STEEL,SH);
    }
}
