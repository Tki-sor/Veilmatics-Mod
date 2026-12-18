package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BucketFlight;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The travelling buckets, load and two sprockets share a single closed-chain phase.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class BucketFlightRenderer implements BlockEntityRenderer<BucketFlight,BucketFlightRenderer.View> {
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.BUCKET_FLIGHT.getId(),()->(BlockEntityRendererProvider<BucketFlight,View>)ctx->new BucketFlightRenderer());}
    public static final class View extends BlockEntityRenderState {int h;int[] marks;float phase,cut;boolean near;}
    @Override public View createRenderState(){return new View();}
    @Override public AABB getRenderBoundingBox(BucketFlight f){return new AABB(f.getBlockPos()).expandTowards(0,f.visibleHeight(),0);}
    @Override public void extractRenderState(BucketFlight f,View v,float partial,Vec3 eye,ModelFeatureRenderer.@Nullable CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(f,v,partial,eye,overlay);
        v.h=f.visibleHeight();v.marks=f.marks();var l=f.getLevel();var pos=f.getBlockPos();
        v.phase=l==null?0:f.shownTravel(l.getGameTime(),partial);v.near=eye.distanceToSqr(pos.getX()+.5,Math.clamp(eye.y,pos.getY(),pos.getY()+v.h),pos.getZ()+.5)<25*25;
        v.cut=(float)(WorkshopCutaway.upperEdge()-pos.getY());
    }
    static final int METAL=0xff49636b,HUB=0xff99704f,DARK=0xff283c43;
    static void box(PoseStack.Pose m,VertexConsumer b,int light,float x,float y,float z,float X,float Y,float Z,int rgb){
        LiquidMesh.volume(m,b,light,x,y,z,X,Y,Z,rgb,shade(rgb,0.82f),shade(rgb,0.59f));
    }
    static int shade(int c,float factor){return 0xff000000|((int)(((c>>16)&255)*factor)<<16)|((int)(((c>>8)&255)*factor)<<8)|(int)((c&255)*factor);}
    static int fill(int mark){
        var item=BuiltInRegistries.ITEM.byId(mark>>>3);
        if(item==Items.RAW_IRON)return 0xffcaa78d;
        if(item==Items.RAW_COPPER)return 0xffbc865b;
        if(item==Items.SAND)return 0xffccbf96;
        if(item==ContentRegistry.CRUSHED_COPPER.get())return 0xffbc8775;
        if(item==ContentRegistry.CRUSHED_IRON.get())return 0xffa49d8c;
        return 0xff8e8a87;
    }
    /// Two faces per moving side plate keep the chain pitch readable through either guard.
    /// A single batch covers both runs and sprockets; the long-distance view needs no links.
    private static void plate(PoseStack.Pose m,VertexConsumer b,int light,BucketCircuit.Pose a,BucketCircuit.Pose e,int index){
        float dx=e.x()-a.x(),dy=e.y()-a.y(),inv=.025f/(float)Math.sqrt(dx*dx+dy*dy);
        float nx=-dy*inv,ny=dx*inv;
        for(int side=-1;side<=1;side+=2){
            float z=.5f+side*((index&1)==0?.095f:.108f);
            int tint=(index&1)==0?0xff455b62:0xff75858a;
            if(side==1){
                vertex(m,b,light,a.x()+nx,a.y()+ny,z,tint,side); vertex(m,b,light,a.x()-nx,a.y()-ny,z,tint,side);
                vertex(m,b,light,e.x()-nx,e.y()-ny,z,tint,side); vertex(m,b,light,e.x()+nx,e.y()+ny,z,tint,side);
            }else{
                vertex(m,b,light,e.x()+nx,e.y()+ny,z,tint,side); vertex(m,b,light,e.x()-nx,e.y()-ny,z,tint,side);
                vertex(m,b,light,a.x()-nx,a.y()-ny,z,tint,side); vertex(m,b,light,a.x()+nx,a.y()+ny,z,tint,side);
            }
        }
    }
    private static void vertex(PoseStack.Pose m,VertexConsumer b,int light,float x,float y,float z,int rgb,int normal){
        b.addVertex(m,x,y,z).setColor(rgb).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(m,0,0,normal);
    }
    /// A lone final piece must not look like four: metal and gravel show individual
    /// lumps, whereas loose sand forms a continuous bed whose depth follows the count.
    private static void cargo(PoseStack.Pose m,VertexConsumer b,int light,int mark,boolean near){
        int n=mark&7,rgb=fill(mark);
        if(!near){box(m,b,light,-.07f,-.056f,-.14f,.07f,-.011f+.021f*n,.14f,rgb);return;}
        if(BuiltInRegistries.ITEM.byId(mark>>>3)==Items.SAND){
            float y=-.045f+.024f*n;
            box(m,b,light,-.065f,-.06f,-.13f,.065f,y,.13f,rgb);
            box(m,b,light,-.046f,y,-.076f,.046f,y+.025f,.09f,rgb);return;
        }
        for(int j=0;j<n;j++){
            float x=(j==0||j==3?-.030f:.029f),z=(j<2?-.072f:.061f);
            float floor=-.055f,top=.012f+(j%3)*.012f;int col=(j&1)==0?rgb:shade(rgb,.88f);
            box(m,b,light,x-.030f,floor,z-.039f,x+.030f,top,z+.043f,col);
            box(m,b,light,x-.021f,top,z-.026f,x+.017f,top+.020f,z+.025f,col);
        }
    }
    @Override public void submit(View v,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        draw(v,pose,out);
    }
    static void draw(View v,PoseStack pose,SubmitNodeCollector out){
        if(v.h<2||v.cut<=0)return;
        var path=new BucketCircuit(v.h);int light=v.lightCoords;
        var layer=RenderTypes.entityCutoutCull(LiquidMesh.SPRITE);
        out.submitCustomGeometry(pose,layer,(m,b)->{
            for(float x:new float[]{.182f,.818f})box(m,b,light,x-.012f,.5f,.48f,x+.012f,Math.min(v.cut,v.h+.5f),.52f,DARK);
            if(v.near)for(int t=0;t<path.period();t+=4){
                var a=path.pose(v.phase+t+.12f);var e=path.pose(v.phase+t+3.88f);
                if(a.y()<=v.cut&&e.y()<=v.cut)plate(m,b,light,a,e,t/4);
            }
        });
        for(int d:new int[]{0,v.h}){
            if(d+.5f>v.cut)continue;
            pose.pushPose();pose.translate(.5,d+.5,.5);pose.rotateDegrees(Axis.ZP,v.phase*18);
            for(int spoke=0;spoke<4;spoke++){
                pose.rotateDegrees(Axis.ZP,45);
                out.submitCustomGeometry(pose,layer,(m,b)->{
                    box(m,b,light,-.31f,-.031f,-.05f,.31f,.031f,.05f,HUB);
                    box(m,b,light,-.13f,.25f,-.055f,.13f,.30f,.055f,METAL);
                    box(m,b,light,-.13f,-.30f,-.055f,.13f,-.25f,.055f,METAL);
                });
            }pose.popPose();
        }
        for(int i=0;i<path.buckets();i++){
            float angle=v.phase+i*BucketCircuit.PITCH;var at=path.pose(angle);
            if(at.y()>.18f+v.cut)continue;int mark=i<v.marks.length?v.marks[i]:0;
            pose.pushPose();pose.translate(at.x(),at.y(),.5);pose.rotateDegrees(Axis.ZP,at.roll());
            out.submitCustomGeometry(pose,layer,(m,b)->{
                box(m,b,light,-.1f,-.11f,-.17f,.1f,-.065f,.17f,METAL);
                box(m,b,light,-.10f,-.07f,-.17f,-.07f,.12f,.17f,METAL);
                box(m,b,light,.07f,-.07f,-.17f,.1f,.065f,.17f,METAL);
                if(v.near){
                    box(m,b,light,-.07f,-.065f,-.17f,.07f,.07f,-.14f,DARK);
                    box(m,b,light,-.07f,-.065f,.14f,.07f,.07f,.17f,DARK);
                    box(m,b,light,-.13f,.075f,.072f,-.07f,.115f,.128f,HUB);
                }
                if(mark!=0)cargo(m,b,light,mark,v.near);
            });pose.popPose();
        }
    }
}
