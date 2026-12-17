package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.AssemblyOutfeedEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The carriage travels over its actual rail before lowering the parcel through
/// the open throat. Only the active segment is submitted, not the whole truss.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class AssemblyOutfeedRenderer implements BlockEntityRenderer<AssemblyOutfeedEntity, AssemblyOutfeedRenderer.State> {
    private final DeckIcons models;
    private AssemblyOutfeedRenderer(BlockEntityRendererProvider.Context c) { models = new DeckIcons(c.itemModelResolver()); }
    @SubscribeEvent public static void register(RegisterEvent e) {
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ASSEMBLY_SHUTTLE.getId(),
                () -> (BlockEntityRendererProvider<AssemblyOutfeedEntity, State>)AssemblyOutfeedRenderer::new);
    }
    public static final class State extends BlockEntityRenderState {
        boolean draw, upright, moving;
        SolidView eye;
        float x,y,z,lower;
        @Nullable ItemStackRenderState parcel;
    }
    @Override public State createRenderState() { return new State(); }
    @Override public AABB getRenderBoundingBox(AssemblyOutfeedEntity unit) {
        var home = new AABB(unit.getBlockPos());
        if (unit.icon() == Items.AIR) return home;
        return home.minmax(new AABB(unit.waypoint(unit.steps()))).minmax(new AABB(unit.waypoint(unit.steps()+1))).inflate(.25);
    }
    @Override public void extractRenderState(AssemblyOutfeedEntity unit, State s, float pt, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit,s,pt,eye,overlay);
        var world = unit.getLevel();
        var p = unit.getBlockPos();
        s.draw = world != null && unit.icon() != Items.AIR;
        s.parcel = null;
        if (!s.draw) return;
        int step = unit.steps();
        var a = unit.waypoint(step);
        var b = unit.waypoint(step+1);
        float t = unit.travel(world.getGameTime(), pt);
        s.x = 8 + 16*(a.getX()-p.getX() + (b.getX()-a.getX())*t);
        s.y = 10.7F + 16*(a.getY()-p.getY() + (b.getY()-a.getY())*t);
        s.z = 8 + 16*(a.getZ()-p.getZ() + (b.getZ()-a.getZ())*t);
        s.lower = step == unit.length() ? t : 0;
        s.draw = p.getY()+s.y/16 < WorkshopCutaway.ceiling()+1F;
        if (!s.draw) return;
        s.moving = unit.rolling();
        s.eye = new SolidView(16*(eye.x()-p.getX())-s.x,16*(eye.y()-p.getY())-s.y,16*(eye.z()-p.getZ())-s.z);
        s.parcel = models.icon(unit.icon(),world);
        s.upright = CarriedPart.upright(unit.icon(), s.parcel);
    }
    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.draw) return;
        pose.pushPose();
        pose.scale(.0625F,.0625F,.0625F);
        pose.translate(s.x,s.y,s.z);
        trolley(s,pose,out);
        pose.popPose();
    }
    static void trolley(State s, PoseStack pose, SubmitNodeCollector out) {
        int light = s.lightCoords;
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m,v)->{
            for (int side=-1; side<=1; side+=2) {
                float x=side*3;
                LiquidMesh.solid(s.eye,m,v,light,x-.68F,-.95F,-3,x+.68F,.68F,3,0xff92a8a9,0xff435969,0xff243642);
                LiquidMesh.solid(s.eye,m,v,light,x-.42F,.68F,-1.7F,x+.42F,1.42F,1.7F,
                    s.moving?0xff65cdb9:0xffdba267,s.moving?0xff3c9789:0xff925a36,0xff324646);
            }
            // A split cradle opens sideways at the terminal; the cargo then sinks into the well.
            float spread = s.lower*1.55F;
            for (int side=-1; side<=1; side+=2) {
                float x=side*(1.35F+spread);
                LiquidMesh.solid(s.eye,m,v,light,x-1.3F,.04F,-2.42F,x+1.3F,.8F,2.42F,
                        0xffb68454,0xff966039,0xff51392c);
            }
        });
        if (s.parcel != null) {
            pose.pushPose();
            pose.translate(0,-9.4F*s.lower,0);
            CarriedPart.bed(s.parcel,pose,out,light,4.65F,1F,s.upright);
            pose.popPose();
        }
    }
}
