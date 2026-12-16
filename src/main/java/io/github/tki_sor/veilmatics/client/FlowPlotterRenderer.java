package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FlowPlotter;
import io.github.tki_sor.veilmatics.server.FlowPlotterBlock;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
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

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float beat;
        boolean held;
        int view;
        Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FlowPlotter meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var face = meter.getBlockState().getValue(FlowPlotterBlock.FACING);
        double distance = pos.distToCenterSqr(eye);
        state.visible = pos.getY() <= WorkshopCutaway.ceiling() && distance <= 30 * 30
                && face.getAxis().choose(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5)
                    * face.getAxisDirection().getStep() < .15;
        if (!state.visible) return;
        state.facing = face;
        state.held = meter.getBlockState().getValue(FlowPlotterBlock.POWERED);
        state.beat = meter.getLevel() == null ? 0 : (meter.getLevel().getGameTime() % 10 + partial) / 10F;
        state.view = meter.visual();
        state.close = distance <= 19 * 19;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, .5f, .5f);
        switch (state.facing) {
            case UP -> poses.last().rotateDegrees(Axis.XP, 90);
            case DOWN -> poses.last().rotateDegrees(Axis.XP, -90);
            case EAST -> poses.last().rotateDegrees(Axis.YP, -90);
            case WEST -> poses.last().rotateDegrees(Axis.YP, 90);
            case SOUTH -> poses.last().rotateDegrees(Axis.YP, 180);
            default -> {}
        }
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8F, -8F, -8F);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int ports = state.view >>> 12 & 63;
        boolean lava = (state.view & (1 << 18)) != 0;
        int iron = 0xff344858, blue = 0xff176886, orange = 0xffb84623;
        int feed = lava ? 0xffffa549 : 0xff54d5ed, back = lava ? 0xffa85f30 : 0xff41ac94;
        int light = state.lightCoords;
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
            int color = direction == 3 ? 0xffcd93e8 : direction == 1 ? back : feed;
            LiquidMesh.volume(pose, out, light, x+shift,8.46F-bounce,7.95F,x+.91F+shift,10.69F,8.46F,base,trim,iron);
            if (!state.close) continue;
            int lit = moves ? 0xf000f0 : light;
            int mark = receiving ? color : (ports & 1 << i) != 0 ? 0xffbc9156 : 0xff675143;
            LiquidMesh.volume(pose, out, lit, x+.18F+shift,8.09F-bounce,6.74F,x+.71F+shift,8.6F-bounce,8.22F,
                    mark,trim,iron);
            if (!receiving) continue;
            for (int id = 0; id < 2; ++id) {
                if ((direction & (1 << id)) == 0) continue;
                float edge = x + .03F + id * .51F;
                int ink = id == 0 ? 0xff286861 : lava ? orange : blue;
                LiquidMesh.volume(pose, out, light, edge,4.32F,6.45F,edge+.43F,8.23F-bounce,6.53F,
                        ink,ink,ink);
                if (moves) {
                    float y = 4.4F + state.beat*2.95F;
                    LiquidMesh.volume(pose, out, lit, edge,y,6.54F,edge+.43F,y+.38F,6.6F,color,color,ink);
                }
            }
        }
    }
}
