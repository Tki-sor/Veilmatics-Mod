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
    static final int METAL=0xff556f76,HUB=0xffbb8f68,DARK=0xff233941,LIP=0xff879f9f;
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
            float z=.5f+side*((index&1)==0?.100f:.112f);
            int tint=(index&1)==0?0xff526b76:0xff839897;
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
    /// The back ties follow only installed guides, never cross the viewing side,
    /// and stay independent of the loop phase. No extra member above the actual head.
    private static void braces(View v,PoseStack.Pose m,VertexConsumer out,int light){
        for(int y=2;y<v.h;y+=2){
            if(y+.18f>v.cut)break;
            box(m,out,light,.089f,y+.095f,.752f,.911f,y+.17f,.819f,METAL);
            box(m,out,light,.084f,y+.062f,.744f,.151f,y+.178f,.829f,DARK);
            box(m,out,light,.849f,y+.062f,.744f,.916f,y+.178f,.829f,DARK);
        }
    }
    private static void spindle(PoseStack pose,SubmitNodeCollector out,int light,int level,float phase){
        final var layer=RenderTypes.entityCutoutCull(LiquidMesh.SPRITE);
        pose.pushPose();pose.translate(.5,level+.5,.5);pose.rotateDegrees(Axis.ZP,phase*18);
        out.submitCustomGeometry(pose,layer,(m,b)->{
            box(m,b,light,-.067f,-.067f,-.202f,.067f,.067f,.198f,HUB);
            box(m,b,light,-.096f,-.096f,-.17f,.096f,.096f,-.10f,DARK);
            box(m,b,light,-.095f,-.095f,.113f,.095f,.095f,.165f,METAL);
            box(m,b,light,-.055f,-.055f,-.229f,.055f,.055f,-.202f,LIP);
        });
        for(int tooth=0;tooth<8;tooth++){
            int number=tooth;
            pose.rotateDegrees(Axis.ZP,45);
            out.submitCustomGeometry(pose,layer,(m,b)->{
                box(m,b,light,-.032f,.061f,-.080f,.032f,.275f,.080f,METAL);
                box(m,b,light,-.115f,.248f,-.091f,.115f,.292f,.091f,DARK);
                box(m,b,light,-.036f,.285f,-.093f,.036f,.32f,.093f,number==0?HUB:LIP);
            });
        }
        pose.popPose();
    }
    private static void bucket(PoseStack.Pose m,VertexConsumer b,int light,int mark,boolean near){
        // Wide along the pin, narrow across the running clearance. Draw the low
        // outward lip and the rising rear against a genuinely open interior.
        box(m,b,light,-.069f,-.105f,-.181f,.060f,-.066f,.181f,DARK);
        box(m,b,light,-.087f,-.067f,-.199f,-.062f,.125f,.199f,METAL);
        box(m,b,light,.050f,-.069f,-.198f,.075f,.039f,.198f,METAL);
        box(m,b,light,.063f,.036f,-.207f,.087f,.073f,.207f,LIP);
        for(int side=-1;side<=1;side+=2){
            float z=side<0?-.203f:.174f;
            box(m,b,light,-.065f,-.072f,z,.063f,.026f,z+.029f,METAL);
            box(m,b,light,-.064f,.025f,z,.022f,.081f,z+.027f,DARK);
        }
        if(near){
            box(m,b,light,-.101f,.037f,-.11f,-.078f,.09f,-.066f,HUB);
            box(m,b,light,-.101f,.037f,.066f,-.078f,.09f,.11f,HUB);
        }
        if(mark!=0)cargo(m,b,light,mark,near);
    }
    @Override public void submit(View v,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        draw(v,pose,out);
    }
    static void draw(View v,PoseStack pose,SubmitNodeCollector out){
        if(v.h<2||v.cut<=0)return;
        var path=new BucketCircuit(v.h);int light=v.lightCoords;
        var layer=RenderTypes.entityCutoutCull(LiquidMesh.SPRITE);
        out.submitCustomGeometry(pose,layer,(m,b)->{
            braces(v,m,b,light);
            if(v.cut>.5f)for(float x:new float[]{.182f,.818f})
                box(m,b,light,x-.012f,.5f,.475f,x+.012f,Math.min(v.cut,v.h+.5f),.525f,DARK);
            if(v.near)for(int t=0;t<path.period();t+=4){
                var a=path.pose(v.phase+t+.12f);var e=path.pose(v.phase+t+3.88f);
                if(a.y()<=v.cut&&e.y()<=v.cut)plate(m,b,light,a,e,t/4);
            }
        });
        for(int d:new int[]{0,v.h})if(d+.5f<=v.cut)spindle(pose,out,light,d,v.phase);
        for(int i=0;i<path.buckets();i++){
            float angle=v.phase+i*BucketCircuit.PITCH;var at=path.pose(angle);
            if(at.y()>.18f+v.cut)continue;int mark=i<v.marks.length?v.marks[i]:0;
            pose.pushPose();pose.translate(at.x(),at.y(),.5);pose.rotateDegrees(Axis.ZP,at.roll());
            out.submitCustomGeometry(pose,layer,(m,b)->bucket(m,b,light,mark,v.near));
            pose.popPose();
        }
    }
}
