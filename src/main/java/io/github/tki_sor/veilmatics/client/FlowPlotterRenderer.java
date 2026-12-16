package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FlowPlotter;
import io.github.tki_sor.veilmatics.server.FlowPlotterBlock;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Six small fluted pens. The ink is pushed toward the inlet or the
/// outlet by confirmed transfers; the handle clamps all six in place.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FlowPlotterRenderer implements BlockEntityRenderer<FlowPlotter, FlowPlotterRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PLOT_DRUM.getId(),
                () -> (BlockEntityRendererProvider<FlowPlotter, State>) context -> new FlowPlotterRenderer());
    }

    public static final class State extends HydraulicDial {
        float beat;
        boolean held;
        int view;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FlowPlotter meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var face = meter.getBlockState().getValue(FlowPlotterBlock.FACING);
        if (!state.project(face, eye, 19)) return;
        state.held = meter.getBlockState().getValue(FlowPlotterBlock.POWERED);
        state.beat = meter.getLevel() == null ? 0 : (meter.getLevel().getGameTime() % FlowChart.STEP + partial) / FlowChart.STEP;
        state.view = meter.visual();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        HydraulicDial.mount(poses, state.facing);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int ports = state.view >>> 12 & 63;
        boolean lava = (state.view & (1 << 18)) != 0;
        int iron = 0xff344858;
        int feed = lava ? 0xffeea65f : 0xff69c3d4, back = lava ? 0xffce8853 : 0xff65bca9;
        int light = state.lightCoords, wet = RunLight.WORK.still().light(light);
        var paper = state.close && (state.view & 4095) != 0 && state.eye.z() > 6.53 ? pose.copy() : null;
        if (paper != null) paper.rotateDegrees(Axis.XP, 90);
        for (int i = 0; i < 6; ++i) {
            int direction = (state.view >>> (2 * i)) & 3;
            float x = 3.34F + i * 1.68F;
            boolean receiving = direction != 0;
            boolean moves = !state.held && receiving;
            float bounce = moves ? .36F * (1 - 2 * Math.abs(state.beat - .5F)) : 0F;
            float shift = direction == 1 ? -.23F : direction == 2 ? .23F : 0;
            boolean steel = (i & 1) == 0;
            int trim = steel ? 0xff9ab4b5 : 0xffffc673;
            int base = steel ? iron : 0xff9c5230;
            int mark = !receiving ? (ports & 1 << i) != 0 ? 0xffbc9156 : 0xff675143
                    : direction == 3 ? 0xffc9d9c8 : direction == 1 ? back : feed;
            int lit = moves ? wet : light;
            LiquidMesh.solid(state.eye, pose, out, state.close ? light : lit,
                    x+shift,8.46F-bounce,7.95F,x+.91F+shift,10.69F,8.46F,base,!state.close && moves ? mark : trim,iron);
            if (!state.close) continue;
            LiquidMesh.solid(state.eye, pose, out, lit, x+.18F+shift,8.09F-bounce,6.74F,x+.71F+shift,8.6F-bounce,8.22F,
                    mark,receiving ? mark : trim,iron);
            if (!receiving || paper == null) continue;
            // A return and a delivery may share a sample. Keep separate ink tracks
            // moving in opposite directions, not a third colour for their sum.
            for (int id = 0; id < 2; ++id) {
                if ((direction & (1 << id)) == 0) continue;
                float edge = x + .03F + id * .51F;
                int ink = id == 0 ? (lava ? 0xff834e31 : 0xff286861) : (lava ? 0xffa75832 : 0xff246886);
                LiquidMesh.cap(paper, out, light, edge,6.53F,bounce-8.23F,edge+.43F,-4.32F,ink);
                if (moves) {
                    float y = 4.4F + (id == 0 ? state.beat : 1-state.beat)*2.95F;
                    LiquidMesh.cap(paper, out, lit, edge,6.6F,-y-.38F,edge+.43F,-y,id == 0 ? back : feed);
                }
            }
        }
    }
}
