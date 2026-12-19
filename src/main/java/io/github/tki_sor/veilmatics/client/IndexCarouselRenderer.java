package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.*;
import io.github.tki_sor.veilmatics.server.IndexCarrier;
import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import io.github.tki_sor.veilmatics.simulation.IndexSweptSpace;
import net.minecraft.client.renderer.*;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Fixed radial workheads stay on the floor. Only the segmented platen and
/// the products clamped to its four locating pins follow the index movement.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class IndexCarouselRenderer implements BlockEntityRenderer<IndexCarrier,IndexCarouselRenderer.State> {
    private static DeckIcons exhibitIcons; // replaced on renderer/resource reload
    private final DeckIcons icons;
    private IndexCarouselRenderer(BlockEntityRendererProvider.Context context){icons=new DeckIcons(context.itemModelResolver());exhibitIcons=icons;}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.ASSEMBLY_INDEX_CARRIER.getId(),
            () -> (BlockEntityRendererProvider<IndexCarrier,State>) IndexCarouselRenderer::new);
    }
    public static final class State extends BlockEntityRenderState {
        // At most three resolved item models per recipe, never one resolver per tray.
        ItemStackRenderState stockIcon,insertIcon,productIcon;
        Item stockKind,insertKind,productKind;
        int[] nest=new int[4];float[] arms=new float[4], work=new float[4];int route,feed,sense;float turn,ram,fraction;boolean formed,unlock;SolidView eye;
    }
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(IndexCarrier c){return new AABB(c.getBlockPos()).inflate(2.1,.9,2.1);}
    @Override public void extractRenderState(IndexCarrier c,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(c,s,partial,camera,overlay);
        var pos=c.getBlockPos();var l=c.getLevel();s.formed=l!=null&&c.formed()&&pos.getY()<=WorkshopCutaway.ceiling();
        if(!s.formed)return;
        s.eye=new SolidView((camera.x()-pos.getX()-.5)*16,(camera.y()-pos.getY())*16,(camera.z()-pos.getZ()-.5)*16);
        s.feed=switch(c.main()){case EAST->1;case SOUTH->2;case WEST->3;default->0;};s.sense=c.reverse()?-1:1;
        s.turn=c.turnPose(l.getGameTime(),partial);
        s.fraction=s.turn-(float)Math.floor(s.turn);
        s.unlock=c.turning()||s.fraction>0;
        s.route=c.job();
        resolveMaterials(s,icons,l);
        for(int i=0;i<4;i++){
            s.nest[i]=c.nest(i);
            float paid=c.visualWork(i,l.getGameTime(),partial)/IndexCarousel.STAGE_J;
            s.work[i]=paid;
            s.arms[i]=s.unlock?0:Math.min(1,Math.min(paid/.4f,(1-paid)/.31f));
        }
        float t=s.work[2];
        s.ram=s.unlock?0:press(t);
    }
    private static void resolveMaterials(State s,DeckIcons icons,net.minecraft.world.level.Level l){
        if(s.route!=IndexCarousel.NO_JOB){
            boolean cells=s.route==IndexCarousel.CELLS;
            s.stockKind=cells?ContentRegistry.STEEL_PLATE.get():Items.COPPER_INGOT;
            s.insertKind=cells?ContentRegistry.ETCHED_CRYSTAL.get():ContentRegistry.IRON_PLATE.get();
            s.productKind=cells?ContentRegistry.MOON_CELL.get():ContentRegistry.POWER_CABLE_ITEM.get();
            s.stockIcon=icons.icon(s.stockKind,l);s.insertIcon=icons.icon(s.insertKind,l);s.productIcon=icons.icon(s.productKind,l);
        }else{s.stockIcon=null;s.insertIcon=null;s.productIcon=null;}
    }
    private static float rise(float a,float lo,float hi){
        float x=Math.clamp((a-lo)/(hi-lo),0,1);return x*x*(3-2*x);
    }
    private static float press(float t){return rise(t,.14f,.58f)*(1-rise(t,.71f,.985f));}
    private static float feedStroke(float t){return rise(t,.02f,.63f);}
    private static float releaseStroke(float t){return rise(t,.15f,.85f);}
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
        var sceneLevel=net.minecraft.client.Minecraft.getInstance().level;
        if(sceneLevel!=null && exhibitIcons!=null)resolveMaterials(s,exhibitIcons,sceneLevel);
        float q=(tick%40)/10f;int step=(int)q;float dwell=q-step;float t=Math.clamp((dwell-.8f)*5,0,1);s.turn=step+t*t*(3-2*t);
        s.fraction=t;s.unlock=t>0;for(int i=0;i<4;i++){s.work[i]=Math.min(1,dwell/.8f);s.arms[i]=dwell>.8f?0:Math.min(1,Math.min(dwell/.32f,(.8f-dwell)/.25f));}
        s.ram=s.unlock?0:press(s.work[2]);
        for(int i=0;i<4;i++)s.nest[i]=switch((i+step)&3){case 0->IndexCarousel.PLATES;case 1->IndexCarousel.INSERT;case 2->dwell>.78f?IndexCarousel.PRODUCT:IndexCarousel.INSERT;default->dwell<.8f?IndexCarousel.PRODUCT:0;};
        // The workbench rotates displayed world coordinates by 180 degrees.
        double a=Math.toRadians(c.yaw()+180),b=Math.toRadians(c.pitch());s.eye=new SolidView(800*Math.sin(a)*Math.cos(b),800*Math.sin(b),800*Math.cos(a)*Math.cos(b));
        var st=c.pose();st.pushPose();st.rotateDegrees(Axis.YP,180);st.translate(-.5,-.5,-.5);draw(s,st,c.out());st.popPose();
    }
    private static float cargo(State s,PoseStack poses,SubmitNodeCollector out,ItemStackRenderState icon, Item kind,
                              float x,float y,float z,float span,float height){
        if(icon==null)return 0;
        poses.pushPose();poses.translate(x,y,z);
        float actual=CarriedPart.bed(icon,poses,out,s.lightCoords,span,height,CarriedPart.upright(kind,icon.getModelBoundingBox()));
        poses.popPose();return actual;
    }
    // The same palette/shape the player just loaded or will receive on the belt.
    // Put the loose insert in the two fingers until release; never draw a duplicate on the pallet.
    private static void payloads(State s,PoseStack poses,SubmitNodeCollector out){
        for(int i=0;i<4;i++){
            int stop=(i+Math.round(s.turn))&3,piece=s.nest[i];float w=s.work[1];
            if(piece!=IndexCarousel.PLATES && piece!=IndexCarousel.INSERT && piece!=IndexCarousel.PRODUCT)continue;
            float feed=stop==0&&!s.unlock&&piece==IndexCarousel.PLATES?1-feedStroke(s.work[0]):0;
            float eject=stop==3&&!s.unlock&&piece==IndexCarousel.PRODUCT?releaseStroke(s.work[3]):0;
            poses.pushPose();poses.rotateDegrees(Axis.YP,-90*(s.feed+s.sense*(i+s.turn)));
            float z=-14.34f-9.65f*feed-11.2f*eject;
            if(piece==IndexCarousel.PRODUCT){
                int count=s.route==IndexCarousel.CELLS?2:8;
                for(int k=0;k<count;k++){
                    float x=s.route==IndexCarousel.CELLS?(k-.5f)*2.18f:((k%4)-1.5f)*1.06f;
                    float dz=s.route==IndexCarousel.CELLS?0:((k/4)-.5f)*1.62f;
                    cargo(s,poses,out,s.productIcon,s.productKind,x,8.095f,z+dz,count==2?2.30f:1.47f,count==2?1.84f:.91f);
                }
            }else{
                float stackY=8.08f;
                for(int k=0;k<2;k++)stackY+=cargo(s,poses,out,s.stockIcon,s.stockKind,0,stackY,z,4.47f,.54f);
                if(piece==IndexCarousel.INSERT){
                    boolean inGripper=stop==1&&!s.unlock&&w<.64f;
                    float slide=rise(w,.15f,.45f)*(1-rise(w,.76f,.99f));
                    float grab=rise(w,.43f,.6f)*(1-rise(w,.64f,.76f));
                    float y=12.75f-2.90f*(1-rise(w,0,.15f))-3.49f*grab;
                    cargo(s,poses,out,s.insertIcon,s.insertKind,0,inGripper?y-.16f:stackY,inGripper?-22.2f+7.96f*slide:z,3.05f,.52f);
                }
            }
            poses.popPose();
        }
    }
    private static void draw(State s,PoseStack stack,SubmitNodeCollector out){
        stack.pushPose();stack.translate(.5,0,.5);stack.scale(1/16f,1/16f,1/16f);
        out.submitCustomGeometry(stack,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            int l=s.lightCoords;
            // A bearing race carries the annular tooling plate. Material is only
            // present under the four pallet mounts; their open webs reveal the drive.
            annulus(p,v,l,12.9f,15.8f,2.0f,4.46f,BASE,INK);
            annulus(p,v,l,15.15f,18.5f,4.4f,5.86f,BASE,DARK);
            annulus(p,v,l,17.12f,18.12f,5.5f,5.98f,IRON,BASE);
            b(s.eye,p,v,l,-6.6f,0,-6.6f,6.6f,1.65f,6.6f,BASE,INK);
            annulus(p,v,l,.18f,4.26f,1.65f,5.79f,BASE,INK);
            annulus(p,v,l,13.2f,18.67f,5.99f,7.29f,EDGE,INK);
            annulus(p,v,l,16.9f,18.71f,7.02f,7.26f,BASE,BRONZE);
            annulus(p,v,l,17.55f,18.29f,7.32f,7.46f,BRONZE,DARK);
            annulus(p,v,l,3.17f,5.02f,5.8f,8.06f,BASE,DARK);
            annulus(p,v,l,2.08f,3.94f,8.07f,8.49f,BRONZE,BASE);
            annulus(p,v,l,.08f,2.20f,8.26f,8.73f,EDGE,DARK);
            for(int i=0;i<4;i++){
                float phi=-90*(s.feed+s.sense*(i+s.turn));var t=p.copy();t.rotateDegrees(Axis.YP,phi);var e=eye(s.eye,phi);
                // Radial webs, bolted to the hub, rotate with the occupied nest.
                b(e,t,v,l,-.87f,5.33f,-14.02f,.87f,6.53f,-3.94f,BASE,DARK);
                for(int sign=-1;sign<=1;sign+=2){
                    b(e,t,v,l,sign*.95f-.24f,6.32f,-12.83f,sign*.95f+.24f,6.89f,-4.48f,EDGE,BASE);
                    b(e,t,v,l,sign*1.31f-.32f,7.20f,-7.72f,sign*1.31f+.32f,7.51f,-6.97f,BRONZE,DARK);
                }
                b(e,t,v,l,-1.94f,6.46f,-9.64f,1.94f,7.21f,-6.75f,BASE,DARK);
                b(e,t,v,l,-IndexSweptSpace.PALLET_HALF,7.46f,-IndexSweptSpace.PALLET_TIP,IndexSweptSpace.PALLET_HALF,8.0f,-IndexSweptSpace.PALLET_IN,BASE,DARK);
                b(e,t,v,l,-1.03f,5.82f,-18.85f,1.03f,6.30f,-17.38f,BASE,DARK);
                // A single mark on pallet zero, deliberately absent from the
                // other three identical nests and the fixed bearing ring.
                if(i==0){
                    b(e,t,v,l,-1.36f,7.35f,-18.64f,1.36f,7.68f,-17.06f,BRASS,BRONZE);
                    b(e,t,v,l,-.47f,6.63f,-18.93f,.47f,7.38f,-18.60f,BRASS,BRONZE);
                }
                b(e,t,v,l,-3.55f,8.0f,-17.65f,-2.95f,8.75f,-10.1f,IRON,EDGE);
                b(e,t,v,l,2.96f,8.0f,-17.65f,3.55f,8.75f,-10.1f,IRON,EDGE);
                b(e,t,v,l,-2.5f,8.0f,-11.35f,-1.8f,8.8f,-10.7f,BRASS,BRONZE);
                b(e,t,v,l,1.8f,8.0f,-11.35f,2.5f,8.8f,-10.7f,BRASS,BRONZE);
                int piece=s.nest[i];
                // While seating at the next stop don't draw the next workhead's
                // new operation on the incoming pallet.
                int rotor=(i+Math.round(s.turn))&3;
                boolean placing=rotor==1&&!s.unlock;
                float insert=s.work[1];
                // One pallet owns the payload. During A the same stack is pushed onto it;
                // during D the fork and the clamped pair share the same discharge stroke.
                float feed=rotor==0 && !s.unlock && piece==IndexCarousel.PLATES?1-feedStroke(s.work[0]):0;
                float exit=rotor==3 && !s.unlock && piece==IndexCarousel.PRODUCT?releaseStroke(s.work[3]):0;
                float finger=piece!=IndexCarousel.EMPTY && piece!=IndexCarousel.EJECTED && feed==0?1:0;
                if(rotor==3 && !s.unlock)finger*=1-rise(s.work[3],0,.15f);
                if(rotor==0 && !s.unlock)finger*=rise(s.work[0],.63f,.8f);
                for(int side=-1;side<=1;side+=2){
                    float x=side*(3.38f-.65f*finger);
                    b(e,t,v,l,x-.29f,8.16f,-15.43f,x+.29f,9.0f,-13.2f,BRONZE,DARK);
                }
                var cargo=t.copy();float dz=-9.65f*feed-11.2f*exit;
                cargo.translate(0,0,dz);var ce=e.relativeTo(0,0,dz);

                if(s.stockIcon==null && (piece==IndexCarousel.PLATES || piece==IndexCarousel.INSERT)){
                    int metal=s.route==IndexCarousel.CABLE?BRASS:IRON;
                    for(int layer=0;layer<2;layer++)b(ce,cargo,v,l,-2.45f,8.01f+.55f*layer,-16.5f,2.45f,8.49f+.55f*layer,-12.1f,metal,EDGE);
                    if(piece==IndexCarousel.INSERT && (!placing||insert>=.64f))b(e,t,v,l,-1.45f,9.07f,-15.7f,1.45f,9.55f,-13.05f,s.route==IndexCarousel.CELLS?CYAN:IRON,BASE);
                }else if(s.productIcon==null && piece==IndexCarousel.PRODUCT){
                    if(s.route==IndexCarousel.CELLS){for(int j=-1;j<=1;j+=2){
                        b(ce,cargo,v,l,j*1.5f-1.05f,8,-16.3f,j*1.5f+1.05f,10.25f,-12f,BRONZE,BASE);
                        b(ce,cargo,v,l,j*1.5f-.62f,10.26f,-15f,j*1.5f+.62f,10.5f,-13.1f,CYAN,EDGE);
                    }}else for(int row=0;row<2;row++)for(int j=0;j<4;j++){
                        float x=-1.92f+1.28f*j;b(ce,cargo,v,l,x-.42f,8+.57f*row,-16.6f,x+.42f,8.50f+.57f*row,-12f,BRASS,BRONZE);
                    }
                }
                // Fixed radial mechanisms: a slide for sheet stock, opposing
                // inserter jaws, a press saddle, and a genuinely forked exit.
                phi=-90*(s.feed+s.sense*i);t=p.copy();t.rotateDegrees(Axis.YP,phi);e=eye(s.eye,phi);
                // Fixed bogie offset between stations, distinct from the traveling web.
                // Its stub axle and dark roller sit below the copper rim, not atop the pallet.
                var bogie=p.copy();float az=phi+45;bogie.rotateDegrees(Axis.YP,az);var be=eye(s.eye,az);
                b(be,bogie,v,l,-1.48f,.8f,-18.04f,1.48f,2.86f,-13.93f,BASE,INK);
                for(int k=-1;k<=1;k+=2){
                    float rz=-16.02f+k*1.12f;
                    b(be,bogie,v,l,-1.04f,2.7f,rz-.31f,1.04f,4.71f,rz+.31f,EDGE,DARK);
                }
                var wheel=bogie.copy();wheel.translate(0,4.38f,-15.97f);wheel.rotateDegrees(Axis.XP,90);
                annulus(wheel,v,l,.18f,1.43f,-.66f,.66f,EDGE,INK);
                // Distinct dock shapes; the load slide and discharge chute do not
                // share the high, heavy cantilever of the press station.
                if(i==0||i==3)b(e,t,v,l,-1.71f,4.87f,-26.5f,1.71f,5.87f,-19.1f,BASE,DARK);
                float arm=s.arms[i];
                if(i==0){
                    b(e,t,v,l,-3.6f,5.82f,-29.5f,3.6f,7.1f,-21.4f,BASE,INK);
                    for(int dir=-1;dir<=1;dir+=2){
                        float x=dir*2.18f;
                        b(e,t,v,l,x-.38f,7.11f,-28,x+.38f,7.63f,-18.9f,IRON,EDGE);
                        b(e,t,v,l,x-.38f,7.62f,-25.7f,x+.38f,8.25f,-25f,BRASS,BRONZE);
                    }
                    float f=s.work[0],z=(s.unlock?0:feedStroke(f)*(1-rise(f,.72f,.99f)))*9.65f;
                    b(e,t,v,l,-1.74f,7.34f,-30.1f+z,1.74f,8.03f,-27.2f+z,EDGE,BASE);
                    b(e,t,v,l,-1.35f,7.51f,-27.35f+z,1.35f,8.85f,-26.16f+z,IRON,EDGE);
                    b(e,t,v,l,5.0f,1.1f,-21.2f,9.22f,6.3f,-15.97f,BASE,INK);
                    b(e,t,v,l,5.52f,5.99f,-20.61f,8.64f,6.62f,-16.26f,EDGE,BASE);
                    float detent=s.unlock?1.72f:0;
                    b(e,t,v,l,5.71f,6.13f,-19.93f-detent,6.87f,7.19f,-17.15f-detent,BRASS,BRONZE);
                }
                if(i==1){
                    b(e,t,v,l,-3.29f,1.3f,-28.8f,3.27f,6.27f,-23.37f,BASE,INK);
                    b(e,t,v,l,-4.84f,5.8f,-27.63f,-2.0f,15.02f,-23.7f,BASE,DARK);
                    b(e,t,v,l,-4.01f,14.16f,-26.9f,1.65f,15.24f,-23.93f,EDGE,BASE);
                    b(e,t,v,l,-3.83f,6.04f,-24.08f,-3.12f,14.18f,-23.51f,IRON,EDGE);
                    b(e,t,v,l,-.97f,13.66f,-25.91f,1.45f,15.12f,-14.13f,EDGE,BASE);
                    b(e,t,v,l,-.71f,13.24f,-24.2f,1.17f,13.72f,-13.82f,IRON,EDGE);
                    // Component rests on its feed saddle until gripped; the carriage lifts
                    // before crossing and lowers only once above the locating pins.
                    b(e,t,v,l,-1.92f,6.33f,-24.1f,1.92f,9.35f,-20.76f,BASE,DARK);
                    b(e,t,v,l,-1.73f,9.34f,-23.80f,1.73f,9.69f,-20.83f,IRON,EDGE);
                    float w=s.work[1], sliding=rise(w,.15f,.45f)*(1-rise(w,.76f,.99f));
                    float grab=rise(w,.43f,.6f)*(1-rise(w,.64f,.76f));
                    float z=-22.2f+7.96f*sliding,y=12.75f-2.90f*(1-rise(w,0,.15f))-3.49f*grab;
                    b(e,t,v,l,-1.51f,12.97f,z-1.16f,1.51f,13.87f,z+1.04f,BASE,INK);
                    float gap=1.61f+.61f*rise(w,.59f,.73f);
                    for(int dir=-1;dir<=1;dir+=2){
                        float x=dir*.81f, tip=dir*gap;
                        b(e,t,v,l,x-.21f,y+.16f,z-.55f,x+.21f,13.11f,z+.53f,IRON,EDGE);
                        b(e,t,v,l,Math.min(x,tip)-.20f,y+.23f,z-.56f,Math.max(x,tip)+.20f,y+.60f,z+.54f,EDGE,BASE);
                        b(e,t,v,l,tip-.25f,y-.12f,z-1,tip+.25f,y+.68f,z+1,BRASS,BRONZE);
                    }
                    b(e,t,v,l,-1.7f,y+.35f,z-.64f,1.7f,y+.76f,z+.64f,EDGE,BASE);
                    if(s.insertIcon==null&&!s.unlock&&w<.64f && s.nest[(1-Math.round(s.turn))&3]==IndexCarousel.INSERT)
                        b(e,t,v,l,-1.45f,y-.14f,z-1.34f,1.45f,y+.34f,z+1.31f,s.route==IndexCarousel.CELLS?CYAN:IRON,BASE);
                }
                if(i==2){
                    b(e,t,v,l,-4.5f,0,-33.25f,4.52f,3.5f,-26.4f,BASE,INK);
                    b(e,t,v,l,-3.22f,2.9f,-32.55f,3.24f,17.9f,-27.01f,BASE,DARK);
                    // Short die saddle behind the ring; the face of the nest
                    // is exposed from above rather than covered by a long box.
                    b(e,t,v,l,-3.5f,1.97f,-27.04f,3.5f,3.33f,-18.2f,BASE,DARK);
                    b(e,t,v,l,-2.86f,3.34f,-20f,2.86f,5.29f,-17.86f,EDGE,BASE);
                    // A compact head suspended from a single offset knee; there is
                    // now daylight between its die guides instead of a cross-shaped lid.
                    b(e,t,v,l,-2.74f,15.88f,-30.71f,-.92f,18.41f,-14.24f,BASE,DARK);
                    b(e,t,v,l,-2.92f,17.80f,-30.49f,-.78f,18.64f,-13.56f,EDGE,BASE);
                    b(e,t,v,l,-2.83f,16.32f,-16.18f,2.83f,18.53f,-12.71f,BASE,DARK);
                    for(int dir=-1;dir<=1;dir+=2){
                        float x=dir*2.47f;
                        b(e,t,v,l,x-.25f,14.98f,-18.82f,x+.25f,17.3f,-12.65f,IRON,EDGE);
                        b(e,t,v,l,x-.34f,11.08f,-15.45f,x+.34f,16.1f,-13.72f,IRON,EDGE);
                    }
                    b(e,t,v,l,-1.36f,16.86f,-16.28f,1.36f,20.21f,-12.96f,BRONZE,BASE);
                    b(e,t,v,l,-1.13f,12.4f-2.12f*s.ram,-15.77f,1.13f,16.27f,-13.44f,IRON,BRONZE);
                    b(e,t,v,l,-2.64f,11.60f-2.12f*s.ram,-16.72f,2.64f,12.5f-2.12f*s.ram,-12.9f,BRONZE,BASE);
                }
                if(i==3){
                    b(e,t,v,l,-3.2f,6,-30.2f,3.2f,7.32f,-19.07f,EDGE,BASE);
                    for(int dir=-1;dir<=1;dir+=2){
                        float x=dir*2.99f;
                        b(e,t,v,l,x-.27f,7.15f,-30.45f,x+.27f,8.11f,-19.77f,IRON,EDGE);
                    }
                    boolean hasPart=s.nest[(3-Math.round(s.turn))&3]==IndexCarousel.PRODUCT;
                    float sweep=!s.unlock&&hasPart?releaseStroke(s.work[3]):0;
                    // Cam slot: fork tips sweep out on the same slide as the paid part,
                    // with a small side swing at the two ends, rather than moving across it.
                    float z=-13.06f-11.2f*sweep;
                    b(e,t,v,l,-4.37f,6.16f,-27.52f,-3.51f,7.12f,-12.78f,EDGE,DARK);
                    b(e,t,v,l,-4.44f,7.1f,z-1.89f,-3.42f,8.56f,z+1.0f,BRONZE,DARK);
                    var fork=t.copy();fork.translate(-3.93f,0,z);float angle=17*(1-rise(sweep,0,.26f))+8*rise(sweep,.78f,1);
                    fork.rotateDegrees(Axis.YP,angle);var fe=eye(e.relativeTo(-3.93f,0,z),angle);
                    b(fe,fork,v,l,0,8.22f,-.36f,2.57f,8.65f,.45f,BRONZE,DARK);
                    b(fe,fork,v,l,2.03f,8.22f,-.08f,4.92f,8.65f,.67f,BRASS,BRONZE);
                    b(e,t,v,l,-2.66f,7.32f,-28.44f,2.66f,7.9f,-19.01f,BASE,EDGE);
                    // The discharge bell flares OUTWARD. The empty carrier remains on the race.
                    for(int k=-1;k<=1;k+=2){
                        var cheek=t.copy();cheek.translate(k*2.80f,7.27f,-26.78f);cheek.rotateDegrees(Axis.YP,-k*12);
                        var ee=eye(e.relativeTo(k*2.80f,7.27f,-26.78f),-k*12);
                        b(ee,cheek,v,l,-.26f,0,-5.38f,.26f,.98f,0,EDGE,BASE);
                    }
                }
            }
        });
        if(s.stockIcon!=null)payloads(s,stack,out);
        stack.popPose();
    }
}
