package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.simulation.RelayGrip;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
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

/// The only visible consignment is the one held by this input tray. Facing
/// the other bed reverses X, creating separate front and return lanes.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RopeTurnRenderer implements BlockEntityRenderer<RopeTurnEntity, RopeTurnRenderer.State> {
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROPE_TURN_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<RopeTurnEntity, State>) RopeTurnRenderer::new);
    }

    private RopeTurnRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        ItemStackRenderState icon;
        RelayGrip grip;
        SolidView eye = SolidView.RELATIVE;
        boolean active, loaded, near, upright;
        RunLight.Lens pawl = RunLight.OFF.still();
        int lines;
        DispatchSlip slip = DispatchSlip.NONE;
        float turn, stroke;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(RopeTurnEntity table) {
        var face = table.face();
        return new AABB(table.getBlockPos()).expandTowards(face.getStepX(), 1, face.getStepZ());
    }

    @Override public void extractRenderState(RopeTurnEntity table, State s, float partial,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, s, partial, camera, overlay);
        s.active = false;
        s.icon = null;
        s.grip = null;
        var level = table.getLevel();
        var pos = table.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var face = table.face();
        double x = camera.x - pos.getX() - .5;
        double y = camera.y - pos.getY() - .5;
        double z = camera.z - pos.getZ() - .5;
        double distance = x*x + y*y + z*z;
        s.loaded = table.displayed() != 0;
        if (distance > 38*38 || !s.loaded && distance > 22*22) return;
        s.active = true;
        s.near = distance < 14*14;
        s.turn = 180 - face.toYRot();
        s.eye = SolidView.facing(x, y, z, face.getStepX(), face.getStepZ());
        boolean paired = RopeTurnEntity.opposite(level, pos, face);
        long now = level.getGameTime();
        float phase = paired ? table.stroke(now, partial) : 0;
        float drop = table.lowering(now, partial);
        boolean still = WorkshopMotion.reduced();
        s.pawl = (!paired ? RunLight.OFF : drop < 1 || phase > 0 && phase < 1 ? RunLight.WORK
                : s.loaded ? RunLight.FULL : RunLight.IDLE).still();
        s.stroke = still ? (s.loaded && phase >= 1 ? 1 : 0) : phase;
        if (paired && !still && drop < 1 && pos.getY() < WorkshopCutaway.ceiling())
            s.grip = RelayGrip.lower(table.lane(), drop);
        s.lines = Math.min(4, (table.displayed() + 3) / 4);
        s.slip = table.slip();
        if (s.loaded && table.article() != Items.AIR) {
            s.icon = deck.icon(table.article(), level);
            if (s.icon != null) s.upright = CarriedPart.upright(table.article(), s.icon.getModelBoundingBox());
        }
    }

    /// The upright belongs to the transverse tray. Its fork is wide only
    /// between the two floors, leaving the opposite trolley a clear return.
    static void fork(RelayGrip g, SolidView eye, PoseStack.Pose pose, VertexConsumer mesh,
                     int light, float ox, float oy, float oz) {
        float centre = oy + Math.min(g.y(), RelayGrip.CROSS) - .14F;
        float tray = oy + g.base();
        if (centre <= tray) return;
        float a = ox + g.footX(), b = oz + g.footZ();
        float x = ox + g.x(), z = oz + g.z();
        int bright = 0xFFC6B28A, copper = 0xFFB76F41, dark = 0xFF433938;
        LiquidMesh.solid(eye,pose,mesh,light,a-.55F,tray,b-.55F,a+.55F,centre,b+.55F,
                bright,0xFF788A93,0xFF354558);
        if (Math.abs(a-x) > .02F)
            LiquidMesh.solid(eye,pose,mesh,light,Math.min(a,x)-.34F,centre-.39F,b-.42F,
                    Math.max(a,x)+.34F,centre,b+.42F,bright,copper,dark);
        if (Math.abs(b-z) > .02F)
            LiquidMesh.solid(eye,pose,mesh,light,x-.34F,centre-.36F,Math.min(b,z)-.34F,
                    x+.34F,centre+.03F,Math.max(b,z)+.34F,bright,copper,dark);
        float pad = oy + g.y();
        if (pad > centre + .18F)
            LiquidMesh.solid(eye,pose,mesh,light,x-.42F,centre,z-.42F,x+.42F,pad-.16F,z+.42F,
                    bright,0xFF778793,0xFF3B5261);
        LiquidMesh.solid(eye,pose,mesh,light,x-1.71F,Math.max(tray,pad-.23F),z-1.74F,
                x+1.71F,pad,z+1.74F,bright,copper,dark);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.active) return;
        boolean loaded = state.loaded, detail = state.near;
        float phase = state.stroke;
        float z = 8 - 16 * phase, y = 5.65F - 1.72F * phase;
        int light = state.lightCoords, rows = state.lines;
        var eye = state.eye;
        poses.pushPose();
        poses.translate(.5F,.5F,.5F);
        poses.rotateDegrees(Axis.YP, state.turn);
        poses.scale(.0625F,.0625F,.0625F);
        poses.translate(-8,-8,-8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            final int rail = 0xff8a9ea1, body = 0xff506a76, dark = 0xff273b4c;
            final int brass = 0xfff2bc73, cu = 0xffb97045, umber = 0xff743f2f;
            var tip = state.pawl;
            int pilot = tip.light(light);
            // Axles and flanged shoes ride the two brass ways. The folding
            // pedestal under the tray sinks on the downhill stroke.
            LiquidMesh.solid(eye,p,m,light,2.19F,y,z-3.38F,7.51F,y+.82F,z+3.38F,rail,body,dark);
            LiquidMesh.solid(eye,p,m,light,2.15F,y+.82F,z-3.39F,7.56F,y+1.77F,z-2.97F,brass,cu,umber);
            LiquidMesh.solid(eye,p,m,light,2.15F,y+.82F,z+2.97F,7.56F,y+1.77F,z+3.39F,brass,cu,umber);
            LiquidMesh.solid(eye,p,m,light,2.16F,y+.82F,z-2.95F,2.57F,y+1.26F,z+2.95F,brass,cu,umber);
            if (detail) {
                for (int i = -1; i <= 1; i += 2) {
                    float axle = z + i*1.9F;
                    LiquidMesh.solid(eye,p,m,light,2.56F,3.03F,axle-.52F,7.07F,y,axle+.52F,body,body,dark);
                    LiquidMesh.solid(eye,p,m,light,2.12F,2.7F,axle-.76F,3.25F,3.91F,axle+.76F,brass,cu,umber);
                    LiquidMesh.solid(eye,p,m,light,6.45F,2.7F,axle-.76F,7.55F,3.91F,axle+.76F,brass,cu,umber);
                }
                // Carry the winch's stamp over the outer lip while the
                // tray rolls across. Leave its quantity notches visible.
                if (loaded && state.slip == DispatchSlip.SAMPLE) {
                    LiquidMesh.solid(eye,p,m,light,2.09F,y+1.26F,z-1.96F,2.66F,y+1.62F,z+1.96F,
                            0xff8debdb,0xff3eada2,0xff275e64);
                } else if (loaded && state.slip == DispatchSlip.KIT) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        float centre = z + sign * 1.46F;
                        LiquidMesh.solid(eye,p,m,light,2.09F,y+1.26F,centre-.56F,2.66F,y+1.62F,centre+.56F,
                                0xffffcb8c,0xffbe6e37,umber);
                    }
                }
                for (int i = 0; i < rows; i++) {
                    float notch = z - 2.45F + i * 1.35F;
                    LiquidMesh.solid(eye,p,m,pilot,1.86F,y+.06F,notch,2.19F,y+.86F,notch+1F,
                            tip.top(),tip.side(),tip.shade());
                }
            } else if (loaded) {
                // One running strip replaces the small load marks in a distant yard.
                LiquidMesh.solid(eye,p,m,pilot,1.86F,y+.06F,z-2.45F,2.19F,y+.86F,z+2.45F,
                        tip.top(),tip.side(),tip.shade());
            }
            // Mechanical pawl slides clear of the housing once the incoming
            // side is free. Its colour distinguishes an unpaired bed.
            float sill = 8.1F + (loaded ? 2.5F : 0F);
            LiquidMesh.solid(eye,p,m,light,2.2F,4.3F,13.65F,2.99F,sill,14.55F,rail,body,dark);
            if (state.grip != null) fork(state.grip,eye,p,m,light,8,0,8);
            LiquidMesh.solid(eye,p,m,pilot,2.03F,sill,13.33F,5.44F,sill+1,14.79F,
                    tip.top(),tip.side(),tip.shade());
        });
        if (state.icon != null) {
            var g = state.grip;
            if (g == null) poses.translate(8-RelayGrip.OFFSET, y+.84F, z);
            else poses.translate(8+g.x(), g.y(), 8+g.z());
            CarriedPart.bed(state.icon, poses, out, light, g == null ? RelayGrip.WIDTH : g.width(),
                    RelayGrip.HEAD, state.upright);
        }
        poses.popPose();
    }
}
