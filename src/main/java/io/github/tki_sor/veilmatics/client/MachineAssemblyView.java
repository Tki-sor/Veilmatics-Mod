package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

/// A single submitter for already formed shape data. No per-frame model
/// assembly, world survey, inventory inference or paid-state changes.
public final class MachineAssemblyView {
    private static final boolean[] PASSES={false,true};
    private MachineAssemblyView() {}

    /// World cutaway operates on this client's displayed geometry only. Static
    /// shape ownership, obstruction and collision remain with the server.
    public static void world(PoseStack pose, SubmitNodeCollector out, AssemblyGeometry.Plan full,
                             AssemblyGeometry.Mode mode, boolean detail, double ceiling, int light) {
        if(full.isEmpty() || mode==AssemblyGeometry.Mode.RAW)return;
        var plan=full.below(ceiling);
        for(boolean liquid:PASSES)
            for(var batch:plan.batches(mode,liquid))worldBatch(pose,out,batch,detail,liquid,light);
    }

    /// PIP's custom geometry handles color-only models. Atlas pieces retain
    /// their actual sprite and full preview lighting, not a baked tint button.
    public static void benchAtlas(PoseStack pose,SubmitNodeCollector out,AssemblyGeometry.Plan plan,
                                  AssemblyGeometry.Mode mode,boolean detail) {
        for(boolean liquid:PASSES)
            for(var batch:plan.batches(mode,liquid))
                if(batch.sheet()!=null)worldBatch(pose,out,batch,detail,liquid,LightCoordsUtil.FULL_BRIGHT);
    }

    private static void worldBatch(PoseStack pose,SubmitNodeCollector out,AssemblyGeometry.Batch batch,
                                   boolean detail,boolean wet,int light){
        var sheet=batch.sheet()==null?LiquidMesh.SPRITE:batch.sheet();
        var renderer=wet?RenderTypes.entityTranslucentCull(sheet):RenderTypes.entitySolid(sheet);
        var sorted=wet?out.order(1):out;
        sorted.submitCustomGeometry(pose,renderer,
                (frame,vertices)->emit(batch.pieces(),detail,frame,vertices,light,true));
    }

    public static boolean colored(AssemblyGeometry.Plan plan,AssemblyGeometry.Mode mode,boolean transparent){
        for(var batch:plan.batches(mode,transparent))if(batch.sheet()==null)return true;
        return false;
    }
    public static void bench(AssemblyGeometry.Plan plan,AssemblyGeometry.Mode mode,boolean detail,boolean wet,
                             PoseStack.Pose pose,VertexConsumer out) {
        for(var batch:plan.batches(mode,wet))
            if(batch.sheet()==null)emit(batch.pieces(),detail,pose,out,0,false);
    }

    private static void emit(java.util.List<AssemblyGeometry.Visible> pieces,boolean detail,
                             PoseStack.Pose pose,VertexConsumer out,int light,boolean world) {
        for(var piece:pieces) {
            var shape=piece.shape();
            if(!detail && shape.detail())continue;
            var pos=piece.offset();
            float dx=(float)pos.x(),dy=(float)pos.y(),dz=(float)pos.z();
            for(int face=0;face<shape.faces();face++) {
                int color=shape.color(face);
                float nx=shape.normal(face,0),ny=shape.normal(face,1),nz=shape.normal(face,2);
                if(!world)color=shade(color,nx,ny,nz);
                for(int vertex=0;vertex<4;vertex++){
                    var next=out.addVertex(pose,dx+shape.position(face,vertex,0),dy+shape.position(face,vertex,1),
                            dz+shape.position(face,vertex,2)).setColor(color);
                    if(world){
                        float u=shape.sheet()==null?LiquidMesh.WHITE:shape.u(face,vertex);
                        float v=shape.sheet()==null?LiquidMesh.WHITE:shape.v(face,vertex);
                        next.setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
                    }
                }
            }
        }
    }

    private static int shade(int c,float x,float y,float z) {
        double gain=Math.clamp(.80+y*.17-x*.085-z*.075,.43,1.16);
        return c&0xff000000
                |Math.min(255,(int)((c>>16&255)*gain))<<16
                |Math.min(255,(int)((c>>8&255)*gain))<<8
                |Math.min(255,(int)((c&255)*gain));
    }
}
