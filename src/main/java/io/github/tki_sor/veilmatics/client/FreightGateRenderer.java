package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FreightGateRenderer implements BlockEntityRenderer<FreightGateEntity, FreightGateRenderer.State> {
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.FREIGHT_GATE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<FreightGateEntity, State>) FreightGateRenderer::new);
    }

    private FreightGateRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    static final float WIDTH = 6.75F;
    public static final class State extends BlockEntityRenderState {
        DispatchSlip slip = DispatchSlip.NONE;
        ItemStackRenderState sample, cargo;
        SolidView eye = SolidView.RELATIVE;
        RunLight.Lens signal;
        float angle, x, z, align;
        boolean standing, sampleUpright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(FreightGateEntity gate) {
        return new AABB(gate.getBlockPos()).inflate(.24, 0, .24);
    }

    @Override public void extractRenderState(FreightGateEntity gate, State s, float partial,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(gate, s, partial, camera, overlay);
        s.signal = null;
        s.sample = s.cargo = null;
        var level = gate.getLevel();
        var pos = gate.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var face = gate.face();
        double x = camera.x - pos.getX() - .5, y = camera.y - pos.getY() - .5, z = camera.z - pos.getZ() - .5;
        double d2 = x*x + y*y + z*z;
        if (d2 > 38*38 || d2 > 24*24 && gate.pieces() == 0) return;
        s.angle = 180 - face.toYRot();
        s.eye = SolidView.facing(x, y, z, face.getStepX(), face.getStepZ());
        if (gate.sample() != Items.AIR && d2 <= 24*24) {
            s.sample = deck.icon(gate.sample(), level);
            s.sampleUpright = CarriedPart.upright(gate.sample(), s.sample);
        }
        var now = level.getGameTime();
        float t = WorkshopMotion.reduced() ? 1 : Math.clamp((now - gate.entered() + partial) / FreightGateEntity.SLIDE, 0, 1);
        s.signal = gate.blocked() ? RunLight.BLOCKED.at(now, partial, pos)
                : (gate.pieces() == 0 ? RunLight.IDLE : t < 1 ? RunLight.WORK : RunLight.FULL).still();
        if (gate.pieces() == 0) return;
        s.slip = d2 <= 30*30 ? gate.slip() : DispatchSlip.NONE;
        s.cargo = deck.icon(gate.article(), level);
        s.standing = CarriedPart.upright(gate.article(), s.cargo);
        align(s, gate.incoming(), face, t);
    }

    static void align(State s, Direction side, Direction face, float t) {
        float slip = 8 * (1-t) * (1-.5f*t);
        s.x = 8 + side.getStepX() * slip;
        s.z = 8 + side.getStepZ() * slip;
        float turn = side == face.getClockWise() ? 90 : side == face.getCounterClockWise() ? -90 : 0;
        s.align = -face.toYRot() + turn * (1 - t*t*(3-2*t));
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        display(s, poses, out);
    }

    static void display(State s, PoseStack poses, SubmitNodeCollector out) {
        var lens = s.signal;
        if (lens == null) return;
        int light = s.lightCoords;
        poses.pushPose();
        poses.scale(.0625F,.0625F,.0625F);
        if (s.cargo != null) {
            poses.pushPose();
            poses.translate(s.x,9.01F,s.z);
            poses.rotateDegrees(Axis.YP, s.align);
            DispatchPaper.dock(s.slip, poses, out, light);
            CarriedPart.bed(s.cargo, poses, out, light, WIDTH, 4.12F, s.standing);
            poses.popPose();
        }
        poses.translate(8,8,8);
        poses.rotateDegrees(Axis.YP, s.angle);
        poses.translate(-8,-8,-8);
        var eye = s.eye;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) ->
                LiquidMesh.solid(eye,p,m,lens.light(light),13.125F,11.125F,1.375F,14.75F,11.6F,3.125F,
                        lens.top(),lens.side(),lens.shade()));
        if (s.sample != null) {
            poses.translate(2.0625F,10.9F,2.25F);
            poses.rotateDegrees(Axis.YP,180);
            CarriedPart.bed(s.sample, poses, out, light, 3.25F, 1.4F, s.sampleUpright);
        }
        poses.popPose();
    }
}
