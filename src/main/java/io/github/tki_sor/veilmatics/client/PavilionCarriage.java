package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PavilionSupply;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// One small trolley follows the last paid segment. Static rails need no
/// world renderer, and a distant hall does not draw item models.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class PavilionCarriage implements BlockEntityRenderer<PavilionSupply,PavilionCarriage.State>{
    private final DeckIcons items;
    private PavilionCarriage(BlockEntityRendererProvider.Context c){items=new DeckIcons(c.itemModelResolver());}

    @SubscribeEvent public static void register(RegisterEvent event){
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.PAVILION_SUPPLY.getId(),
                ()->(BlockEntityRendererProvider<PavilionSupply,State>)PavilionCarriage::new);
    }
    public static final class State extends BlockEntityRenderState {
        @Nullable Vec3 where;
        @Nullable ItemStackRenderState sample;
        boolean moving;
    }
    @Override public State createRenderState(){return new State();}
    private static BlockPos here(PavilionSupply unit){var p=unit.position();return p==null?unit.getBlockPos():p;}
    @Override public AABB getRenderBoundingBox(PavilionSupply unit){
        var first=Vec3.atCenterOf(here(unit));var p=unit.nextPosition();
        return p==null?new AABB(first,first).inflate(.66):new AABB(first,Vec3.atCenterOf(p)).inflate(.66);
    }
    @Override public boolean shouldRender(PavilionSupply unit,Vec3 eye){
        return !unit.parcel().isEmpty()&&here(unit).getY()<=WorkshopCutaway.ceiling()
                &&here(unit).distToCenterSqr(eye)<42*42;
    }
    @Override public void extractRenderState(PavilionSupply unit,State out,float fractional,Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(unit,out,fractional,eye,overlay);
        var at=here(unit);var end=unit.nextPosition();var l=unit.getLevel();
        if(unit.parcel().isEmpty()||l==null||at.getY()>WorkshopCutaway.ceiling()){
            out.where=null;out.sample=null;return;
        }
        float age=(float)(l.getGameTime()-unit.departure())+fractional;
        float p=Math.clamp(age/PavilionSupply.MOVE_TICKS,0,1);
        var where=Vec3.atCenterOf(at);
        out.moving=end!=null&&p<1;
        if(end!=null&&end.getY()<=WorkshopCutaway.ceiling())where=where.lerp(Vec3.atCenterOf(end),p);
        out.where=where.subtract(Vec3.atLowerCornerOf(unit.getBlockPos()));
        out.sample=where.distanceToSqr(eye)<24*24?items.parcel(unit.parcel(),l):null;
    }
    @Override public void submit(State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        if(s.where==null)return;
        poses.pushPose();poses.translate(s.where.x,s.where.y,s.where.z);
        poses.scale(.0625f,.0625f,.0625f);
        drawTray(poses,out,s.lightCoords,s.moving,s.sample);
        poses.popPose();
    }
    static void drawTray(PoseStack p,SubmitNodeCollector out,int light,boolean moving,@Nullable ItemStackRenderState item){
        out.submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,sink)->{
            var eye=SolidView.RELATIVE;
            LiquidMesh.solid(eye,pose,sink,light,-3,-1.2f,-3,3,-.6f,3,0xffbf9566,0xff93624a,0xff51453e);
            LiquidMesh.solid(eye,pose,sink,light,-4,-1.2f,-2,-3,.9f,2,0xff889d9d,0xff465e64,0xff263641);
            LiquidMesh.solid(eye,pose,sink,light,3,-1.2f,-2,4,.9f,2,0xff889d9d,0xff465e64,0xff263641);
            LiquidMesh.solid(eye,pose,sink,light,-1,-.61f,2.4f,1,-.39f,3.02f,moving?RunLight.WORK.still():RunLight.OFF.still());
        });
        if(item!=null){p.pushPose();p.translate(0,-.46,0);CarriedPart.rest(item,p,out,light,3.2f,1.09f);p.popPose();}
    }
}
