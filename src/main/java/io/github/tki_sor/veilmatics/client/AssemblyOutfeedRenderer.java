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
        boolean draw, upright, moving, fetching, axisX, riser, ontoBelt;
        boolean showCar = true, showGoods = true;
        SolidView eye;
        float x,y,z,lower, stagedX,stagedY,stagedZ;
        @Nullable ItemStackRenderState parcel;
    }
    @Override public State createRenderState() { return new State(); }
    @Override public AABB getRenderBoundingBox(AssemblyOutfeedEntity unit) {
        if (unit.icon() == Items.AIR || unit.getLevel() == null) return new AABB(unit.getBlockPos());
        var motion = unit.pose(unit.getLevel().getGameTime(),0);
        var bounds = new AABB(unit.waypoint(motion.segment())).minmax(new AABB(unit.waypoint(motion.next())));
        if (unit.fetching()) bounds = bounds.minmax(new AABB(unit.waypoint(0)));
        else if(unit.ontoBelt() && motion.next()==unit.length()) bounds=bounds.minmax(new AABB(unit.getBlockPos().below()));
        return bounds.inflate(.25);
    }
    @Override public void extractRenderState(AssemblyOutfeedEntity unit, State s, float pt, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit,s,pt,eye,overlay);
        var world = unit.getLevel();
        var p = unit.getBlockPos();
        s.draw = world != null && unit.icon() != Items.AIR;
        s.parcel = null;
        if (!s.draw) return;
        var motion = unit.pose(world.getGameTime(),pt);
        int step = motion.segment();
        var a = unit.waypoint(step);
        var b = unit.waypoint(motion.next());
        float t = motion.fraction();
        s.x = 8 + 16*(a.getX()-p.getX() + (b.getX()-a.getX())*t);
        s.y = 10.7F + 16*(a.getY()-p.getY() + (b.getY()-a.getY())*t);
        s.z = 8 + 16*(a.getZ()-p.getZ() + (b.getZ()-a.getZ())*t);
        s.fetching = unit.fetching();
        s.ontoBelt = unit.ontoBelt();
        s.lower = !s.fetching && step == unit.length() ? t : 0;
        var railA = a; var railB = b;
        if (a.equals(b) && step > 0) railA = unit.waypoint(step-1);
        if (a.equals(b) && step == 0 && unit.length()>0) railB = unit.waypoint(1);
        s.axisX = railA.getX() != railB.getX();
        s.riser = railA.getY() != railB.getY();
        if (s.fetching) {
            var root = unit.waypoint(0);
            s.stagedX = 16*(root.getX()-p.getX())+8 - s.x;
            s.stagedY = 16*(root.getY()-p.getY())+10.7F - s.y - 2F*(step == 0 ? 1-t : 1);
            s.stagedZ = 16*(root.getZ()-p.getZ())+8 - s.z;
        }
        boolean visible = p.getY()+s.y/16 < WorkshopCutaway.ceiling()+1F;
        s.draw = visible || s.fetching && p.getY()+(s.y+s.stagedY)/16 < WorkshopCutaway.ceiling()+1F;
        if (!s.draw) return;
        s.showCar = visible;
        s.showGoods = !s.fetching ? visible : p.getY()+(s.y+s.stagedY)/16 < WorkshopCutaway.ceiling()+1F;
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
        if (s.showCar) {
            pose.pushPose();
            SolidView eye = s.eye;
            if (s.axisX) {
                pose.rotateDegrees(com.mojang.math.Axis.YP, 90);
                eye = new SolidView(-eye.z(), eye.y(), eye.x());
            }
            final SolidView local = eye;
            out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m,v)->{
                for (int side=-1; side<=1; side+=2) {
                    float x=side*3;
                    LiquidMesh.solid(local,m,v,light,x-.68F,-.95F,-3,x+.68F,.68F,3,0xff92a8a9,0xff435969,0xff243642);
                    LiquidMesh.solid(local,m,v,light,x-.42F,.68F,-1.7F,x+.42F,1.42F,1.7F,
                        s.moving?0xff65cdb9:0xffdba267,s.moving?0xff3c9789:0xff925a36,0xff324646);
                }
                // On a lift the carriage grips the vertical rail from both sides.
                // The part stays level instead of rotating into the rail.
                if (s.riser) for (int side=-1; side<=1; side+=2) {
                    float x = side*2.5F;
                    LiquidMesh.solid(local,m,v,light,x-.39F,-2.95F,-1.1F,x+.39F,-.72F,1.1F,
                            0xffaa8b65,0xff755e46,0xff384951);
                }
                // A split cradle opens sideways at the terminal; the cargo then sinks into the well.
                float spread = s.lower*1.55F;
                for (int side=-1; side<=1; side+=2) {
                    float x=side*(1.35F+spread);
                    LiquidMesh.solid(local,m,v,light,x-1.3F,.04F,-2.42F,x+1.3F,.8F,2.42F,
                            0xffb68454,0xff966039,0xff51392c);
                }
            });
            pose.popPose();
        }
        if (s.parcel != null && s.showGoods) {
            pose.pushPose();
            if (s.fetching) pose.translate(s.stagedX,s.stagedY,s.stagedZ);
            else pose.translate(0,-(s.ontoBelt?19.7F:9.4F)*s.lower,0);
            CarriedPart.bed(s.parcel,pose,out,light,4.65F,1F,s.upright);
            pose.popPose();
        }
    }
}
