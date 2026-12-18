package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.*;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One moving mesh per carriage. Distance and frustum bounds follow the actual
/// paid rail position rather than disappearing as the home drive leaves view.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class BridgeBladeView implements BlockEntityRenderer<SawTrolley,BridgeBladeView.State>{
    public BridgeBladeView(BlockEntityRendererProvider.Context ignored){}
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.SAW_TROLLEY_ENTITY.getId(),()->(BlockEntityRendererProvider<SawTrolley,State>)BridgeBladeView::new);}
    public static final class State extends BlockEntityRenderState{Direction facing=Direction.NORTH;boolean show,near;double pos,turn;}
    @Override public State createRenderState(){return new State();}
    @Override public boolean shouldRenderOffScreen(){return true;}
    private static Direction along(SawTrolley b){return b.getBlockState().getValue(DressingMill.FACE).getClockWise();}
    @Override public AABB getRenderBoundingBox(SawTrolley b){var pos=b.getBlockPos().relative(along(b),b.at());return new AABB(pos).inflate(1.35,.25,1.35).expandTowards(0,-1,0);}
    @Override public boolean shouldRender(SawTrolley b,Vec3 eye){return eye.distanceToSqr(Vec3.atCenterOf(b.getBlockPos().relative(along(b),b.at())))<48*48;}
    @Override public void extractRenderState(SawTrolley b,State s,float partial,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(b,s,partial,eye,overlay);s.show=false;var l=b.getLevel();if(l==null)return;
        var p=b.getBlockPos();if(p.getY()-1>WorkshopCutaway.ceiling())return;
        s.facing=b.getBlockState().getValue(DressingMill.FACE);double now=l.getGameTime()+partial;s.pos=b.offset(now);
        var d=s.facing.getClockWise();double dist=eye.distanceToSqr(Vec3.atCenterOf(p).add(d.getStepX()*s.pos,-.1,d.getStepZ()*s.pos));
        if(dist>48*48)return;s.show=true;s.near=dist<23*23;s.turn=Math.min(now,b.cuttingUntil())*.38;
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose pose,float x,float y,float z,int tint,int light,float nx,float ny,float nz){
        v.addVertex(pose,x,y,z).setColor(tint).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
    }
    /// A true thin toothed disc, not a spinning cube. Its two faces are
    /// separately wound and shaded; the segmented rim is visible edge-on.
    static void blade(PoseStack.Pose p,VertexConsumer v,int light,double phase,boolean near){
        final int n=near?20:10;for(int i=0;i<n;i++){
            double a=phase+i*Math.PI*2/n,b=phase+(i+1)*Math.PI*2/n;
            float r0=!near||i%2==0?4.9f:4.55f,r1=!near||(i+1)%2==0?4.9f:4.55f;
            float y0=-10.45f+r0*(float)Math.cos(a),z0=r0*(float)Math.sin(a),y1=-10.45f+r1*(float)Math.cos(b),z1=r1*(float)Math.sin(b);
            int c=near&&i%7==0?0xff99a59f:0xff768783;
            for(int sign:new int[]{-1,1}){float x=sign*.43f;
                vertex(v,p,x,-10.45f,0,c,light,sign,0,0);
                vertex(v,p,x,sign>0?y0:y1,sign>0?z0:z1,c,light,sign,0,0);
                vertex(v,p,x,sign>0?y1:y0,sign>0?z1:z0,c,light,sign,0,0);
                vertex(v,p,x,-10.45f,0,c,light,sign,0,0);}
            float ny=(float)Math.cos((a+b)*.5),nz=(float)Math.sin((a+b)*.5);
            vertex(v,p,-.43f,y1,z1,0xff536864,light,0,ny,nz);vertex(v,p,.43f,y1,z1,0xff536864,light,0,ny,nz);
            vertex(v,p,.43f,y0,z0,0xff536864,light,0,ny,nz);vertex(v,p,-.43f,y0,z0,0xff536864,light,0,ny,nz);
        }
    }
    static void carriage(PoseStack.Pose p,VertexConsumer v,int light,double phase,boolean near){
        LiquidMesh.volume(p,v,light,-3.2f,6.7f,-5.7f,3.2f,8.9f,5.7f,0xff698584,0xff354b56,0xff243841);
        LiquidMesh.volume(p,v,light,-2.15f,-5.9f,-2,2.15f,6.8f,2,0xff956c46,0xff765138,0xff443b30);
        LiquidMesh.volume(p,v,light,-2.15f,-10.95f,-.85f,-.92f,-5.7f,.85f,0xff83999a,0xff445e68,0xff293c47);
        LiquidMesh.volume(p,v,light,-2.42f,-11.3f,-.92f,1.15f,-9.6f,.92f,0xffbd9265,0xff845d40,0xff4e4132);
        if(near)for(int z:new int[]{-5,5})for(int x:new int[]{-2,2})
            LiquidMesh.volume(p,v,light,x-.67f,7.35f,z-.75f,x+.67f,9.7f,z+.75f,0xff91a39b,0xff526063,0xff28363b);
        blade(p,v,light,phase,near);
    }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState cam){
        if(!s.show)return;var d=s.facing.getClockWise();pose.pushPose();pose.translate(.5+s.pos*d.getStepX(),0,.5+s.pos*d.getStepZ());
        pose.rotateDegrees(Axis.YP,switch(s.facing){case EAST->-90;case SOUTH->180;case WEST->90;default->0;});
        pose.scale(1f/16,1f/16,1f/16);out.submitCustomGeometry(pose,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->carriage(p,v,s.lightCoords,s.turn,s.near));pose.popPose();
    }
}
