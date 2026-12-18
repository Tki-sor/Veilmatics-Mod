package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.*;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The roller table shows its actual blank even under a stalled blade. Only
/// the near, engaged blades rotate; distant aisles use their baked geometry.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class DressingView implements BlockEntityRenderer<DressingTable,DressingView.State>{
    private final ItemModelResolver models;
    private DressingView(BlockEntityRendererProvider.Context c){models=c.itemModelResolver();}
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.DRESSING_TABLE_ENTITY.getId(),()->(BlockEntityRendererProvider<DressingTable,State>)DressingView::new);}
    public static final class State extends BlockEntityRenderState{
        final ItemStackRenderState stone=new ItemStackRenderState();boolean show,spinning,cross;float offset,phase;Direction dir=Direction.NORTH;
    }
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(DressingTable b){return new AABB(b.getBlockPos()).expandTowards(0,1,0);}
    @Override public void extractRenderState(DressingTable b,State s,float tick,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay crack){
        BlockEntityRenderer.super.extractRenderState(b,s,tick,eye,crack);s.show=false;s.stone.clear();
        var l=b.getLevel();var raw=b.visible();var p=b.getBlockPos();
        if(l==null||raw.isEmpty()||p.getY()>WorkshopCutaway.ceiling()||Vec3.atCenterOf(p).distanceToSqr(eye)>26*26)return;
        s.show=true;models.updateForTopItem(s.stone,raw,ItemDisplayContext.FIXED,l,null,0);
        s.dir=b.getBlockState().getValue(DressingMill.FACE);s.cross=s.dir.getAxis()==Direction.Axis.X;
        double now=l.getGameTime()+tick, until=b.movingUntil();
        s.spinning=now<until&&b.getBlockState().getValue(VoxelPlantBlock.FORMED)&&!b.discharging()&&p.getY()+1<=WorkshopCutaway.ceiling()&&VoxelPlantBlock.joined(b.getBlockState(),Direction.UP);
        float interp=until>0?(float)Math.clamp((until-now)/10.,0.,1.):0f;
        float progress=Math.clamp((b.progress()-interp*Math.min(DressingMill.STROKE_J,b.progress()))/DressingMill.CUT_J,0f,1f);
        s.offset=b.discharging()?.32f:-.3f+.57f*progress;s.phase=(float)((now%48.)*Math.PI/9.);
    }
    @Override public void submit(State s,PoseStack p,SubmitNodeCollector out,CameraRenderState camera){
        if(!s.show)return;
        p.pushPose();p.translate(.5+s.dir.getStepX()*s.offset,.81,.5+s.dir.getStepZ()*s.offset);p.scale(.7f,.7f,.7f);
        s.stone.submit(p,out,s.lightCoords,OverlayTexture.NO_OVERLAY,0);p.popPose();
        if(!s.spinning)return;p.pushPose();p.translate(.5,21.5/16.,.5);if(s.cross)p.rotateDegrees(Axis.YP,90);p.scale(1f/16,1f/16,1f/16);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(o,v)->{
            for(int i=0;i<7;i++){double turn=s.phase+i*(Math.PI*2/7);float z=(float)Math.cos(turn)*4.43f,y=(float)Math.sin(turn)*4.43f;
                LiquidMesh.volume(o,v,s.lightCoords,-.66f,y-.26f,z-.26f,.66f,y+.26f,z+.26f,0xffa0aca6,0xff758785,0xff405558);}
        });p.popPose();
    }
}
