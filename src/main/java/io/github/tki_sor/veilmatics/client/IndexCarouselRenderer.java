package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.*;
import io.github.tki_sor.veilmatics.server.IndexCarrier;
import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.core.registries.ClientRegistries;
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

/// Fixed radial workheads stay on the floor. Only the segmented platen and
/// the products clamped to its four locating pins follow the index movement.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class IndexCarouselRenderer implements BlockEntityRenderer<IndexCarrier,IndexCarouselRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.ASSEMBLY_INDEX_CARRIER.getId(),
            () -> (BlockEntityRendererProvider<IndexCarrier,State>) c -> new IndexCarouselRenderer());
    }
    public static final class State extends BlockEntityRenderState {
        int[] nest=new int[4];float[] arms=new float[4];int route,feed,sense;float turn,ram,fraction;boolean formed;SolidView eye;
    }
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(IndexCarrier c){return new AABB(c.getBlockPos()).inflate(2.1,.25,2.1);}
    @Override public void extractRenderState(IndexCarrier c,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(c,s,partial,camera,overlay);
        var pos=c.getBlockPos();var l=c.getLevel();s.formed=l!=null&&c.formed()&&pos.getY()<=WorkshopCutaway.ceiling();
        if(!s.formed)return;
        s.eye=new SolidView((camera.x()-pos.getX()-.5)*16,(camera.y()-pos.getY())*16,(camera.z()-pos.getZ()-.5)*16);
        s.feed=switch(c.main()){case EAST->1;case SOUTH->2;case WEST->3;default->0;};s.sense=c.reverse()?-1:1;
        s.fraction=c.turning()?Math.clamp((l.getGameTime()-c.sweepTime()+partial)/IndexCarousel.TURN_TICKS,0,1):0;
        s.turn=c.angle()+s.fraction*s.fraction*(3-2*s.fraction);s.route=c.job();
        for(int i=0;i<4;i++){
            s.nest[i]=c.nest(i);
            float paid=c.stationWork(i)/(float)IndexCarousel.STAGE_J;
            s.arms[i]=c.turning()?0:Math.min(1,Math.min(paid/.4f,(1-paid)/.31f));
        }
        float t=(float)c.ram()/IndexCarousel.STAGE_J;
        s.ram=Math.min(1,Math.min(t/.55f,(1-t)/.27f)); // all jaws clear before the table turns
    }
    private static final int DARK=0xff223540,EDGE=0xff48616a,BASE=0xff334953,BRONZE=0xff995e40,BRASS=0xffd79a62,IRON=0xffa8b9b9,INK=0xff17282f,CYAN=0xff70cbbd;
    private static final float[] X=new float[33],Z=new float[33];
    static {for(int i=0;i<=32;i++){X[i]=(float)Math.sin(i*Math.TAU/32);Z[i]=(float)Math.cos(i*Math.TAU/32);}}
    private static void vertex(PoseStack.Pose p,VertexConsumer v,int light,float x,float y,float z,float nx,float ny,float nz,int color){
        v.addVertex(p,x,y,z).setColor(color).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,nx,ny,nz);
    }
    private static void annulus(PoseStack.Pose p,VertexConsumer v,int l,float inner,float outer,float low,float high,int top,int edge){
        for(int i=0;i<32;i++){
            int j=i+1;
            vertex(p,v,l,X[i]*outer,high,Z[i]*outer,0,1,0,top);vertex(p,v,l,X[j]*outer,high,Z[j]*outer,0,1,0,top);
            vertex(p,v,l,X[j]*inner,high,Z[j]*inner,0,1,0,top);vertex(p,v,l,X[i]*inner,high,Z[i]*inner,0,1,0,top);
            float nx=(X[i]+X[j])*.5f,nz=(Z[i]+Z[j])*.5f;
            vertex(p,v,l,X[i]*outer,low,Z[i]*outer,nx,0,nz,edge);vertex(p,v,l,X[j]*outer,low,Z[j]*outer,nx,0,nz,edge);
            vertex(p,v,l,X[j]*outer,high,Z[j]*outer,nx,0,nz,edge);vertex(p,v,l,X[i]*outer,high,Z[i]*outer,nx,0,nz,edge);
            vertex(p,v,l,X[i]*inner,low,Z[i]*inner,-nx,0,-nz,edge);vertex(p,v,l,X[i]*inner,high,Z[i]*inner,-nx,0,-nz,edge);
            vertex(p,v,l,X[j]*inner,high,Z[j]*inner,-nx,0,-nz,edge);vertex(p,v,l,X[j]*inner,low,Z[j]*inner,-nx,0,-nz,edge);
        }
    }
    private static SolidView eye(SolidView e,float deg){double a=Math.toRadians(deg),c=Math.cos(a),s=Math.sin(a);return new SolidView(e.x()*c-e.z()*s,e.y(),e.x()*s+e.z()*c);}
    private static void b(SolidView e,PoseStack.Pose p,VertexConsumer v,int l,float x,float y,float z,float X,float Y,float Z,int t,int w){LiquidMesh.solid(e,p,v,l,x,y,z,X,Y,Z,t,w,DARK);}
    @Override public void submit(State s,PoseStack stack,SubmitNodeCollector out,CameraRenderState camera){
        if(s.formed) draw(s,stack,out);
    }
    // Research shows a lawful four-stop example through the very same machine mesh.
    static void exhibit(io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas c,float tick){
        var src=io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ASSEMBLY_INDEXER.get().defaultBlockState();
        c.block(src,0,0,0,1);
        for(Direction d:Direction.Plane.HORIZONTAL)c.block(ContentRegistry.ASSEMBLY_NEST.get().defaultBlockState(),d.getStepX(),0,d.getStepZ(),1);
        c.block(ContentRegistry.ASSEMBLY_RAM.get().defaultBlockState(),0,0,-2,1);
        c.block(ContentRegistry.STOCK_GRIP.get().defaultBlockState(),0,0,2,1);
        c.block(ContentRegistry.STOCK_GRIP.get().defaultBlockState(),-2,0,0,1);
        c.block(ContentRegistry.TRANSFER_TRAY.get().defaultBlockState(),2,0,0,1);
        var s=new State();s.lightCoords=net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;s.formed=true;s.feed=2;s.sense=1;s.route=IndexCarousel.CELLS;
        float q=(tick%40)/10f;int step=(int)q;float dwell=q-step;float t=Math.clamp((dwell-.8f)*5,0,1);s.turn=step+t*t*(3-2*t);
        s.fraction=t;for(int i=0;i<4;i++)s.arms[i]=dwell>.8f?0:Math.min(1,Math.min(dwell/.32f,(.8f-dwell)/.25f));
        s.ram=dwell>.8f?0:Math.min(1,Math.min(dwell/.44f,(.8f-dwell)/.22f));
        for(int i=0;i<4;i++)s.nest[i]=switch((i+step)&3){case 0->IndexCarousel.PLATES;case 1->IndexCarousel.INSERT;case 2->dwell>.78f?IndexCarousel.PRODUCT:IndexCarousel.INSERT;default->dwell<.8f?IndexCarousel.PRODUCT:0;};
        // The workbench rotates displayed world coordinates by 180 degrees.
        double a=Math.toRadians(c.yaw()+180),b=Math.toRadians(c.pitch());s.eye=new SolidView(800*Math.sin(a)*Math.cos(b),800*Math.sin(b),800*Math.cos(a)*Math.cos(b));
        var st=c.pose();st.pushPose();st.rotateDegrees(Axis.YP,180);st.translate(-.5,-.5,-.5);draw(s,st,c.out());st.popPose();
    }
    private static void draw(State s,PoseStack stack,SubmitNodeCollector out){
        stack.pushPose();stack.translate(.5,0,.5);stack.scale(1/16f,1/16f,1/16f);
        out.submitCustomGeometry(stack,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            int l=s.lightCoords;
            // A bearing race carries the annular tooling plate. Material is only
            // present under the four pallet mounts; their open webs reveal the drive.
            annulus(p,v,l,15.15f,18.5f,4.4f,5.86f,BASE,DARK);
            annulus(p,v,l,13.2f,18.75f,6.15f,7.32f,EDGE,BRONZE);
            annulus(p,v,l,17.55f,18.29f,7.32f,7.46f,BRONZE,DARK);
            annulus(p,v,l,3.17f,5.02f,5.8f,8.06f,BASE,DARK);
            annulus(p,v,l,2.08f,3.94f,8.07f,8.49f,BRONZE,BASE);
            annulus(p,v,l,.08f,2.20f,8.26f,8.73f,EDGE,DARK);
            for(int i=0;i<4;i++){
                float phi=-90*(s.feed+s.sense*(i+s.turn));var t=p.copy();t.rotateDegrees(Axis.YP,phi);var e=eye(s.eye,phi);
                // Radial webs, bolted to the hub, rotate with the occupied nest.
                b(e,t,v,l,-1.84f,5.33f,-14.02f,1.84f,6.63f,-3.94f,BASE,DARK);
                for(int sign=-1;sign<=1;sign+=2){
                    b(e,t,v,l,sign*1.47f-.29f,6.64f,-12.83f,sign*1.47f+.29f,7.17f,-4.48f,EDGE,BASE);
                    b(e,t,v,l,sign*2.36f-.48f,7.72f,-7.72f,sign*2.36f+.48f,8.14f,-6.77f,BRONZE,DARK);
                }
                b(e,t,v,l,-3.57f,6.66f,-9.64f,3.57f,7.73f,-6.75f,BASE,DARK);
                b(e,t,v,l,-3.6f,7.46f,-17.85f,3.6f,8.0f,-8.35f,BASE,DARK);
                b(e,t,v,l,-1.08f,5.76f,-19.15f,1.08f,6.30f,-17.63f,BRASS,BRONZE);
                b(e,t,v,l,-3.55f,8.0f,-17.65f,-2.95f,8.75f,-10.1f,IRON,EDGE);
                b(e,t,v,l,2.96f,8.0f,-17.65f,3.55f,8.75f,-10.1f,IRON,EDGE);
                b(e,t,v,l,-2.5f,8.0f,-11.35f,-1.8f,8.8f,-10.7f,BRASS,BRONZE);
                b(e,t,v,l,1.8f,8.0f,-11.35f,2.5f,8.8f,-10.7f,BRASS,BRONZE);
                int piece=s.nest[i];
                if(piece==IndexCarousel.PLATES || piece==IndexCarousel.INSERT){
                    int metal=s.route==IndexCarousel.CABLE?BRASS:IRON;
                    for(int layer=0;layer<2;layer++)b(e,t,v,l,-2.45f,8.01f+.55f*layer,-16.5f,2.45f,8.49f+.55f*layer,-12.1f,metal,EDGE);
                    if(piece==IndexCarousel.INSERT)b(e,t,v,l,-1.45f,9.07f,-15.7f,1.45f,9.55f,-13.05f,s.route==IndexCarousel.CELLS?CYAN:IRON,BASE);
                }else if(piece==IndexCarousel.PRODUCT){
                    if(s.route==IndexCarousel.CELLS){for(int j=-1;j<=1;j+=2){
                        b(e,t,v,l,j*1.5f-1.05f,8,-16.3f,j*1.5f+1.05f,10.25f,-12f,BRONZE,BASE);
                        b(e,t,v,l,j*1.5f-.62f,10.26f,-15f,j*1.5f+.62f,10.5f,-13.1f,CYAN,EDGE);
                    }}else for(int j=-2;j<=2;j++)b(e,t,v,l,j-.35f,8,-16.6f,j+.35f,9,-12f,BRASS,BRONZE);
                }
                // Fixed radial mechanisms: a slide for sheet stock, opposing
                // inserter jaws, a press saddle, and a genuinely forked exit.
                phi=-90*(s.feed+s.sense*i);t=p.copy();t.rotateDegrees(Axis.YP,phi);e=eye(s.eye,phi);
                b(e,t,v,l,-2.35f,5.0f,-27.5f,2.35f,6.35f,-19.1f,BASE,DARK);
                float arm=s.arms[i];
                if(i==0){
                    float z=3.7f*arm; // loading fork is out of the swept diameter during indexing
                    b(e,t,v,l,-2.35f,6.4f,-26+z,2.35f,7.25f,-20+z,IRON,BASE);
                    for(int sign=-1;sign<=1;sign+=2)b(e,t,v,l,sign*1.1f-.35f,7.15f,-20.2f+z,sign*1.1f+.35f,7.85f,-18.8f+z,BRASS,BRONZE);
                    // Detent comes out of the toothed rim before it turns.
                    float detent= s.fraction>0 && s.fraction<1 ? 1.1f : 0;
                    b(e,t,v,l,5.25f,5.15f,-19.95f-detent,6.25f,6.42f,-17.2f-detent,BRASS,BRONZE);
                }
                if(i==1){
                    float z=3.65f*arm,gap=2.17f-.71f*arm;
                    b(e,t,v,l,-2.6f,7.48f,-24.3f+z,2.6f,8.1f,-22.4f+z,EDGE,BASE);
                    for(int sign=-1;sign<=1;sign+=2)b(e,t,v,l,sign*gap-.35f,7.65f,-22.6f+z,sign*gap+.35f,8.62f,-18.8f+z,BRASS,BRONZE);
                }
                if(i==3){
                    var fork=t.copy();fork.translate(-3.8f,0,-21.4f);float angle=-9-32*arm;fork.rotateDegrees(Axis.YP,angle);
                    var fe=eye(e.relativeTo(-3.8f,0,-21.4f),angle);
                    b(fe,fork,v,l,-.7f,6.45f,-.7f,.7f,8.18f,.7f,IRON,BASE);
                    b(fe,fork,v,l,-.45f,7.4f,-.2f,.45f,8.12f,3.95f,BRASS,BRONZE);
                    b(fe,fork,v,l,.1f,7.4f,3.32f,2.65f,8.13f,3.95f,BRASS,BRONZE);
                }
                if(i==2){
                    b(e,t,v,l,-3.65f,0,-32.8f,3.65f,13.8f,-26.9f,BASE,EDGE);
                    b(e,t,v,l,-2.75f,12.3f,-31,2.75f,15.05f,-12.3f,EDGE,BASE);
                    for(int side=-1;side<=1;side+=2){
                        b(e,t,v,l,side*2.42f-.24f,14.91f,-29.75f,side*2.42f+.24f,15.50f,-15.38f,BASE,DARK);
                        b(e,t,v,l,side*1.56f-.24f,15.04f,-15.9f,side*1.56f+.24f,15.52f,-13.57f,BRASS,BRONZE);
                    }
                    b(e,t,v,l,-1.10f,15.06f,-16.08f,1.10f,16.30f,-13.42f,BRONZE,BASE);
                    b(e,t,v,l,-1.0f,10.5f-1.8f*s.ram,-15.85f,1,13f,-13.85f,IRON,BRONZE);
                    b(e,t,v,l,-2.5f,10.30f-1.8f*s.ram,-16.6f,2.5f,11.2f-1.8f*s.ram,-13.0f,BRONZE,BASE);
                }
            }
        });stack.popPose();
    }
}
