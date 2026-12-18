package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.PhaseLensBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.Direction;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class AnalyzerRenderer implements BlockEntityRenderer<AnalyzerEntity, AnalyzerRenderer.State> {
    private final DeckIcons icons;

    private AnalyzerRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ANALYZER.getId(),
                () -> (BlockEntityRendererProvider<AnalyzerEntity, State>) AnalyzerRenderer::new);
    }

    public static final class State extends BlockEntityRenderState {
        Direction facing;
        RunLight.Lens lamp;
        ItemStackRenderState sample;
        float phase, optical;
        boolean pavilion;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(AnalyzerEntity entity) {
        return BlockEntityRenderer.super.getRenderBoundingBox(entity).expandTowards(0, .57, 0);
    }

    @Override public boolean shouldRender(AnalyzerEntity entity, Vec3 camera) {
        return entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(AnalyzerEntity entity, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        var level = entity.getLevel();
        float age = level.getGameTime() - entity.sampledAt() + partial;
        state.pavilion = !entity.getBlockState().hasProperty(IndustrialAnalyzerBlock.FACING);
        state.facing = state.pavilion ? Direction.NORTH : entity.getBlockState().getValue(IndustrialAnalyzerBlock.FACING);
        state.sample = state.blockPos.distToCenterSqr(camera) < 24 * 24
                ? icons.parcel(entity.sample(), level) : null;
        state.lamp = switch (entity.mode()) {
            case WORKING -> age >= 0 && age < 10 ? RunLight.WORK.still() : RunLight.OFF.still();
            case WAITING -> RunLight.FULL.still();
            case OFFLINE -> RunLight.OFF.still();
            case IDLE, PAUSED, UNLOADED -> RunLight.IDLE.still();
        };
        state.phase = phase(entity.progressJ(), entity.requiredJ(), entity.watts(), age);
        int draw = entity.phaseAt(level.getGameTime());
        state.optical = draw > 0 && state.blockPos.getY() < WorkshopCutaway.ceiling()
                && level.getBlockState(state.blockPos.above()).getBlock() instanceof PhaseLensBlock
                ? Math.min(1, (float) draw / PhaseLensBlock.WATTS) : 0;
    }

    /// Each ten-tick energy receipt pays for exactly one stretch of travel.
    static float phase(int previous, int required, int watts, float age) {
        if (required <= 0) return 0;
        return Math.clamp((previous + watts * Math.clamp(age, 0, 10) / 20f) / required, 0, 1);
    }

    private static float ease(float f) {
        f = Math.clamp(f, 0, 1);
        return f * f * (3 - 2 * f);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(s, poses, out, camera);
    }

    static void draw(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (s.optical > 0) aperture(s, poses, out, range < 24 * 24);
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5, camera.pos.y - s.blockPos.getY() - .5,
                camera.pos.z - s.blockPos.getZ() - .5, s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, s.pavilion ? 2.4 : 0, -8);
        float end = Math.min(s.phase, 1 - s.phase);
        float slide = 4.75f + 2.95f * ease(end / .19f);
        float focus = 9.05f - 1.56f * ease((end - .17f) / .13f);
        int l = s.lightCoords;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            LiquidMesh.solid(eye, pose, sink, l, 3.55f,4.36f,slide-2.14f, 12.45f,4.81f,slide+2.14f,
                    0xff59757c,0xff30454e,0xff17262d);
            LiquidMesh.solid(eye, pose, sink, l, 5.58f,4.8f,slide-2.06f, 10.42f,4.91f,slide+2.06f,
                    0xff233b43,0xff1f2e39,0xff111c25);
            LiquidMesh.solid(eye, pose, sink, l, 6.26f,focus,5.96f, 9.74f,10.71f,9.44f,
                    0xffb1764e,0xff78513a,0xff352522);
            LiquidMesh.solid(eye, pose, sink, l, 6.52f,focus-.41f,6.22f, 9.48f,focus+.12f,9.18f, s.lamp);
            LiquidMesh.solid(eye, pose, sink, l, 7.07f,15.94f,6.74f, 8.93f,16,8.66f, s.lamp);
            if (range > 28 * 28) return;
            for (int sign = -1; sign <= 1; sign += 2) {
                float clip = 8 + sign * 2.75f;
                LiquidMesh.solid(eye, pose, sink, l, clip-.28f,4.8f,slide-1.18f, clip+.28f,5.25f,slide+1.18f,
                        0xffecaf73,0xffb26b42,0xff50352c);
            }
            float pen = 2.66f + 5.17f * s.phase;
            LiquidMesh.solid(eye, pose, sink, l, pen-.13f,6.77f,10.97f, pen+.13f,7.11f,13.54f,
                    0xff7a4230,0xff5d3525,0xff1f2831);
            if (s.phase > .02f) LiquidMesh.solid(eye, pose, sink, l, 2.66f,6.77f,12.42f, pen,6.80f,12.68f,
                    0xff27444c,0xff2f424d,0xff1b2e38);
            if (end >= .3f && s.lamp == RunLight.WORK.still()) {
                float x = 6.01f + 3.98f * ease((s.phase - .3f) / .4f);
                LiquidMesh.solid(eye, pose, sink, l, x-.08f,6.23f,slide-1.75f, x+.08f,6.28f,slide+1.75f, s.lamp);
            }
        });
        if (s.sample != null) {
            poses.translate(8, 4.92f, slide);
            CarriedPart.rest(s.sample, poses, out, l, 4.06f, 1.23f);
        }
        poses.popPose();
    }

    /// The removable hood faces world X even when the workbench turns.
    /// Keep both shutters in phase with the one real, paid sample. A lens
    /// sitting above a grid-only bench must look exactly like a cold lens.
    private static void aperture(State s, PoseStack poses, SubmitNodeCollector out, boolean near) {
        var layer = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        float sweep = ease(Math.min(s.phase, 1 - s.phase) * 2);
        float width = .12f + .28f * s.optical;
        int light = RunLight.WORK.still().light(s.lightCoords);
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, layer, (pose, sink) -> {
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = 8 + sign * (4.35f - 2.7f * sweep);
                LiquidMesh.cap(pose, sink, light, x-width, 24.68f, 6.1f, x+width, 9.9f, 0xff98e8d9);
            }
        });
        if (near) {
            /// Two tiny shafts meet at the central objective. Only the
            /// measured secondary draw opens the iris, not its nominal rating.
            float r = width * .28f;
            for (int sign = -1; sign <= 1; sign += 2) {
                poses.pushPose();
                poses.translate(8 + sign * 3, 17, 8);
                poses.rotateDegrees(Axis.ZP, -sign * 65);
                out.submitCustomGeometry(poses, layer, (pose, sink) ->
                        LiquidMesh.volume(pose, sink, light, -r, -2.65f, -r, r, .32f, r,
                                0xff98e8d9, 0xff69cfc6, 0xff49a79e));
                poses.popPose();
            }
        }
        poses.popPose();
    }
}
