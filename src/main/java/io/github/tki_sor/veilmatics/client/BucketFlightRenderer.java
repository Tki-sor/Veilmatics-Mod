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
        if(!near){float span=.042f*n;box(m,b,light,-.039f,-.101f,-span,.031f,-.092f+.037f*n,span,rgb);return;}
        if(BuiltInRegistries.ITEM.byId(mark>>>3)==Items.SAND){
            float y=-.045f+.024f*n;
            box(m,b,light,-.065f,-.06f,-.13f,.065f,y,.13f,rgb);
            box(m,b,light,-.046f,y,-.076f,.046f,y+.025f,.09f,rgb);return;
        }
        for(int j=0;j<n;j++){
            float x=(j==0||j==3?-.010f:.008f),z=n==1?0:(j-(n-1)*.5f)*.083f;
            float floor=-.102f,top=n==1?-.060f:-.052f+n*.019f+(j%3)*.012f;int col=(j&1)==0?rgb:shade(rgb,.88f);
            box(m,b,light,x-.041f,floor,z-.032f,x+.042f,top,z+.032f,col);
            box(m,b,light,x-.028f,top,z-.020f,x+.023f,top+.022f,z+.024f,col);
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
    private static final AssemblyGeometry.Plan WHEEL=wheel(), SHOE=shoe();
    private static AssemblyGeometry.Plan wheel(){
        var b=new AssemblyGeometry.Builder();var rim=b.part("sprocket_and_keyed_shaft",AssemblyGeometry.Layer.WORKING);
        rim.tube(DARK,at(0,0,-.175),at(0,0,.176),.080,0,10,true,true)
           .tube(HUB,at(0,0,-.221),at(0,0,.214),.044,0,10,true,true);
        // One pitch per four travel steps, five pitches around the two half turns.
        // The paired rims actually meet the two chains instead of floating between them.
        for(int side:new int[]{-1,1}){
            double z=side*.104;
            rim.tube(METAL,at(0,0,z-.012),at(0,0,z+.012),.293,.247,20,true,true);
            for(int i=0;i<5;i++){
                double a=2*Math.PI*i/5,x=Math.cos(a),y=Math.sin(a);
                rim.beam(METAL,at(.058*x,.058*y,z),at(.258*x,.258*y,z),.043,.023)
                   .beam(i==0?HUB:LIP,at(.282*x,.282*y,z),at(BucketCircuit.WHEEL_RADIUS*x,BucketCircuit.WHEEL_RADIUS*y,z),.043,.030);
            }
        }
        rim.finish();return b.build();
    }
    private static AssemblyGeometry.Plan shoe(){
        var b=new AssemblyGeometry.Builder();var cast=b.part("curved_boot_liner",AssemblyGeometry.Layer.FRAME);
        // Set the wear surface just outside the swept leading corner; leave
        // both lateral faces open so the material pickup can be inspected.
        for(int i=0;i<8;i++){
            double a=Math.toRadians(201+i*17.25),t=Math.toRadians(201+(i+1)*17.25),r=.458;
            var l=at(.5+r*Math.cos(a),.5+r*Math.sin(a),.287);var rr=at(l.x(),l.y(),.713);
            var q=at(.5+r*Math.cos(t),.5+r*Math.sin(t),.287);var qr=at(q.x(),q.y(),.713);
            cast.quad(i%2==0?0xff465c63:0xff51666a,l,rr,qr,q).quad(DARK,q,qr,rr,l)
                .beam(i==0||i==7?HUB:METAL,l,q,.018,.018);
        }
        for(double z:new double[]{.252,.748}){
            cast.box(DARK,.413,.390,z-.025,.590,.462,z+.025)
                .tube(METAL,at(.5,.5,z-.029),at(.5,.5,z+.029),.071,.045,10,true,true)
                .beam(METAL,at(.425,.322,z),at(.425,.512,z),.023,.028)
                .beam(METAL,at(.575,.322,z),at(.575,.512,z),.023,.028);
            cast.box(HUB,.485,.318,z-.019,.516,.395,z+.019);
        }
        cast.finish();return b.build();
    }
    private static void spindle(PoseStack p,SubmitNodeCollector o,int light,int level,float phase,boolean near){
        p.pushPose();p.translate(.5,level+.5,.5);p.rotateDegrees(Axis.ZP,phase*18);
        MachineAssemblyView.world(p,o,WHEEL,AssemblyGeometry.Mode.FORMED,near,2,light);
        p.popPose();
    }
    private static final AssemblyGeometry.Plan SCOOP = scoop();

    private static AssemblyGeometry.Point at(double x,double y,double z){
        return new AssemblyGeometry.Point(x,y,z);
    }
    /// Open pressed profile, fed from the rolled outer lip. Opposed front/rear
    /// sheets are distinct surfaces; no solid box hides the last real pebble.
    private static AssemblyGeometry.Plan scoop(){
        var b=new AssemblyGeometry.Builder();
        var shell=b.part("folded bucket",AssemblyGeometry.Layer.WORKING);
        double[][] edge={{-.100,BucketCircuit.SCOOP_HIGH},{-.078,-.071},{-.046,BucketCircuit.SCOOP_LOW},{.025,BucketCircuit.SCOOP_LOW},{.098,.036}};
        for(int i=0;i<edge.length-1;i++){
            var a=edge[i];var c=edge[i+1];
            var l=at(a[0],a[1],-.188);var r=at(a[0],a[1],.188);
            var L=at(c[0],c[1],-.188);var R=at(c[0],c[1],.188);
            shell.quad(i==1||i==2?DARK:METAL,l,r,R,L)
                 .quad(i==2?0xff4d6568:0xff657e83,L,R,r,l);
        }
        for(int side:new int[]{-1,1}){
            // Low open cheek welded to the folded floor, with the upper corners
            // cropped away. The single-item bed remains visible from both sides.
            double z=side*.189;
            var a=at(-.095,.063,z);var btm=at(-.074,-.066,z);var c=at(-.046,-.108,z);
            var d=at(.025,-.108,z);var e=at(.092,.032,z);var f=at(.002,.012,z);
            shell.quad(METAL,a,btm,c,f).quad(METAL,f,c,d,e);
            shell.quad(CASE_EDGE,f,c,btm,a).quad(CASE_EDGE,e,d,c,f);
            shell.beam(LIP,a,f,.011,.014).beam(LIP,f,e,.011,.014);
        }
        shell.tube(LIP,at(.100,.040,-.201),at(.100,.040,.201),.016,0,8,true,true);
        shell.finish();
        var tabs=b.detail("bushed chain attachments",AssemblyGeometry.Layer.WORKING);
        for(double z:new double[]{-.110,.110}){
            tabs.beam(DARK,at(-.083,.058,z),at(0,0,z),.024,.035)
                .tube(HUB,at(0,0,z-.018),at(0,0,z+.018),.023,0,6,true,true);
        }
        tabs.finish();return b.build();
    }
    private static final int CASE_EDGE=0xff667b80;
    @Override public void submit(View v,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        draw(v,pose,out);
    }
    static void draw(View v,PoseStack pose,SubmitNodeCollector out){
        if(v.h<BucketCircuit.MIN_HEIGHT||v.cut<=0)return;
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
        if(v.cut>=.7f)MachineAssemblyView.world(pose,out,SHOE,AssemblyGeometry.Mode.FORMED,v.near,2,light);
        for(int d:new int[]{0,v.h})if(d+.5f<=v.cut)spindle(pose,out,light,d,v.phase,v.near);
        for(int i=0;i<path.buckets();i++){
            float angle=v.phase+i*BucketCircuit.PITCH;var at=path.pose(angle);
            if(at.y()>.18f+v.cut)continue;int mark=i<v.marks.length?v.marks[i]:0;
            pose.pushPose();pose.translate(at.x(),at.y(),.5);pose.rotateDegrees(Axis.ZP,at.roll());
            MachineAssemblyView.world(pose,out,SCOOP,AssemblyGeometry.Mode.FORMED,v.near,2,light);
            if(mark!=0)out.submitCustomGeometry(pose,layer,(m,b)->cargo(m,b,light,mark,v.near));
            pose.popPose();
        }
    }
}
