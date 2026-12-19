package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.HobTravel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.GearLatheBlock;
import io.github.tki_sor.veilmatics.server.IndexingHeadBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.ToolRackBlock;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// Keep the casting baked. Only occupied slots carry blanks; a short row,
/// an elbow and a two-sided bed all use the same single geometry submission.
final class LatheWorks {
    private LatheWorks() {}
    // 12 teeth x four profile samples: a blank, partly indexed and fully cut
    // pair share a cached contour; no tessellation of run-time solid models.
    private static final float[] SN=new float[49], CS=new float[49];
    static {for(int i=0;i<=48;i++){SN[i]=(float)Math.sin(i*Math.TAU/48);CS[i]=(float)Math.cos(i*Math.TAU/48);}}

    static void extract(ProcessBuffer unit, VesselRenderer.State s, Level level) {
        s.recipe = unit.recipe();
        boolean sent = GearLatheBlock.delivered(s.recipe);
        s.ejecting = s.active && sent;
        if (sent && !s.active) s.recipe &= ~7;
        float end = Math.clamp(unit.assemblyTicks() * .01f, 0, 1);
        float start = Math.clamp(GearLatheBlock.start(s.recipe) * .01f, 0, end);
        s.phase = !s.active || WorkshopMotion.reduced() ? end
                : start + (end - start) * s.time / PowerWindow.TICKS;
        ToolRackMesh.seats(s, level, GearLatheBlock.rack(s.recipe), IndexingHeadBlock.class);
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        ToolRackMesh.submit(s, poses, out, camera, GearLatheBlock.rack(s.recipe), LatheWorks::draw);
    }

    private static void draw(VesselRenderer.State s, PoseStack.Pose frame, VertexConsumer v, SolidView view,
                             int i, boolean near) {
        boolean loaded = GearLatheBlock.active(s.recipe)>0 && GearLatheBlock.loaded(s.recipe,i);
        if (i == 0) lamp(s, frame, v, view);
        bearingBed(s,frame,v,view,i,near);
        cutter(s,frame,v,view,loaded,near);
        int rack=GearLatheBlock.rack(s.recipe);
        boolean transit=rack!=0 && feedway(s,frame,v,view,i,rack,loaded,near);
        chuck(s,frame,v,view,loaded&&!transit,near);
    }

    // One junction at the same world corner of each connected bed, regardless
    // of spindle facing. Each branch owns only its edge back to its real parent.
    private static float localX(Direction f,float dx,float dz){return dz*f.getStepX()-dx*f.getStepZ();}
    private static float localZ(Direction f,float dx,float dz){return -dx*f.getStepX()-dz*f.getStepZ();}
    /// Each station draws half of each actual adjoining bed. There are no
    /// duplicated full-unit castings or floating caps at old, removed stations.
    private static void bearingBed(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView e,int i,boolean near){
        int rack=GearLatheBlock.rack(s.recipe),l=s.lightCoords;
        Direction f=i==0?s.facing:ToolRackBlock.offset(rack,i).getOpposite();
        int links=0;
        if(i>0)links|=1<<ToolRackBlock.offset(rack,i).getOpposite().get2DDataValue();
        for(int j=i+1;j<ToolRackBlock.size(rack);j++){
            if((s.band&1<<j)!=0&&ToolRackBlock.parent(rack,j)==i)
                links|=1<<ToolRackBlock.offset(rack,j).get2DDataValue();
        }
        // The rectangular junction's edges terminate at the same plane as
        // every straight segment. The absent quadrant of an elbow stays empty.
        solid(e,p,v,l,2,1.6f,2,14,4.12f,14,0xff425860,0xff283b44,0xff1a2930);
        solid(e,p,v,l,2.12f,4.12f,2.12f,13.88f,4.42f,13.88f,0xff53676b,0xff263841,0xff1b2b33);
        int n=Integer.bitCount(links);
        for(var d:Direction.Plane.HORIZONTAL){
            float x=localX(f,d.getStepX(),d.getStepZ()),z=localZ(f,d.getStepX(),d.getStepZ());
            var rail=p.copy();rail.translate(8,0,8);
            float angle=(float)Math.toDegrees(Math.atan2(-x,-z));
            rail.rotate(Axis.YP,(float)Math.toRadians(angle));
            var eye=yaw(e.relativeTo(8,0,8),angle);
            if((links&1<<d.get2DDataValue())==0){
                // Ends are fitted to the actual casting, not a fake bridge.
                if(n<=1)solid(eye,rail,v,l,-5.98f,1.36f,-6.35f,5.98f,4.13f,-6,0xff3a4d53,0xff24343b,0xff202e34);
                continue;
            }
            solid(eye,rail,v,l,-6,1.6f,-8,6,4.12f,-6,0xff425860,0xff283b44,0xff1a2930);
            solid(eye,rail,v,l,-5.88f,4.12f,-8,5.88f,4.42f,-5.88f,0xff53676b,0xff263841,0xff1b2b33);
            for(int side=-1;side<=1;side+=2){
                float a=side*4.45f;
                solid(eye,rail,v,l,a-.38f,4.34f,-8,a+.38f,4.8f,-.74f,0xff99a6a6,0xff526e74,0xff32474d);
                solid(eye,rail,v,l,side*5.4f-.18f,4.12f,-8,side*5.4f+.18f,5.05f,-5.64f,0xff5d7074,0xff31464d,0xff263943);
            }
            // The thin coupling is only drawn toward a genuine adjoining spindle.
            solid(eye,rail,v,l,4.31f,2.57f,-8,5.21f,3.18f,-2.7f,0xffb08061,0xff845c43,0xff5b463b);
            if(near){
                var collar=rail.copy();collar.translate(4.76f,2.89f,-7.16f);
                float turn=s.phase*1440;
                collar.rotate(Axis.ZP,(float)Math.toRadians(turn));
                var face=eye.relativeTo(4.76f,2.89f,-7.16f);
                solid(face,collar,v,l,-.21f,-.79f,-.55f,.21f,.79f,.55f,0xffbd9978,0xff775946,0xff463931);
                solid(face,collar,v,l,-.79f,-.21f,-.55f,.79f,.21f,.55f,0xffba9676,0xff775946,0xff463931);
            }
        }
        if(n>1){
            boolean corner=n>2;
            for(var d:Direction.Plane.HORIZONTAL)
                if((links&1<<d.get2DDataValue())!=0 && (links&1<<d.getOpposite().get2DDataValue())==0)corner=true;
            if(corner){
                solid(e,p,v,l,1.8f,0,1.8f,14.2f,1.62f,14.2f,0xff32444b,0xff26343a,0xff1b2930);
                solid(e,p,v,l,1.55f,3.7f,1.7f,5.8f,5.73f,5.95f,0xff61757a,0xff3c5056,0xff22363c);
                solid(e,p,v,l,1.45f,5.71f,2.45f,5.72f,6.15f,4.96f,0xffb48a65,0xff735941,0xff483f37);
            }
        }
    }
    private static void way(SolidView e,PoseStack.Pose p,VertexConsumer v,int l,float x,float z,float u,float w){
        if(Math.abs(u-x)+Math.abs(w-z)<.01f)return;
        float lo=Math.min(x,u),hi=Math.max(x,u),a=Math.min(z,w),b=Math.max(z,w);
        solid(e,p,v,l,lo-.64f,5.68f,a-.64f,hi+.64f,5.98f,b+.64f,0xff536d74,0xff364d56,0xff293e47);
        boolean axial=hi-lo>0.1f;
        for(int sign=-1;sign<=1;sign+=2){
            float ox=axial?0:sign*.69f, oz=axial?sign*.69f:0;
            solid(e,p,v,l,lo+ox-.13f,5.9f,a+oz-.13f,hi+ox+.13f,6.22f,b+oz+.13f,0xffa78160,0xff70533e,0xff3b3d3b);
        }
    }
    private static boolean feedway(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView eye,int i,int rack,boolean loaded,boolean near){
        var f=i==0?s.facing:ToolRackBlock.offset(rack,i).getOpposite();
        float x=8+localX(f,5.23f,5.23f),z=8+localZ(f,5.23f,5.23f);
        if(i>0){
            var d=ToolRackBlock.offset(rack,i);
            way(eye,p,v,s.lightCoords,x,z,x-localX(f,16*d.getStepX(),16*d.getStepZ()),z-localZ(f,16*d.getStepX(),16*d.getStepZ()));
        }
        way(eye,p,v,s.lightCoords,x,z,8,z);way(eye,p,v,s.lightCoords,8,z,8,9);
        if(!loaded || !near || s.phase>=.19f || s.ejecting)return false;
        // Trace the connected parent chain in order; a blank rounds an actual
        // elbow instead of cutting diagonally through an unoccupied bay.
        int depth=0;for(int q=i;q>0;q=ToolRackBlock.parent(rack,q))depth++;
        float turns=Math.clamp((s.phase/.19f)*(depth+2),0,depth+2),cx=x,cz=z;
        if(turns<depth){
            int seg=(int)turns,q=i;
            for(int j=depth-1;j>seg;j--)q=ToolRackBlock.parent(rack,q);
            int prev=ToolRackBlock.parent(rack,q);
            float t=turns-seg;
            float dx=(ToolRackBlock.x(rack,prev)-ToolRackBlock.x(rack,i)+ToolRackBlock.offset(rack,q).getStepX()*t)*16;
            float dz=(ToolRackBlock.z(rack,prev)-ToolRackBlock.z(rack,i)+ToolRackBlock.offset(rack,q).getStepZ()*t)*16;
            cx+=localX(f,dx,dz);cz+=localZ(f,dx,dz);
        }else if(turns<depth+1)cx+=(8-x)*(turns-depth);
        else{cx=8;cz+=(9-z)*(turns-depth-1);}
        float size=1.45f;
        solid(eye,p,v,s.lightCoords,cx-1.82f,6.05f,cz-.95f,cx+1.82f,6.3f,cz+.95f,0xff82694f,0xff574a40,0xff374351);
        solid(eye,p,v,s.lightCoords,cx-size,6.31f,cz-size,cx+size,6.72f,cz+size,0xffb6c7c4,0xff5f747b,0xff475962);
        return true;
    }

    private static void lamp(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view) {
        int light = s.lightCoords;
        solid(view, p, v, light, 13.8f, 7, 10, 15.5f, 7.45f, 12.75f, s.pilot);
        if (s.mode != ProcessBuffer.JAMMED) return;
        var side = Port.blocked(s.outlets);
        float x = 8 + 7.6f * side.x, z = 8 + 7.6f * side.z;
        float w = side.x == 0 ? 2f : .38f, d = side.x == 0 ? .38f : 2f;
        solid(view, p, v, light, x - w, 3.25f, z - d, x + w, 5.75f, z + d, s.pilot);
    }

    private static void cutter(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view,
                               boolean loaded, boolean near) {
        int light = s.lightCoords;
        float t=loaded?s.phase:0;
        float runup=ease(t,.16f,.29f), contact=ease(t,.25f,.37f)*(1-ease(t,.78f,.90f));
        float pass=Math.clamp((t-.36f)/.43f,0,1);
        float x=7.35f+HobTravel.FACE_STROKE*pass, y=11.28f-3.51f*contact, z=3.64f+2.18f*contact;
        float counter=HobTravel.REST+(HobTravel.TOP-HobTravel.REST)*contact;
        solid(view,p,v,light,HobTravel.X0-.33f,13.55f,HobTravel.Z0-.28f,HobTravel.X1+.33f,14.56f,HobTravel.Z1+.28f,0xff697e80,0xff42575b,0xff243942);
        solid(view,p,v,light,HobTravel.X0,14.48f,HobTravel.Z0,HobTravel.X1,counter,HobTravel.Z1,0xffb4c4bf,0xff6a8585,0xff3b525a);
        // The dovetail saddle travels on two baked vertical ways. The trunnion
        // swivels as a whole; both bearings stay coaxial with the helical hob.
        solid(view,p,v,light,4.83f,y-.83f,2.84f,11.17f,y+1.03f,3.58f,0xff7e9192,0xff415961,0xff283e48);
        solid(view,p,v,light,x-1.88f,y-.28f,3.15f,x+1.88f,y+.77f,z+.14f,0xff647b82,0xff354954,0xff243740);
        var head=p.copy();head.translate(x,y,z);head.rotateDegrees(Axis.YP,25);
        var h=yaw(view.relativeTo(x,y,z),25);
        solid(h,head,v,light,-4.65f,.7f,-1.67f,4.65f,1.48f,-.51f,0xff708481,0xff425861,0xff263d48);
        for(int sign=-1;sign<=1;sign+=2){
            float cx=sign*4.03f;
            solid(h,head,v,light,cx-.57f,-.82f,-1.05f,cx+.57f,1.22f,.94f,0xff9d8468,0xff675344,0xff393d3c);
        }
        var tool=head.copy();
        float degrees=-(runup*.6f+pass*4+ease(t,.79f,.9f)*.4f)*360;
        tool.rotateDegrees(Axis.XP,degrees);var eye=h.pitched(degrees);
        solid(eye,tool,v,light,-4.42f,-.48f,-.48f,4.42f,.48f,.48f,0xffaebabb,0xff66777a,0xff3b4f56);
        solid(eye,tool,v,light,-3.27f,-.95f,-.95f,3.27f,.95f,.95f,0xff6f8588,0xff4a5d64,0xff283e47);
        // Offset flutes wrap progressively around the barrel, not five
        // identical rings. Every tooth is kept at its physical pitch and width.
        if(near && s.active && !WorkshopMotion.reduced() && contact>.97f && pass>0 && pass<1){
            // Tiny curls shed from the actual contact edge. No entities, packets or idle sparks.
            float q=pass*9%1;
            if(q<.72f){
                float k=q/.72f,cx=x+.82f*k,cy=7.44f+.39f*k-.92f*k*k,cz=z+.78f+.93f*k;
                solid(view,p,v,light,cx-.15f,cy,cz-.07f,cx+.17f,cy+.09f,cz+.07f,0xffa5b3b2,0xff687d80,0xff425863);
            }
        }
        int sections=near?8:4;
        for (int i=0;i<sections;i++){
            float dx=-2.65f+i*(5.3f/(sections-1));
            float a=i*27f, w=near?.37f:.66f;
            var flute=tool.copy();flute.rotate(Axis.XP,(float)Math.toRadians(a));var e=eye.pitched(a);
            solid(e,flute,v,light,dx-w,-.48f,-1.67f,dx+w,.48f,1.67f,0xffc8d4d2,0xff6d858a,0xff324953);
            solid(e,flute,v,light,dx-w,-1.67f,-.48f,dx+w,1.67f,.48f,0xffb5c6c6,0xff738990,0xff384e56);
        }
    }
    private static float ease(float phase,float lo,float hi){
        float u=Math.clamp((phase-lo)/(hi-lo),0,1);return u*u*(3-2*u);
    }
    private static SolidView yaw(SolidView e,float a){
        double c=Math.cos(Math.toRadians(a)),s=Math.sin(Math.toRadians(a));
        return new SolidView(e.x()*c-e.z()*s,e.y(),e.x()*s+e.z()*c);
    }
    private static void vertex(PoseStack.Pose p,VertexConsumer v,int light,float x,float y,float z,float nx,float ny,float nz,int col){
        v.addVertex(p,x,y,z).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setColor(col).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,nx,ny,nz);
    }
    private static void disc(PoseStack.Pose p, VertexConsumer v,int light,float lo,float hi,float bore,float outer,
                            int teeth,int stride,int top,int side){
        for(int i=0;i<48;i+=stride){int j=i+stride;
            float a=outer-(i/4<teeth&&(i%4==0||i%4==3)?.42f:0),
                b=outer-((j%48)/4<teeth&&(j%4==0||j%4==3)?.42f:0);
            vertex(p,v,light,SN[i]*a,hi,CS[i]*a,0,1,0,top);vertex(p,v,light,SN[j]*b,hi,CS[j]*b,0,1,0,top);
            vertex(p,v,light,SN[j]*bore,hi,CS[j]*bore,0,1,0,top);vertex(p,v,light,SN[i]*bore,hi,CS[i]*bore,0,1,0,top);
            int mid=(i+j)>>1;float nx=SN[mid],nz=CS[mid];
            vertex(p,v,light,SN[i]*a,lo,CS[i]*a,nx,0,nz,side);vertex(p,v,light,SN[j]*b,lo,CS[j]*b,nx,0,nz,side);
            vertex(p,v,light,SN[j]*b,hi,CS[j]*b,nx,0,nz,side);vertex(p,v,light,SN[i]*a,hi,CS[i]*a,nx,0,nz,side);
        }
    }
    private static void chuck(VesselRenderer.State s,PoseStack.Pose p,VertexConsumer v,SolidView view,boolean loaded,boolean near){
        float t=s.phase,turn=loaded?Math.clamp((t-.36f)/.43f,0,1):0;
        float unseat=loaded&&s.ejecting?Math.clamp((t-.875f)*8,0,1):0;
        float closed=loaded?ease(t,.18f,.27f)*(1-unseat):0;
        float z=9, y=6.25f, angle=turn*360;
        var spindle=p.copy();spindle.translate(8,y,z);spindle.rotate(Axis.YP,(float)Math.toRadians(angle));
        var eye=yaw(view.relativeTo(8,y,z),angle);int light=s.lightCoords;
        disc(spindle,v,light,-.50f,.12f,.28f,3.91f,0,near?3:6,0xff556b70,0xff324752);
        disc(spindle,v,light,.12f,1.43f,.08f,.66f,0,6,0xffc1ad8a,0xff786b59);
        if(loaded){
            // Both blanks remain on their own arbor at a stop or while full.
            int teeth=(int)(turn*12);int density=near?1:3;
            float separation=unseat*.78f;
            disc(spindle,v,light,.17f,.67f,.68f,3.12f,teeth,density,0xffa2b8b7,0xff52707a);
            disc(spindle,v,light,.80f+separation,1.30f+separation,.68f,3.12f,teeth,density,0xffc0ceca,0xff627f89);
        }
        for(int j=0;j<3;j++){
            var jaw=spindle.copy();float a=j*120; jaw.rotate(Axis.YP,(float)Math.toRadians(a));var e=yaw(eye,a);
            float depth=3.98f-.76f*closed;
            solid(e,jaw,v,light,-.70f,.08f,3.08f,.70f,.32f,4.59f,0xff768b8d,0xff495e68,0xff293e48);
            solid(e,jaw,v,light,-.58f,.12f,depth-.12f,.58f,.89f,depth+.7f,0xffbd9572,0xff765341,0xff493e36);
        }
    }
}
