package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One bounded mesh from the owning guide wheel per connected physical span.
/// Empty brackets never show a wire. No block search or particles per frame.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class QuarryWireView implements BlockEntityRenderer<QuarrySheave,QuarryWireView.State>{
    public QuarryWireView(BlockEntityRendererProvider.Context ignored){}
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.QUARRY_WHEEL_ENTITY.getId(),()->(BlockEntityRendererProvider<QuarrySheave,State>)QuarryWireView::new);}
    public static class State extends BlockEntityRenderState{int span,drop,tool,column,toolDepth;boolean x,detail;double phase,travel,retract;SolidView eye=SolidView.RELATIVE;}
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(QuarrySheave b){
        var d=b.getBlockState().getValue(WireQuarry.FACE);int t=Math.abs(b.cross())+1;return new AABB(b.getBlockPos()).expandTowards(d.getStepX()*(b.span()+1),-Math.max(b.depth(),b.toolDepth()),d.getStepZ()*(b.span()+1)).inflate(d.getAxis()==Direction.Axis.Z?t:0,0,d.getAxis()==Direction.Axis.X?t:0);
    }
    @Override public void extractRenderState(QuarrySheave b,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(b,s,partial,camera,overlay);s.span=0;var p=b.getBlockPos();var l=b.getLevel();
        if(l==null||p.getY()-Math.max(b.depth(),b.toolAt(l.getGameTime()+partial)==0?0:b.toolDepth())>WorkshopCutaway.ceiling()||!b.getBlockState().getValue(VoxelPlantBlock.FORMED)||b.span()==0)return;
        var d=b.getBlockState().getValue(WireQuarry.FACE);if(d!=Direction.EAST&&d!=Direction.SOUTH)return;
        s.span=b.span();s.drop=b.depth();s.travel=b.shifted(l.getGameTime()+partial);s.x=d==Direction.EAST;s.detail=camera.distanceToSqr(Vec3.atCenterOf(p))<36*36;
        s.eye=new SolidView(16*(camera.x-p.getX()-(s.x?0:s.travel)),16*(camera.y-p.getY()),16*(camera.z-p.getZ()-(s.x?s.travel:0)));
        double time=l.getGameTime()+partial;s.tool=b.toolAt(time);s.column=b.toolColumn();s.toolDepth=b.toolDepth();s.retract=b.retract(time);
        s.phase=Math.min(l.getGameTime()+partial,b.runningUntil())*.65;
    }
    private static void piece(State s,PoseStack.Pose p,VertexConsumer v,int light,float along,float y,float sideways,float end,float top,float far,int c,int m,int n){
        if(s.x)LiquidMesh.solid(s.eye,p,v,light,along,y,sideways,end,top,far,c,m,n);
        else LiquidMesh.solid(s.eye,p,v,light,sideways,y,along,far,top,end,c,m,n);
    }
    private static void wheel(State s,PoseStack.Pose p,VertexConsumer v,int light,float x,float y){
        piece(s,p,v,light,x-1.7f,y-2.65f,7.15f,x+1.7f,y+2.65f,8.85f,0xff849192,0xff495c60,0xff27363d);
        piece(s,p,v,light,x-2.65f,y-1.7f,7.15f,x+2.65f,y+1.7f,8.85f,0xff849192,0xff495c60,0xff27363d);
        float u=(float)Math.cos(s.phase)*1.65f,h=(float)Math.sin(s.phase)*1.65f;
        piece(s,p,v,light,x+u-.35f,y+h-.35f,6.9f,x+u+.35f,y+h+.35f,9.1f,0xffc28e61,0xff956345,0xff695142);
    }
    @Override public void submit(State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        wire(s,poses,out);
    }
    static void wire(State s,PoseStack poses,SubmitNodeCollector out){
        if(s.span<=0)return;float a=12,b=4+16*(s.span+1),y=s.drop==0?5.8f:8-16*s.drop;
        poses.pushPose();poses.translate(s.x?0:s.travel,0,s.x?s.travel:0);poses.scale(.0625f,.0625f,.0625f);
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),(p,v)->{
            int light=s.lightCoords,h=0xffa1a9a2,m=0xff717f7b,n=0xff34474c;
            piece(s,p,v,light,a,8,7.64f,b,8.48f,8.36f,h,m,n);
            piece(s,p,v,light,a,y,7.56f,b,y+.65f,8.44f,h,m,n);
            piece(s,p,v,light,a-.28f,y,7.68f,a+.28f,8.15f,8.32f,h,m,n);
            piece(s,p,v,light,b-.28f,y,7.68f,b+.28f,8.15f,8.32f,h,m,n);
            if(s.tool!=0&&s.column>0){
                float x=8+16*s.column,look=(float)s.retract;
                // The first pose is the completed cut or placement. The empty tool retracts from the real cell.
                float floor=(s.tool==1?3:s.tool==3?8.5f:16.5f)-16*s.toolDepth;
                float top=Math.max(11,floor+8),notch=floor+(top-floor-4)*look*look;
                piece(s,p,v,light,x-2.3f,top-1,6.4f,x+2.3f,top+1,9.6f,0xffb19270,0xff735e46,0xff29383c);
                for(float off:new float[]{-1.8f,1.8f})piece(s,p,v,light,x+off-.18f,notch+1,7.77f,x+off+.18f,top,8.23f,h,m,n);
                if(s.tool==1){
                    for(float off:new float[]{-2.6f,1.3f})piece(s,p,v,light,x+off,notch+.2f,5.5f,x+off+1.3f,notch+4.2f,10.5f,0xff99a4a0,0xff536467,0xff263d42);
                    piece(s,p,v,light,x-2.6f,notch,8.65f,x+2.6f,notch+.95f,10.5f,0xffbf9566,0xff72583b,0xff374447);
                }else if(s.tool==2){
                    piece(s,p,v,light,x-3.5f,notch,5.3f,x+3.5f,notch+1.35f,10.7f,0xffadb4a9,0xff675f50,0xff304047);
                    piece(s,p,v,light,x-1.65f,notch+1.35f,6.5f,x+1.65f,notch+3.6f,9.5f,0xffb78b61,0xff826653,0xff475251);
                }else{
                    piece(s,p,v,light,x-3.7f,notch+1.5f,7.23f,x+3.7f,notch+2.45f,8.77f,0xffc09769,0xff715d44,0xff344246);
                    for(float off:new float[]{-3.6f,2.65f})piece(s,p,v,light,x+off,notch,6.3f,x+off+.95f,notch+2.45f,9.7f,0xff849895,0xff51636a,0xff283a40);
                }
            }
            if(s.detail){for(float x=a;x<=b;x+=b-a){wheel(s,p,v,light,x,8);
                    if(s.drop>0)wheel(s,p,v,light,x,y+1.7f);}
                float offset=(float)(((s.phase/2)%6+6)%6);
                for(float x=a+1+offset;x<b-1;x+=6)piece(s,p,v,light,x,y-.2f,7.46f,x+1.1f,y+.71f,8.54f,0xffb3aaa0,0xff86765d,0xff495b5d);}
        });poses.popPose();
    }
}
