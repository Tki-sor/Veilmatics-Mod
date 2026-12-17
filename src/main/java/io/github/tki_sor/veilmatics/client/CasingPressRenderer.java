package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CasingDie;
import io.github.tki_sor.veilmatics.server.CasingPressBlock;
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
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Opposed swaging shoes close over the real belt load. The profile on the
/// bridge is a reusable setting, not a second part moving along the track.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CasingPressRenderer implements BlockEntityRenderer<CasingDie, CasingPressRenderer.State> {
    private final DeckIcons deck;

    private CasingPressRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CASING_DIE.getId(),
                () -> (BlockEntityRendererProvider<CasingDie, State>) CasingPressRenderer::new);
    }

    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        @Nullable ItemStackRenderState pattern;
        boolean visible, near;
        RunLight.Lens lamp = RunLight.OFF.still();
        float phase;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(CasingDie die) {
        return new AABB(die.getBlockPos()).expandTowards(0, -.56, 0);
    }

    @Override public void extractRenderState(CasingDie die, State s, float partial, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(die, s, partial, camera, overlay);
        var pos = die.getBlockPos();
        var level = die.getLevel();
        s.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && pos.closerToCenterThan(camera, 41);
        if (!s.visible) return;
        s.facing = die.getBlockState().getValue(CasingPressBlock.FACING);
        s.near = pos.closerToCenterThan(camera, 23);
        s.pattern = s.near && die.result() != Items.AIR ? deck.icon(die.result(), level) : null;
        s.phase = die.phase(level.getGameTime(), partial);
        s.lamp = die.held(level.getGameTime()) ? RunLight.BLOCKED.at(level.getGameTime(), partial, pos)
                : s.phase > 0 ? RunLight.WORK.still() : RunLight.OFF.still();
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.visible) draw(pose, out, s.lightCoords, s.facing, s.pattern, s.phase, s.lamp, s.near);
    }

    static void draw(PoseStack pose, SubmitNodeCollector out, int light, Direction facing,
            @Nullable ItemStackRenderState pattern, float phase, RunLight.Lens lamp, boolean near) {
        pose.pushPose();
        pose.translate(.5F,0,.5F);
        pose.rotateDegrees(Axis.YP, 180 - facing.toYRot());
        pose.scale(.0625F,.0625F,.0625F);
        pose.translate(-8,0,-8);
        float pinch = CellMotion.eased(phase, .02F, .36F) - CellMotion.eased(phase, .57F, .9F);
        float offset = pinch * 1.59F;
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            for (int side = -1; side <= 1; side += 2) {
                float x = 8 + side * (5.73F - offset);
                LiquidMesh.volume(p,m,light,x-.52F,-8.72F,5.29F,x+.52F,-5.18F,10.71F,
                        0xffb4b8af,0xff775444,0xff403538);
                LiquidMesh.volume(p,m,light,x-.41F,-5.19F,6.5F,x+.41F,3.24F,9.5F,
                        0xffe3b281,0xffa06446,0xff6e4434);
                if (near) LiquidMesh.volume(p,m,light,x-.59F,-5.72F,5.96F,x+.59F,-4.66F,10.04F,
                        0xff84a4aa,0xff476477,0xff273f50);
            }
            LiquidMesh.volume(p,m,light,2.63F,1.09F,5.84F,13.37F,2.58F,7.66F,
                    0xff71939a,0xff425866,0xff263744);
            float a = 6.64F - pinch * 3.45F;
            float b = 16 - a;
            LiquidMesh.volume(p,m,light,a-.65F,1.91F,5.52F,a+.65F,3.52F,8.04F,
                    0xffe4b279,0xffb46d42,0xff643e2c);
            LiquidMesh.volume(p,m,light,b-.65F,1.91F,5.52F,b+.65F,3.52F,8.04F,
                    0xffe4b279,0xffb46d42,0xff643e2c);
            LiquidMesh.volume(p,m,lamp.light(light),5.71F,1.86F,5.35F,10.29F,2.83F,5.82F,
                    lamp.top(),lamp.side(),lamp.shade());
        });
        if (pattern != null) {
            pose.translate(8,9.42F,11.03F);
            CarriedPart.rest(pattern, pose, out, light, 3.7F, 1.62F);
        }
        pose.popPose();
    }
}
