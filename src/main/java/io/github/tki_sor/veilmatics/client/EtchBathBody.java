package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchBathPlan.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/// Static ceramic vessel sections and steel skirts are swept once per real layout.
/// The only per-frame transform is the actual liquid height of each connected pool.
public final class EtchBathBody {
    private static final int STEEL=0xff3e555c, STEEL_SIDE=0xff253a41, STEEL_DARK=0xff18282d;
    private static final int ENAMEL=0xffa2b2a8, ENAMEL_SIDE=0xff64817f, ENAMEL_DARK=0xff334f55;
    private static final int COPPER=0xffad805c, COPPER_SIDE=0xff825b48, COPPER_DARK=0xff533d36;
    private static final float INSET=1f/256;

    private record Section(float x0,float y0,float z0,float x1,float y1,float z1,
                           int top,int side,int floor) {}
    private record Mouth(int basin,Side outward,int edge,int at) {}
    private record Water(Basin basin,Panel panel) {}
    private record Meniscus(Basin basin,Rim rim,int start,int end) {}
    public record Point(float x,float y,float z) {}
    public record Quad(Point a,Point b,Point c,Point d,int argb) {}
    private record Flange(Rim rim,float low,float high,float inward0,float y0,float inward1,float y1,int tone) {}

    private final EtchBathLayout fitted;
    private final List<Section> skin, closeDetails;
    private final List<Water> water;
    private final List<Meniscus> wetEdges;
    private final List<Flange> bends;
    private volatile List<Quad> ghost;
    private int lastWater=-1;
    private int[] depths=new int[0];
    private EtchBathBody(EtchBathLayout fitted,List<Section> skin,List<Section> closeDetails,List<Water> water,List<Meniscus> wetEdges,List<Flange> bends){
        this.fitted=fitted;
        this.skin=List.copyOf(skin);
        this.closeDetails=List.copyOf(closeDetails);
        this.water=List.copyOf(water);
        this.wetEdges=List.copyOf(wetEdges);
        this.bends=List.copyOf(bends);
    }

    public static EtchBathBody compile(EtchBathLayout fitted) {
        var skin=new ArrayList<Section>();
        var fine=new ArrayList<Section>();
        var wetted=new ArrayList<Water>();
        var wetEdges=new ArrayList<Meniscus>();
        var bends=new ArrayList<Flange>();
        Set<Mouth> mouths=new HashSet<>();
        for(var mouth:fitted.handoffs()){
            var c=mouth.cell();var side=mouth.side();var basin=fitted.basins().index().get(c);
            if(basin==null)continue;
            int across=side.runsAlongX()?c.z()+Math.max(0,side.dz):c.x()+Math.max(0,side.dx);
            mouths.add(new Mouth(basin.index(),side,across,side.runsAlongX()?c.x():c.z()));
        }
        for(var basin:fitted.basins().basins()){
            int y=basin.y();
            for(var panel:basin.bottom()){
                skin.add(new Section(panel.x0(),y+.024f,panel.z0(),panel.x1(),y+.17f,panel.z1(),STEEL,STEEL_SIDE,STEEL_DARK));
                skin.add(new Section(panel.x0(),y+.17f,panel.z0(),panel.x1(),y+EtchBathLayout.FLOOR,panel.z1(),ENAMEL_DARK,ENAMEL_DARK,STEEL_SIDE));
                wetted.add(new Water(basin,panel));
            }
            for(var rim:basin.rims()){
                int start=rim.from();
                for(int at=rim.from();at<rim.to();at++){
                    if(!mouths.contains(new Mouth(basin.index(),rim.side(),rim.edge(),at)))continue;
                    if(start<at)span(skin,fine,bends,wetEdges,basin,rim,start,at);
                    // The receiving caster has a chamfered open lip. Leave the actual
                    // insertion corridor clear rather than rendering a fake full wall.
                    strip(skin,y,rim,at+.055f,at+.13f,.035f,.13f,.107f,.34f,COPPER,COPPER_SIDE,COPPER_DARK);
                    strip(skin,y,rim,at+.87f,at+.945f,.035f,.13f,.107f,.34f,COPPER,COPPER_SIDE,COPPER_DARK);
                    start=at+1;
                }
                if(start<rim.to())span(skin,fine,bends,wetEdges,basin,rim,start,rim.to());
            }
            for(var joint:basin.elbows())joint(fine,y,joint);
        }
        return new EtchBathBody(fitted,skin,fine,wetted,wetEdges,bends);
    }

    private static void span(List<Section> skin,List<Section> fine,List<Flange> folds,
                             List<Meniscus> edges,Basin basin,Rim rim,int from,int to){
        int y=basin.y();
        edges.add(new Meniscus(basin,rim,from,to));
        // The metal is a continuous folded profile: skirt, slanted shoulder,
        // rolled ceramic rim and the sloping lining. It does not repeat extrusions
        // or connector rings at the original construction cell boundary.
        strip(skin,y,rim,from,to,INSET,.029f,.188f,.226f,COPPER,COPPER_SIDE,COPPER_DARK);
        fold(folds,rim,from,to,y,.011f,.078f,.011f,.392f,STEEL_SIDE);
        fold(folds,rim,from,to,y,.011f,.392f,.055f,.459f,STEEL);
        fold(folds,rim,from,to,y,.055f,.459f,.067f,.513f,ENAMEL_SIDE);
        fold(folds,rim,from,to,y,.067f,.513f,.087f,EtchBathLayout.LIP,ENAMEL);
        fold(folds,rim,from,to,y,.087f,EtchBathLayout.LIP,.116f,EtchBathLayout.LIP,ENAMEL);
        fold(folds,rim,from,to,y,.116f,EtchBathLayout.LIP,.135f,.52f,ENAMEL_SIDE);
        fold(folds,rim,from,to,y,.135f,.52f,.150f,.205f,ENAMEL_DARK);
        for(int at=from;at<to;at+=2){
            float begin=at+.31f;
            strip(fine,y,rim,begin,begin+.055f,.013f,.05f,.265f,.32f,COPPER,COPPER_SIDE,COPPER_DARK);
            strip(fine,y,rim,begin+.275f,begin+.33f,.013f,.05f,.265f,.32f,COPPER,COPPER_SIDE,COPPER_DARK);
        }
    }

    private static void fold(List<Flange> result,Rim rim,float from,float to,int y,
                             float a,float h0,float b,float h1,int tone){
        result.add(new Flange(rim,from,to,a,y+h0,b,y+h1,tone));
    }

    private static void drawFold(Flange f,float cut,int light,PoseStack.Pose pose,com.mojang.blaze3d.vertex.VertexConsumer mesh){
        float a=f.inward0,b=f.inward1,y0=f.y0,y1=f.y1;
        if(Math.min(y0,y1)>=cut)return;
        var d=f.rim.side();float dh=y1-y0,dn=b-a;
        if(y0>cut){a+=dn*((cut-y0)/dh);y0=cut;}
        if(y1>cut){b=a+dn*((cut-y0)/dh);y1=cut;}
        float length=(float)Math.hypot(dh,dn);
        if(length<.0002f)return;
        float nx=d.dx*dh/length,ny=dn/length,nz=d.dz*dh/length;
        boolean forward=d.runsAlongX()?d.dz>0:d.dx<0;
        for(int ii=0;ii<4;ii++){
            int i=forward?ii:(4-ii)%4;
            float inward=i<2?a:b;
            float along=i==0||i==3?f.low:f.high;
            float side=f.rim.edge()-(d.dx+d.dz)*inward;
            float x=d.runsAlongX()?along:side,z=d.runsAlongX()?side:along;
            mesh.addVertex(pose,x,i<2?y0:y1,z).setColor(f.tone)
                    .setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                    .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose,nx,ny,nz);
        }
    }

    private static void strip(List<Section> target,int y,Rim rail,float l,float r,
                              float v0,float v1,float h0,float h1,int top,int side,int floor){
        if (l>=r || h0>=h1) return;
        var d=rail.side();int e=rail.edge();
        float o0=d.dx+d.dz>0 ? e-v1 : e+v0, o1=d.dx+d.dz>0 ? e-v0 : e+v1;
        if(d.runsAlongX())target.add(new Section(l,y+h0,o0,r,y+h1,o1,top,side,floor));
        else target.add(new Section(o0,y+h0,l,o1,y+h1,r,top,side,floor));
    }

    private static void joint(List<Section> fine,int y,Joint j) {
        // Four independent quadrants leave a diagonal touching corner mechanically
        // separate. Nothing protrudes into a missing cell or the runtime clamp bay.
        int mask=j.quadrants();
        if(Integer.bitCount(mask)==3) return;
        for(int q=0;q<4;q++)if((mask&(1<<q))!=0){
            int sx=(q==0||q==3)?-1:1,sz=q<2?-1:1;
            float a=j.x()+sx*.018f,b=j.x()+sx*.135f,c=j.z()+sz*.018f,d=j.z()+sz*.135f;
            fine.add(new Section(Math.min(a,b),y+.112f,Math.min(c,d),Math.max(a,b),y+.482f,Math.max(c,d),
                    COPPER,COPPER_SIDE,COPPER_DARK));
        }
    }

    /// The blueprint's translucent assembly ghost uses the same dry body
    /// surfaces as the live hall. Build once per accepted shape and do not copy
    /// the visible water, moving parts or noisiest close-range fasteners.
    public List<Quad> skinQuads(){
        var cached=ghost;if(cached!=null)return cached;
        var faces=new ArrayList<Quad>(skin.size()*6+bends.size());
        for(var s:skin)for(int i=0;i<LiquidMesh.FACES.length;i++){
            int[] corners=LiquidMesh.FACES[i];
            faces.add(new Quad(vertex(s,corners[0]),vertex(s,corners[1]),vertex(s,corners[2]),vertex(s,corners[3]),
                    i==1?s.top:i==0?s.floor:s.side));
        }
        for(var f:bends){
            var d=f.rim.side();boolean forward=d.runsAlongX()?d.dz>0:d.dx<0;
            faces.add(new Quad(foldVertex(f,0),foldVertex(f,forward?1:3),foldVertex(f,2),foldVertex(f,forward?3:1),f.tone));
        }
        return ghost=List.copyOf(faces);
    }

    private static Point vertex(Section s,int corner){
        return new Point((corner&1)==0?s.x0:s.x1,(corner&2)==0?s.y0:s.y1,(corner&4)==0?s.z0:s.z1);
    }

    private static Point foldVertex(Flange f,int point){
        var d=f.rim.side();float inward=point<2?f.inward0:f.inward1,y=point<2?f.y0:f.y1;
        float along=point==0||point==3?f.low:f.high,side=f.rim.edge()-(d.dx+d.dz)*inward;
        return d.runsAlongX()?new Point(along,y,side):new Point(side,y,along);
    }

    public boolean empty(){return skin.isEmpty();}

    /// Coordinates are relative to the same controller passed to the layout survey.
    /// Rendering is read-only; it neither consumes liquid nor assumes a fill animation.
    public void submit(PoseStack poses, SubmitNodeCollector out, int light, int actualWaterMb,
                       float cutAbove, boolean showBody, boolean close) {
        if(lastWater!=actualWaterMb){lastWater=actualWaterMb;depths=fitted.fill(actualWaterMb);}
        submitAtLevels(poses,out,light,depths,cutAbove,showBody,close);
    }
    public void submitAtLevels(PoseStack poses,SubmitNodeCollector out,int light,int[] exactPools,
                               float cutAbove,boolean showBody,boolean close){
        if(showBody)out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,mesh)->{
            for(var a:skin)draw(a,cutAbove,light,pose,mesh);
            for(var f:bends)drawFold(f,cutAbove,light,pose,mesh);
            if(close)for(var a:closeDetails)draw(a,cutAbove,light,pose,mesh);
        });
        if(water.isEmpty()||exactPools.length!=fitted.basins().basins().size())return;
        boolean wet=false;for(int actual:exactPools)if(actual>0){wet=true;break;}
        if(!wet)return;
        int[] pools=exactPools;
        out.order(1).submitCustomGeometry(poses,RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE),(pose,mesh)->{
            for(var a:water){
                int m=pools[a.basin.index()];if(m<=0)continue;
                float y=EtchBathLayout.surface(a.basin,m);
                float clipped=Math.min(y,cutAbove-.002f);
                if(clipped<=a.basin.y()+EtchBathLayout.FLOOR)continue;
                var p=a.panel;
                LiquidMesh.joinedVolume(1<<net.minecraft.core.Direction.UP.get3DDataValue(),pose,mesh,light,
                        p.x0(),clipped-.002f,p.z0(),p.x1(),clipped,p.z1(),0xb66baba6,0x98578486,0x703c6270);
            }
            // A single fine band marks the actual line against the
            // ceramic face. No strip across a shared pool or hand-off.
            for(var edge:wetEdges){
                int amount=pools[edge.basin.index()];if(amount<=0)continue;
                float y=EtchBathLayout.surface(edge.basin,amount)+.0015f;
                if(y>=cutAbove||y<=edge.basin.y()+EtchBathLayout.FLOOR+.004f)continue;
                var d=edge.rim.side();float wall=edge.rim.edge();
                float left=wall-(d.dx+d.dz)*.158f,right=wall-(d.dx+d.dz)*.181f;
                float lo=Math.min(left,right),hi=Math.max(left,right);
                float start=edge.start+.15f,end=edge.end-.15f;
                if(d.runsAlongX())LiquidMesh.cap(pose,mesh,light,start,y,lo,end,hi,0xbe8fc0b0);
                else LiquidMesh.cap(pose,mesh,light,lo,y,start,hi,end,0xbe8fc0b0);
            }
        });
    }

    private static void draw(Section a,float cut,int light,PoseStack.Pose pose,com.mojang.blaze3d.vertex.VertexConsumer mesh){
        float top=Math.min(a.y1,cut);
        if(top>a.y0)LiquidMesh.volume(pose,mesh,light,a.x0,a.y0,a.z0,a.x1,top,a.z1,a.top,a.side,a.floor);
    }
}
