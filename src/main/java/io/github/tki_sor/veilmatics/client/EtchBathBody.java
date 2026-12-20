package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchBathPlan.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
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
    // One block per tile: one actual painted texel per sixteenth of a block.
    private static final Identifier BRUSHED=Identifier.fromNamespaceAndPath("veilmatics","textures/block/etch_line_casting.png");
    private static final int N=1,E=2,S=4,W=8;
    private static final int NICKEL=0xffaebcb1, NICKEL_SIDE=0xff83948e, GRAPHITE=0xff455458;
    private static final float WALL_FOOT=.152f,WALL_SHOULDER=.135f;

    private record Section(float x0,float y0,float z0,float x1,float y1,float z1,
                           int top,int side,int floor) {}
    private record Mouth(int basin,Side outward,int edge,int at) {}
    record CapRun(int x0,int z,int x1,int mask) {
        float left(float inset){return x0+((mask&W)!=0?inset:0);}
        float right(float inset){return x1-((mask&E)!=0?inset:0);}
        float back(float inset){return z+((mask&N)!=0?inset:0);}
        float front(float inset){return z+1-((mask&S)!=0?inset:0);}
    }
    private record Water(Basin basin,CapRun footprint) {}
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
            for(var footprint:capRuns(basin)){
                // Cast bed sits off the shop floor; only real shoes meet the ground.
                skin.add(new Section(footprint.left(.085f),y+.072f,footprint.back(.085f),
                        footprint.right(.085f),y+.163f,footprint.front(.085f),STEEL_SIDE,STEEL_DARK,STEEL_DARK));
                skin.add(new Section(footprint.left(.013f),y+.163f,footprint.back(.013f),
                        footprint.right(.013f),y+EtchBathLayout.FLOOR,footprint.front(.013f),ENAMEL_DARK,STEEL_SIDE,STEEL_DARK));
                wetted.add(new Water(basin,footprint));
            }
            for(var rim:basin.rims()){
                int start=rim.from();boolean common=isShared(fitted,basin,rim,start);
                for(int at=start;at<rim.to();at++){
                    boolean shared=isShared(fitted,basin,rim,at);
                    if(at>start&&common!=shared){span(skin,fine,bends,wetEdges,basin,rim,start,at,common);start=at;}
                    common=shared;
                    if(!mouths.contains(new Mouth(basin.index(),rim.side(),rim.edge(),at)))continue;
                    if(start<at)span(skin,fine,bends,wetEdges,basin,rim,start,at,common);
                    // Keep the actual receiver's stroke clear; its sill is in the dry frame.
                    strip(skin,y,rim,at+.055f,at+.13f,.035f,.13f,.107f,.34f,COPPER,COPPER_SIDE,COPPER_DARK);
                    strip(skin,y,rim,at+.87f,at+.945f,.035f,.13f,.107f,.34f,COPPER,COPPER_SIDE,COPPER_DARK);
                    start=at+1;
                }
                if(start<rim.to())span(skin,fine,bends,wetEdges,basin,rim,start,rim.to(),common);
            }
            for(var joint:basin.elbows()){
                joint(fine,y,joint);
                if(Integer.bitCount(joint.quadrants())!=1)continue;
                int q=Integer.numberOfTrailingZeros(joint.quadrants());
                int sx=(q==0||q==3)?-1:1,sz=q<2?-1:1;
                float a=joint.x()+sx*.040f,b=joint.x()+sx*.272f,c=joint.z()+sz*.040f,d=joint.z()+sz*.272f;
                skin.add(new Section(Math.min(a,b),y+.006f,Math.min(c,d),Math.max(a,b),y+.166f,Math.max(c,d),
                        STEEL_SIDE,STEEL_DARK,STEEL_DARK));
            }
        }
        for(var terminal:fitted.electrodes())electrodes(skin,fine,terminal);
        return new EtchBathBody(fitted,skin,fine,wetted,wetEdges,bends);
    }

    /// Water follows the inner wall instead of covering the full block footprint. Adjacent
    /// connected interiors have no seams; a barrier in a loop still has two liner sides.
    static List<CapRun> capRuns(Basin basin){
        Map<Cell,Integer> mask=new HashMap<>();
        for(var rim:basin.rims())for(int at=rim.from();at<rim.to();at++){
            var cell=inside(basin,rim,at);
            mask.merge(cell,1<<rim.side().ordinal(),(a,b)->a|b);
        }
        var result=new ArrayList<CapRun>();
        int start=0,end=0,row=0,flags=0;boolean open=false;
        // Basin.cells() is in ascending y,z,x order.
        for(var cell:basin.cells()){
            int m=mask.getOrDefault(cell,0);
            if(open&&row==cell.z()&&end==cell.x()&&(flags&E)==0&&(m&W)==0&&((m^flags)&(N|S))==0){
                end=cell.x()+1;flags=(flags&~E)|(m&E);continue;
            }
            if(open)result.add(new CapRun(start,row,end,flags));
            open=true;start=cell.x();end=start+1;row=cell.z();flags=m;
        }
        if(open)result.add(new CapRun(start,row,end,flags));
        return result;
    }

    private static Cell inside(Basin basin,Rim rim,int at){
        var side=rim.side();int line=rim.edge()-Math.max(0,side.dx+side.dz);
        return side.runsAlongX()?new Cell(at,basin.y(),line):new Cell(line,basin.y(),at);
    }
    private static boolean isShared(EtchBathLayout fit,Basin basin,Rim rim,int at){
        var c=inside(basin,rim,at);var d=rim.side();
        return fit.basins().occupies(new Cell(c.x()+d.dx,c.y(),c.z()+d.dz));
    }

    /// A pair of nickel blades hangs off the actual outside bus, one at each edge of
    /// the wet station. The central opening remains wider than the loaded gripper.
    private static void electrodes(List<Section> skin,List<Section> fine,EtchBathLayout.Electrode terminal){
        var c=terminal.cell();var d=terminal.side();int at=d.runsAlongX()?c.x():c.z();
        var r=new Rim(d,(d.runsAlongX()?c.z():c.x())+Math.max(0,d.dx+d.dz),at,at+1);
        int y=c.y();
        for(float t:new float[]{EtchBathLayout.ELECTRODE_CENTER,1-EtchBathLayout.ELECTRODE_CENTER}){
            float p=at+t;
            strip(skin,y,r,p-.047f,p+.047f,-.103f,-.037f,.659f,.753f,ENAMEL,ENAMEL_SIDE,ENAMEL_DARK);
            strip(skin,y,r,p-.024f,p+.024f,-.114f,.224f,.690f,.726f,COPPER,COPPER_SIDE,COPPER_DARK);
            strip(skin,y,r,p-.032f,p+.032f,.186f,.226f,.303f,.692f,NICKEL,NICKEL_SIDE,GRAPHITE);
            strip(skin,y,r,p-.031f,p+.031f,.187f,.225f,.215f,.303f,GRAPHITE,STEEL_SIDE,STEEL_DARK);
            strip(fine,y,r,p-EtchBathLayout.RETAINER_HALF,p+EtchBathLayout.RETAINER_HALF,.176f,.233f,.657f,.687f,COPPER_SIDE,COPPER_DARK,STEEL_DARK);
        }
    }

    private static void span(List<Section> skin,List<Section> fine,List<Flange> folds,
                             List<Meniscus> edges,Basin basin,Rim rim,int from,int to,boolean shared){
        int y=basin.y();
        edges.add(new Meniscus(basin,rim,from,to));
        // The metal is a continuous folded profile: skirt, slanted shoulder,
        // rolled ceramic rim and the sloping lining. It does not repeat extrusions
        // or connector rings at the original construction cell boundary.
        if(!shared){
            fold(folds,rim,from,to,y,.083f,.096f,.011f,.164f,STEEL_DARK);
            fold(folds,rim,from,to,y,.011f,.164f,.011f,.394f,STEEL_SIDE);
            fold(folds,rim,from,to,y,.011f,.394f,.055f,.459f,STEEL);
        }else if(rim.side()==Side.EAST||rim.side()==Side.SOUTH){
            // One bridge extrusion across the partition, not two encased tubs.
            strip(skin,y,rim,from,to,-.058f,.058f,.177f,.459f,STEEL,STEEL_SIDE,STEEL_DARK);
        }
        fold(folds,rim,from,to,y,.055f,.459f,.067f,.513f,ENAMEL_SIDE);
        fold(folds,rim,from,to,y,.067f,.513f,.087f,EtchBathLayout.LIP,ENAMEL);
        fold(folds,rim,from,to,y,.087f,EtchBathLayout.LIP,.116f,EtchBathLayout.LIP,ENAMEL);
        fold(folds,rim,from,to,y,.116f,EtchBathLayout.LIP,.130f,.530f,ENAMEL_SIDE);
        fold(folds,rim,from,to,y,.130f,.530f,.135f,.508f,STEEL_DARK);
        fold(folds,rim,from,to,y,.135f,.508f,WALL_FOOT,EtchBathLayout.FLOOR,ENAMEL_DARK);
        if(!shared && to-from>=4){
            for(int at=from+2;at<to-1;at+=4){
                strip(skin,y,rim,at-.110f,at+.110f,.04f,.230f,.008f,.127f,STEEL_SIDE,STEEL_DARK,STEEL_DARK);
            }
        }
    }

    private static void fold(List<Flange> result,Rim rim,float from,float to,int y,
                             float a,float h0,float b,float h1,int tone){
        // Cut at tile boundaries only when compiling, not while rendering or by block.
        for(float lo=from;lo<to;){
            float hi=Math.min(to,(float)Math.floor(lo)+1);
            result.add(new Flange(rim,lo,hi,a,y+h0,b,y+h1,tone));lo=hi;
        }
    }

    private static void drawFold(Flange f,float cut,int light,PoseStack.Pose pose,com.mojang.blaze3d.vertex.VertexConsumer mesh){
        float a=f.inward0,b=f.inward1,y0=f.y0,y1=f.y1;
        if(Math.min(y0,y1)>=cut)return;
        var d=f.rim.side();float dh=y1-y0,dn=b-a;
        if(y0>cut){a=f.inward0+dn*((cut-f.y0)/dh);y0=cut;}
        if(y1>cut){b=f.inward0+dn*((cut-f.y0)/dh);y1=cut;}
        float length=(float)Math.hypot(dh,dn);
        if(length<.0002f)return;
        float nx=d.dx*dh/length,ny=dn/length,nz=d.dz*dh/length;
        boolean forward=d.runsAlongX()?d.dz>0:d.dx<0;
        float tileOrigin=(float)Math.floor(f.low);
        // Metric component of the fold length; top faces retain consistent UVs too.
        boolean tall=Math.abs(dh)>=Math.abs(dn);
        float baseY=(float)Math.floor(f.y0);
        for(int ii=0;ii<4;ii++){
            int i=forward?ii:(4-ii)%4;
            float inward=i<2?a:b;
            float along=i==0||i==3?f.low:f.high;
            float side=f.rim.edge()-(d.dx+d.dz)*inward;
            float x=d.runsAlongX()?along:side,z=d.runsAlongX()?side:along;
            mesh.addVertex(pose,x,i<2?y0:y1,z).setColor(f.tone)
                    .setUv(along-tileOrigin,tall?1f-((i<2?y0:y1)-baseY):.5f+inward)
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
            float a=j.x()+sx*.026f,b=j.x()+sx*.205f,c=j.z()+sz*.026f,d=j.z()+sz*.205f;
            fine.add(new Section(Math.min(a,b),y+.136f,Math.min(c,d),Math.max(a,b),y+.387f,Math.max(c,d),
                    STEEL,STEEL_SIDE,STEEL_DARK));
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

            if(close)for(var a:closeDetails)draw(a,cutAbove,light,pose,mesh);
        });
        if(showBody&&!bends.isEmpty())out.submitCustomGeometry(poses,RenderTypes.entitySolid(BRUSHED),(pose,mesh)->{
            for(var f:bends)drawFold(f,cutAbove,light,pose,mesh);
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
                var p=a.footprint;
                float t=Math.clamp((clipped-a.basin.y()-EtchBathLayout.FLOOR)/(.508f-EtchBathLayout.FLOOR),0f,1f);
                float inset=WALL_FOOT+(WALL_SHOULDER-WALL_FOOT)*t;
                LiquidMesh.cap(pose,mesh,light,p.left(inset),clipped,p.back(inset),p.right(inset),p.front(inset),0xb655999a);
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
                if(d.runsAlongX())LiquidMesh.cap(pose,mesh,light,start,y,lo,end,hi,0xb37caeab);
                else LiquidMesh.cap(pose,mesh,light,lo,y,start,hi,end,0xb37caeab);
            }
        });
    }

    private static void draw(Section a,float cut,int light,PoseStack.Pose pose,com.mojang.blaze3d.vertex.VertexConsumer mesh){
        float top=Math.min(a.y1,cut);
        if(top>a.y0)LiquidMesh.volume(pose,mesh,light,a.x0,a.y0,a.z0,a.x1,top,a.z1,a.top,a.side,a.floor);
    }
}
