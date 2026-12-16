package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.StockCarouselBlock;
import io.github.tki_sor.veilmatics.server.StockCarouselEntity;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The clamp and its part are one saved load. Swapping a die can send
/// the clamp back to the same chute; a stalled jaw stays on that side.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class StockCarouselRenderer implements BlockEntityRenderer<StockCarouselEntity, StockCarouselRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CAROUSEL_SPINDLE.getId(),
                () -> (BlockEntityRendererProvider<StockCarouselEntity, State>) StockCarouselRenderer::new);
    }

    private StockCarouselRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState sample;
        SolidView eye = SolidView.RELATIVE;
        RunLight.Lens hub = RunLight.IDLE.still();
        RunLight.Lens jaw = RunLight.IDLE.still();
        float yaw, elevation, retract;
        boolean draw, near, laden, obstructed, upright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(StockCarouselEntity arm, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(arm, s, partial, camera, overlay);
        var pos = arm.getBlockPos();
        var level = arm.getLevel();
        s.draw = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!s.draw) return;
        s.laden = arm.mark() != Items.AIR;
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 26 * 26;
        var face = arm.getBlockState().getValue(StockCarouselBlock.FACING);
        long age = level.getGameTime() - arm.start();
        boolean travelling = s.laden && age >= 0 && age < StockCarouselEntity.SWEEP
                && (arm.stage() == StockCarouselEntity.Stage.SWING || arm.stage() == StockCarouselEntity.Stage.RETURN);
        float progress = travelling ? (age + partial) / StockCarouselEntity.SWEEP : 1;
        float ease = progress * progress * (3 - 2 * progress);
        float end = switch (arm.port()) { case 0 -> 90; case 1 -> 180; default -> -90; };
        float turn = switch (arm.stage()) {
            case STALE -> end;
            case RETURN -> ease * end;
            case SWING -> (1 - ease) * end;
            default -> 0;
        };
        s.elevation = 6 * ease * (1 - ease);
        /// The straight fork reaches the dock. Pull it in before the outside
        /// corner of either finger sweeps through a neighbouring crate.
        s.retract = .44F * CellMotion.eased(Math.min(progress, 1-progress), 0, 1F/6);
        s.yaw = 180 - face.toYRot() + turn;
        double angle = Math.toRadians(s.yaw), ca = Math.cos(angle), sa = Math.sin(angle);
        double x = (camera.x() - pos.getX() - .5) * 16, z = (camera.z() - pos.getZ() - .5) * 16;
        s.eye = new SolidView(x * ca - z * sa, (camera.y() - pos.getY()) * 16, z * ca + x * sa);
        // A held part can outlive its swing. Waiting with the part is not
        // proof of power draw or of a blocked belt. A rejected return is.
        s.hub = switch (arm.stage()) {
            case SWING, RETURN -> (travelling ? RunLight.WORK : RunLight.IDLE).still();
            case MOTOR, STOP -> RunLight.OFF.still();
            default -> RunLight.IDLE.still();
        };
        s.obstructed = arm.stage() == StockCarouselEntity.Stage.STALE;
        s.jaw = s.obstructed
                ? RunLight.BLOCKED.at(level.getGameTime(), partial, pos) : s.hub;
        s.sample = s.laden && s.near ? icons.icon(arm.mark(), level) : null;
        s.upright = s.sample != null && CarriedPart.upright(arm.mark(), s.sample.getModelBoundingBox());
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        int light = s.lightCoords;
        var hub = s.hub;
        var jaw = s.jaw;
        float lift = s.elevation, tuck = s.retract, space = s.laden ? 1.93F : 2.48F;
        var eye = s.eye;
        boolean details = s.near;
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.rotateDegrees(Axis.YP, s.yaw);
        pose.scale(.0625F, .0625F, .0625F);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            // Split a low eight-sided hub into three bands. The back weight
            // stays visibly shorter than the moving fork.
            LiquidMesh.solid(eye,m,out,light, -3,8,-2,3,10.5F,2,0xFF98603F,0xFFC27A49,0xFF452D2C);
            LiquidMesh.solid(eye,m,out,light, -2,8,-3,2,10.5F,-2,0xFFD49C61,0xFFB36C45,0xFF452D2C);
            LiquidMesh.solid(eye,m,out,light, -2,8,2,2,10.5F,3,0xFFDA925C,0xFFB16B3D,0xFF452D2C);
            LiquidMesh.solid(eye,m,out,light, -2,10.5F,-2,2,12,2,0xFF38546A,0xFF475D73,0xFF203447);
            LiquidMesh.solid(eye,m,out,hub.light(light), -1.32F,12,-1.32F,1.32F,12.4F,1.32F,
                    hub.top(),hub.side(),hub.shade());
            LiquidMesh.solid(eye,m,out,light, -2.3F,8.2F,3,2.3F,10.2F,5.92F,0xFF4E687C,0xFF314659,0xFF152839);
            LiquidMesh.solid(eye,m,out,light, -1.75F,8.1F,-7.74F+tuck,1.75F,9+lift,-3,0xFF637A8C,0xFF3B5469,0xFF152733);
            LiquidMesh.solid(eye,m,out,light, -3.15F,8.59F+lift,-4.62F,3.15F,9.31F+lift,-3.42F,
                    0xFF738B98,0xFF425463,0xFF152733);
            for (int f = -1; f <= 1; f += 2) {
                float x = (space + .53F) * f;
                LiquidMesh.solid(eye,m,out,light, x-.53F,8.7F+lift,-7.24F+tuck,x+.53F,10.85F+lift,-2.57F,
                        0xFFD69A62,0xFFAC6742,0xFF643A2A);
                if (details || s.obstructed) LiquidMesh.solid(eye,m,out,light,
                        x-.55F,9+lift,-7.65F+tuck,x+.55F,10.99F+lift,-6.59F+tuck,jaw);
            }
            if (!details && s.laden)
                LiquidMesh.solid(eye, m, out, light, -1.72F, 9.72F + lift, -7.1F+tuck, 1.72F, 11.24F + lift, -3.7F+tuck,
                        0xffa49b81, 0xff738389, 0xff3b4f56);
            if (!details || eye.y() < 10.23F) return;
            for (int k = 0; k < 3; k++)
                LiquidMesh.cap(m,out,light,-1.83F + k*1.38F,10.24F,3.34F,-.98F + k*1.38F,5.53F,0xFF192C3B);
        });
        if (s.sample != null) {
            pose.translate(0,10.5F+lift,-5.42F+tuck);
            CarriedPart.hold(s.sample, pose, collector, light, 3.76F, 1.8F, 0, s.upright);
        }
        pose.popPose();
    }
}
