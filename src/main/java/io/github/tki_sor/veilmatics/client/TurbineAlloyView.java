package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/// The variable pressure hull uses the original machinery sheet. Texture
/// repeats occur inside a continuous physical part, not at artificial
/// block seams. Triangles/quads are cached per clipped static fragment.
final class TurbineAlloyView {
    private static final Identifier ALLOY=Identifier.fromNamespaceAndPath("veilmatics","textures/block/rotary_iron.png");
    private static final WeakHashMap<AssemblyGeometry.Fragment,List<Paint>> MESH=new WeakHashMap<>();
    private record Knot(float x,float y,float z) {
        Knot between(Knot to,float t) {
            return new Knot(x+(to.x-x)*t,y+(to.y-y)*t,z+(to.z-z)*t);
        }
        float distance(Knot to) {
            float a=to.x-x,b=to.y-y,c=to.z-z;return (float)Math.sqrt(a*a+b*b+c*c);
        }
    }
    private record Paint(Knot a,Knot b,Knot c,Knot d,float nx,float ny,float nz,int tint,Swatch uv) {}
    private enum Swatch {
        CROWN(12,8), MACHINED(12,12), CAST(8,0), DEEP(4,0), CHAR(0,8), EDGE(12,0), STEEL(8,8), BRASS(8,4), COPPER(4,4), PATINA(8,12), GLAZE(12,12);
        final float u0,v0,u1,v1;
        Swatch(int u,int v){u0=(u+.06f)/16;v0=(v+.06f)/16;u1=(u+3.94f)/16;v1=(v+3.94f)/16;}
    }
    private TurbineAlloyView(){}

    static void world(PoseStack pose,SubmitNodeCollector out,AssemblyGeometry.Plan plan,
                      AssemblyGeometry.Mode mode,boolean detail,double y,int light){
        if(mode==AssemblyGeometry.Mode.RAW||plan.isEmpty())return;
        var sheets=plan.below(y).batches(mode,false);
        for(var batch:sheets){
            if(batch.sheet()!=null){MachineAssemblyView.worldBatch(pose,out,batch,detail,false,light);continue;}
            legacyBatch(pose,out,batch.pieces(),detail,light);
        }
    }
    private static void legacyBatch(PoseStack pose,SubmitNodeCollector out,List<AssemblyGeometry.Visible> slices,
                                    boolean detail,int light){
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(ALLOY),(frame,vertices)->{
            for(var part:slices){
                var shape=part.shape();
                if(!detail&&shape.detail())continue;
                var off=part.offset();
                for(var f:bake(shape)) {
                    var uv=f.uv;
                    vertex(vertices,frame,f.a,off,uv.u0,uv.v1,f,light);
                    vertex(vertices,frame,f.b,off,uv.u1,uv.v1,f,light);
                    vertex(vertices,frame,f.c,off,uv.u1,uv.v0,f,light);
                    vertex(vertices,frame,f.d,off,uv.u0,uv.v0,f,light);
                }
            }
        });
    }

    private static List<Paint> bake(AssemblyGeometry.Fragment shape) {
        synchronized (MESH) { return MESH.computeIfAbsent(shape,TurbineAlloyView::drape); }
    }

    private static Knot corner(AssemblyGeometry.Fragment b,int face,int v) {
        return new Knot(b.position(face,v,0),b.position(face,v,1),b.position(face,v,2));
    }
    private static List<Paint> drape(AssemblyGeometry.Fragment m){
        var list=new ArrayList<Paint>();
        for(int f=0;f<m.faces();f++){
            var a=corner(m,f,0);var b=corner(m,f,1);var c=corner(m,f,2);var d=corner(m,f,3);
            float nx=m.normal(f,0),ny=m.normal(f,1),nz=m.normal(f,2);
            int color=m.color(f);var material=ink(color,ny);
            float widest=Math.max(a.distance(b),d.distance(c));
            float longest=Math.max(a.distance(d),b.distance(c));
            // Long handmade seams still look like one tube: repeat the
            // grain at measured distances without adding extra metal flanges.
            final float pitch=.78f;
            int cols=Math.min(40,Math.max(1,(int)Math.ceil(widest/pitch)));
            int rows=Math.min(40,Math.max(1,(int)Math.ceil(longest/pitch)));
            for(int x=0;x<cols;x++){
                var lo=a.between(b,(float)x/cols);var hi=a.between(b,(float)(x+1)/cols);
                var up=d.between(c,(float)x/cols);var across=d.between(c,(float)(x+1)/cols);
                for(int g=0;g<rows;g++){
                    float t=(float)g/rows,s=(float)(g+1)/rows;
                    int tint=color==HorizontalTurbineFoundry.BONNET_TOP?0xffd0eced:color==HorizontalTurbineFoundry.FIN?0xffd8e7e5:color==HorizontalTurbineFoundry.METER_GLASS?0xffa0ffee:color==TurbineFoundry.LIVE?0xff8df7e2:color==TurbineFoundry.PORCELAIN?0xffffecc4:ny<-.65?0xffcdd9d7:0xffffffff;
                    list.add(new Paint(lo.between(up,t),hi.between(across,t),hi.between(across,s),lo.between(up,s),
                            nx,ny,nz,tint,material));
                }
            }
        }
        return List.copyOf(list);
    }
    private static Swatch ink(int c,float ny){
        if(c==HorizontalTurbineFoundry.BONNET_TOP)return Swatch.CROWN;
        if(c==HorizontalTurbineFoundry.FIN)return Swatch.MACHINED;
        if(c==HorizontalTurbineFoundry.BONNET_FLANK)return Swatch.EDGE;
        if(c==HorizontalTurbineFoundry.BONNET_LOW)return Swatch.STEEL;
        if(c==TurbineFoundry.PORCELAIN||c==TurbineFoundry.LIVE||c==HorizontalTurbineFoundry.METER_GLASS)return Swatch.GLAZE;
        if(c==TurbineFoundry.PAINT)return Swatch.CAST;
        if(c==TurbineFoundry.DOME)return Swatch.STEEL;
        if(c==TurbineFoundry.SOLE)return Swatch.CHAR;
        if(c==TurbineFoundry.WEB)return Swatch.DEEP;
        int r=c>>16&255,g=c>>8&255,b=c&255;
        if(r>g+25&&r>b+29)return r>155?Swatch.BRASS:Swatch.COPPER;
        if(r>g+9&&g>b+9)return Swatch.COPPER;
        if(r>70&&g>b&&r<g)return Swatch.PATINA;
        if(ny<-.65||r<35)return Swatch.CHAR;
        if(r>105)return Swatch.EDGE;
        if(r>60)return ny>.49?Swatch.EDGE:Swatch.STEEL;
        return ny>.40?Swatch.CAST:Swatch.DEEP;
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose p,Knot k,AssemblyGeometry.Point i,float u,float w,
                               Paint b,int light){
        v.addVertex(p,k.x+(float)i.x(),k.y+(float)i.y(),k.z+(float)i.z()).setColor(b.tint).setUv(u,w)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,b.nx,b.ny,b.nz);
    }
}
