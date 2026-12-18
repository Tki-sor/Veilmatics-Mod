package io.github.tki_sor.veilmatics.client;

import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.model.standalone.*;
import net.neoforged.neoforge.client.event.ModelEvent;

/// Standalone meshes are baked on resource reload; additional paid sections reuse
/// that same mesh, not a prebuilt 3×3 or 5×5 machine or per-frame geometry.
final class PortalCar {
    private record Part(Identifier id,StandaloneModelKey<BlockStateModelPart> key){}
    private static Part part(String n){var k=Identifier.fromNamespaceAndPath("veilmatics","block/"+n);return new Part(k,new StandaloneModelKey<>(k::toString));}
    private static final Part COPY_ROLL=part("copy_roll_stock"),BORE_SLEEVE=part("bored_sleeve_length"),BORING_TOOL=part("deep_boring_tool");
    private static final Part TURNING_SHAFT=part("turned_shaft_length"),TURNING_CUTTER=part("center_tool_saddle");
    private static final Part TRUCK=part("portal_end_truck"),SPAN=part("portal_span_segment"),HEAD=part("portal_spindle_head"),SADDLE=part("turret_saddle"),DRUM=part("turret_drum"),BILLET=part("steady_stock_segment"),QUILL_BASE=part("quill_clamp"),QUILL_SLIDE=part("quill_extension"),HOB=part("rim_hob_cutter"),ARM=part("turn_arm_section"),JAW=part("turn_rim_jaw"),COLLET=part("exchange_collet"),LOAN_BORE=part("exchange_bore"),LOAN_MILL=part("exchange_mill");
    static void register(ModelEvent.RegisterStandalone event){
        for(var part:List.of(COPY_ROLL,BORE_SLEEVE,BORING_TOOL,TURNING_SHAFT,TURNING_CUTTER,TRUCK,SPAN,HEAD,SADDLE,DRUM,BILLET,QUILL_BASE,QUILL_SLIDE,COLLET,LOAN_BORE,LOAN_MILL,ARM,JAW,HOB))event.register(part.key,SimpleUnbakedStandaloneModel.simpleModelWrapper(part.id));
    }
    private static void place(PoseStack m,SubmitNodeCollector out,Part spec,int light,double x,double y,boolean flip){
        var part=Minecraft.getInstance().getModelManager().getStandaloneModel(spec.key);
        m.pushPose();m.translate(x,y,0);if(flip){m.translate(.5,0,.5);m.rotateDegrees(Axis.YP,180);m.translate(-.5,0,-.5);}
        out.submitBlockModel(m,RenderTypes.solidMovingBlock(),List.of(part),COLORS,light,OverlayTexture.NO_OVERLAY,0);m.popPose();
    }
    private static final int[] COLORS={-1};
    private static void truck(PoseStack m,SubmitNodeCollector out,int light,int col,boolean far,float narrow){
        m.pushPose();
        m.translate(col+(far?0:.53f*narrow),0,0);
        m.scale(1-.53f*narrow,1,1);place(m,out,TRUCK,light,0,0,far);
        m.popPose();
    }
    /// Each reached foundation contributes one reusable segment. The open gap
    /// in the jaw remains clear throughout the actual paid index stroke.
    static void indexing(VesselRenderer.State s,PoseStack m,SubmitNodeCollector out){
        if(s.tableX+s.tableZ==0&&(s.tableSkew==null||s.tableSkew.length==0))return;
        m.pushPose();m.translate(.5,0,.5);m.rotateDegrees(Axis.YP,-s.tableAngle);
        for(int quadrant=0;quadrant<4;quadrant++){
            int reach=(quadrant&1)==0?s.tableX:s.tableZ;
            if(reach>0){
                m.pushPose();m.translate(0,0,-.5);
                for(int i=0;i<reach;i++)place(m,out,ARM,s.lightCoords,i,0,false);
                place(m,out,JAW,s.lightCoords,reach-.5,0,false);
                m.popPose();
            }
            m.rotateDegrees(Axis.YP,-90);
        }
        if(s.tableSkew!=null)for(int joint:s.tableSkew){
            int dx=io.github.tki_sor.veilmatics.server.TurnIndex.armX(joint),dz=io.github.tki_sor.veilmatics.server.TurnIndex.armZ(joint);
            float bearing=(float)Math.toDegrees(Math.atan2(dz,dx));double length=Math.hypot(dx,dz);int segments=(int)Math.ceil(length);
            for(int sign=0;sign<(io.github.tki_sor.veilmatics.server.TurnIndex.singleArm(joint)?1:2);sign++){
                m.pushPose();m.rotateDegrees(Axis.YP,-bearing+sign*180);m.translate(0,0,-.5);
                m.pushPose();m.scale((float)(length/segments),1,1);
                for(int i=0;i<segments;i++)place(m,out,ARM,s.lightCoords,i,0,false);
                m.popPose();place(m,out,JAW,s.lightCoords,length-.5,0,false);m.popPose();
            }
        }
        m.popPose();
    }
    static void hob(VesselRenderer.State s,PoseStack p,SubmitNodeCollector out){
        p.pushPose();p.translate(.5,0,.5);p.rotateDegrees(Axis.YP,s.hobFace==Direction.EAST?-90:s.hobFace==Direction.WEST?90:s.hobFace==Direction.SOUTH?180:0);
        // Fixed support below the cut, aligned to the real spindle. The screw withdraws
        // on indexing; tooth rotation integrates only the work actually supplied.
        final float reach=(24.3f-2.8f*s.hobIn)/16;
        out.submitCustomGeometry(p,net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(LiquidMesh.SPRITE),(m,v)->{
            int l=s.lightCoords;
            LiquidMesh.volume(m,v,l,-.33f,-.16f,-1.76f,.34f,.06f,-1.03f,0xff677c81,0xff405660,0xff283a43);
            for(float x:new float[]{-.3f,.3f})LiquidMesh.volume(m,v,l,x-.055f,0,-1.7f,x+.055f,1.21f,-1.56f,0xff6d8588,0xff465c63,0xff263c42);
            for(float x:new float[]{-.28f,.28f})LiquidMesh.volume(m,v,l,x-.047f,1.12f,-1.64f,x+.047f,1.26f,-reach+.05f,0xff839494,0xff5b7478,0xff3d5056);
        });
        p.translate(0,19.1/16,-reach);p.rotateDegrees(Axis.XP,s.hobAngle);p.translate(-.5,-.5,-.5);place(p,out,HOB,s.lightCoords,0,0,false);p.popPose();
    }
    /// A supported rotor is rendered only while the original rods are on the centers.
    /// Shaft phase and cutter travel follow paid work, not an idle world-time animation.
    static void turnShaft(VesselRenderer.State s,PoseStack m,SubmitNodeCollector out){
        int budget=io.github.tki_sor.veilmatics.server.CenterLathe.cut(s.centerJob);float ticks=Math.clamp(s.time,0,io.github.tki_sor.veilmatics.simulation.PowerWindow.TICKS);
        float lag=s.active&&!WorkshopMotion.reduced()?Math.max(0,io.github.tki_sor.veilmatics.simulation.PowerWindow.TICKS-ticks)*100:0;
        float paid=Math.clamp(s.workPaid-lag,0,budget),cutPhase=paid/budget;
        m.pushPose();m.translate(.5,0,.5);m.rotateDegrees(Axis.YP,s.facing==Direction.EAST?90:s.facing==Direction.NORTH?180:s.facing==Direction.WEST?-90:0);
        float length=s.stockLength-.90f;boolean tube=s.centerJob==io.github.tki_sor.veilmatics.server.CenterLathe.CYLINDER;m.pushPose();m.translate(0,13/16f,.45f);m.rotateDegrees(Axis.ZP,paid*.11f);m.translate(-.5,-13/16f,0);
        if(io.github.tki_sor.veilmatics.server.CenterLathe.profileJob(s.centerJob)){
            // Contour comes from the actual positions and depths of the three followers. Draw
            // only the cut that has reached this section so a newly mounted blank stays straight.
            int stops=s.centerProfile&511,insets=(s.centerProfile>>>9)&511;
            int cuts=WorkshopMotion.reduced()?Math.max(4,s.stockLength*2):s.stockLength*4;
            for(int i=0;i<cuts;i++){
                float z=(i+.5f)*length/cuts+.45f;
                int prev=0,next=s.stockLength;for(int k=1;k<s.stockLength;k++)if((stops&(1<<k))!=0){if(k<=z)prev=k;else{next=k;break;}}
                float left=(insets&(1<<prev))!=0?.67f:1,right=(insets&(1<<next))!=0?.67f:1;
                float desired=left+(right-left)*Math.clamp((z-prev)/(next-prev),0,1);
                float radius=1+(desired-1)*Math.clamp((cutPhase/.64f*length+.47f-z)*3+.5f,0,1);
                m.pushPose();m.translate(.5,13/16.,i*length/cuts);m.scale(radius,radius,length/cuts);m.translate(-.5,-13/16.,0);
                place(m,out,COPY_ROLL,s.lightCoords,0,0,false);m.popPose();
            }
        }else for(int n=0;n<length;n++){m.pushPose();m.translate(0,0,n);m.scale(1,1,Math.min(1,length-n));place(m,out,tube?BORE_SLEEVE:TURNING_SHAFT,s.lightCoords,0,0,false);m.popPose();}m.popPose();
        if(tube){
            // Feed from the opposite center, pass the far face, then withdraw.
            // No spindle, cut or shine advances while the server has stopped paying for it.
            float advance=cutPhase<.78f?cutPhase/.78f:(1-cutPhase)/.22f;
            float reached=.06f+(length-.04f)*Math.clamp(advance,0,1);
            m.translate(-.5,0,s.stockLength-.43f-reached);
            for(int n=0;n<reached;n++){
                m.pushPose();m.translate(0,0,n);m.scale(1,1,Math.min(1,reached-n));
                if(n==0)place(m,out,BORING_TOOL,s.lightCoords,0,0,false);
                else {m.translate(.5,13/16.,0);m.scale(.34f,.34f,1);m.translate(-.5,-13/16.,0);place(m,out,TURNING_SHAFT,s.lightCoords,0,0,false);}
                m.popPose();
            }
            m.popPose();return;
        }
        float travel=s.stockLength-1.55f,z=.78f+travel*(cutPhase<.64f?cutPhase/.64f:(1-cutPhase)/.36f),retract=0;
        for(int n=1;n<s.stockLength;n++)if((s.centerRests&(1<<n))!=0)retract=Math.max(retract,Math.clamp((.78f-Math.abs(z-n))/.36f,0,1));
        m.translate(-.5-.56*retract,0,z-.5);place(m,out,TURNING_CUTTER,s.lightCoords,0,0,false);m.popPose();
    }
    static void longStock(VesselRenderer.State s,PoseStack m,SubmitNodeCollector out){
        m.pushPose();m.translate(.5,0,.5);
        m.rotateDegrees(Axis.YP,s.facing==Direction.EAST?0:s.facing==Direction.SOUTH?-90:s.facing==Direction.WEST?180:90);
        m.translate(0,0,-.5);
        for(int i=0;i<s.stockLength;i++)place(m,out,BILLET,s.lightCoords,i,0,false);
        m.popPose();
    }
    static void draw(VesselRenderer.State s,PoseStack m,SubmitNodeCollector out){
        m.pushPose();m.translate(.5,0,.5);float rot=s.facing==Direction.EAST?0:s.facing==Direction.SOUTH?-90:s.facing==Direction.WEST?180:90;
        m.rotateDegrees(Axis.YP,rot);m.translate(-.5,0,s.jumpRow-.5);
        truck(m,out,s.lightCoords,0,false,s.nearLane);truck(m,out,s.lightCoords,s.portalWidth,true,s.farLane);
        float start=s.nearLane*.265f,end=s.farLane*.265f;
        m.pushPose();m.translate(.5+start,0,0);m.scale((s.portalWidth-start-end)/s.portalWidth,1,1);
        for(int i=0;i<s.portalWidth;i++)place(m,out,SPAN,s.lightCoords,i,0,false);
        m.popPose();
        float col=s.jumpColumn+start*Math.max(0,1-s.jumpColumn)-end*Math.max(0,s.jumpColumn-s.portalWidth+1);
        if(s.sleeveCount>0||s.verticalTravel>0){
            place(m,out,QUILL_BASE,s.lightCoords,col,0,false);
            // A large travel uses a small number of reused meshes. The tool tip
            // still reaches its exact paid position without invisible extensions.
            int visible=Math.min(12,(int)Math.ceil(s.verticalTravel));
            if(visible>0){float travel=s.verticalTravel/visible;
                for(int i=0;i<visible;i++){m.pushPose();m.translate(col,-i*travel,0);m.scale(1,travel,1);
                    place(m,out,QUILL_SLIDE,s.lightCoords,0,0,false);m.popPose();}}
        }
        m.translate(0,-s.verticalTravel,0);
        if(s.turretTool){
            place(m,out,SADDLE,s.lightCoords,col,-s.jumpDepth,false);
            m.pushPose();m.translate(col+.5,-s.jumpDepth+1.5/16,.5);m.rotateDegrees(Axis.ZP,-90*s.indexPose);
            m.translate(-.5,-1.5/16,-.5);place(m,out,DRUM,s.lightCoords,0,0,false);m.popPose();
        }else if(s.exchangeTool){
            place(m,out,COLLET,s.lightCoords,col,-s.jumpDepth,false);
            if(s.loan>0)place(m,out,s.loan==1?LOAN_BORE:LOAN_MILL,s.lightCoords,col,-s.jumpDepth,false);
        }else place(m,out,HEAD,s.lightCoords,col,-s.jumpDepth,false);
        if(s.retired!=null){
            m.pushPose();m.translate(col+.5,-.39,.5);
            CarriedPart.hold(s.retired,m,out,s.lightCoords,.38f,0,19);m.popPose();
        }
        m.popPose();
    }
}
