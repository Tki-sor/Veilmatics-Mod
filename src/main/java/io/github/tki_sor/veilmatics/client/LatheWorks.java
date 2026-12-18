package io.github.tki_sor.veilmatics.client;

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
        float t=loaded?s.phase:0, ramp=Math.clamp((t-.08f)/.12f,0,1);
        float pass=Math.clamp((t-.20f)/.60f,0,1), retract=Math.clamp((t-.80f)/.14f,0,1);
        float bite=ramp*(1-retract),x=7.6f+.85f*pass,z=3.4f+1.72f*bite;
        // Fixed guide rails and an independently advancing slide make the
        // angled helical cutter readable above the occupied chuck.
        solid(view,p,v,light,4.5f,6.2f,1.02f,11.15f,7.56f,2.42f,0xff738586,0xff526969,0xff33494f);
        for(float a:new float[]{5.12f,10.8f}){
            solid(view,p,v,light,a-.19f,7.52f,1.1f,a+.19f,8.03f,4.85f,0xffaab6b5,0xff566f72,0xff324b54);
        }
        solid(view,p,v,light,x-2.1f,7.6f,z-2.15f,x+2.1f,8.52f,z-.67f,0xff5e7275,0xff3a4c53,0xff25373d);
        solid(view,p,v,light,x-1.66f,8.11f,z-1.48f,x+1.66f,9.63f,z-.48f,0xffb08d6c,0xff6f5540,0xff493d33);
        var tool=p.copy();
        tool.translate(x,8.65f,z);tool.rotate(Axis.YP,(float)Math.toRadians(21));
        var eye=yaw(view.relativeTo(x,8.65f,z),21);
        float degrees=-(ramp*.6f+pass*4+retract*.4f)*360;
        tool.rotate(Axis.XP,(float)Math.toRadians(degrees));eye=eye.pitched(degrees);
        solid(eye,tool,v,light,-3.85f,-.65f,-.65f,3.85f,.65f,.65f,0xff9ca6a1,0xff59666a,0xff33434a);
        solid(eye,tool,v,light,-2.99f,-1.05f,-1.05f,2.99f,1.05f,1.05f,0xffa6704e,0xff8a553d,0xff593b2d);
        // Offset flutes wrap progressively around the barrel, not five
        // identical rings. Every tooth is kept at its physical pitch and width.
        int sections=near?8:4;
        for (int i=0;i<sections;i++){
            float dx=-2.65f+i*(5.3f/(sections-1));
            float a=i*27f, w=near?.37f:.66f;
            var flute=tool.copy();flute.rotate(Axis.XP,(float)Math.toRadians(a));var e=eye.pitched(a);
            solid(e,flute,v,light,dx-w,-.48f,-1.67f,dx+w,.48f,1.67f,0xffd4a076,0xffab754f,0xff704a33);
            solid(e,flute,v,light,dx-w,-1.67f,-.48f,dx+w,1.67f,.48f,0xffd4a076,0xffa47253,0xff684334);
        }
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
        float t=s.phase,turn=loaded?Math.clamp((t-.2f)/.61f,0,1):0;
        float unseat=loaded&&s.ejecting?Math.clamp((t-.875f)*8,0,1):0;
        float closed=loaded?Math.clamp(t/.085f,0,1)*(1-unseat):0;
        float z=9, y=6.25f, angle=turn*360;
        var spindle=p.copy();spindle.translate(8,y,z);spindle.rotate(Axis.YP,(float)Math.toRadians(angle));
        var eye=yaw(view.relativeTo(8,y,z),angle);int light=s.lightCoords;
        disc(spindle,v,light,-.50f,.12f,.28f,3.91f,0,near?3:6,0xff556b70,0xff324752);
        if(loaded){
            // Both blanks remain on their own arbor at a stop or while full.
            int teeth=(int)(turn*12);int density=near?1:3;
            float separation=unseat*.68f;
            disc(spindle,v,light,.17f,.59f,.68f,2.98f,teeth,density,0xffa2b8b7,0xff52707a);
            disc(spindle,v,light,.68f+separation,1.10f+separation,.68f,2.98f,teeth,density,0xffc0ceca,0xff627f89);
        }
        for(int j=0;j<3;j++){
            var jaw=spindle.copy();float a=j*120; jaw.rotate(Axis.YP,(float)Math.toRadians(a));var e=yaw(eye,a);
            float depth=3.88f-.96f*closed;
            solid(e,jaw,v,light,-.58f,.12f,depth-.12f,.58f,.89f,depth+.7f,0xffbd9572,0xff765341,0xff493e36);
        }
    }
}
