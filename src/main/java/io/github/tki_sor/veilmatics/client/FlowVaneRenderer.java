package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FlowVane;
import io.github.tki_sor.veilmatics.server.FlowVaneBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The bezel, lens, switches and alarm flag are baked. Only two opposed
/// scoops, two index bars and the selected edge are driven by the shaft.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FlowVaneRenderer implements BlockEntityRenderer<FlowVane, FlowVaneRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.VANE_SPINDLE.getId(),
                () -> (BlockEntityRendererProvider<FlowVane, State>) context -> new FlowVaneRenderer());
    }

    public static final class State extends HydraulicDial {
        float angle;
        int view;
        RunLight.@Nullable Lens alarm;
    }
    private static final Direction[] ALL = Direction.values();
    private static final int IN = 0xff90dfd1, OUT = 0xffeab477, STEEL = 0xff4b707c;
    private static final float BED = 2.4f;

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FlowVane meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var face = meter.getBlockState().getValue(FlowVaneBlock.FACING);
        if (!state.project(face, eye, 19)) return;
        state.eye = state.eye.relativeTo(8,8,8-BED);
        long now = meter.getLevel() == null ? 0 : meter.getLevel().getGameTime();
        state.angle = meter.angle(now, partial);
        state.alarm = meter.getBlockState().getValue(FlowVaneBlock.POWERED)
                ? RunLight.BLOCKED.at(now, partial, state.blockPos) : null;
        state.view = meter.visual();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        HydraulicDial.mount(poses, state.facing);
        poses.translate(8, 8, 8-BED);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int view = state.view, port = view & 7, direction = view >>> 3 & 3;
        boolean active = direction != 0;
        var lens = (active ? RunLight.WORK : port == 0 ? RunLight.OFF : RunLight.IDLE).still();
        int hub = !active ? lens.side() : (view & 256) == 0 ? lens.top() : 0xffeda362;
        int light = state.lightCoords, lit = lens.light(light);
        var eye = state.eye;
        var rotor = pose.copy();
        rotor.rotateDegrees(Axis.ZP, -state.angle);
        double theta = Math.toRadians(state.angle);
        double cos = Math.cos(theta), sin = Math.sin(theta);
        double u = cos * eye.x() - sin * eye.y(), v = sin * eye.x() + cos * eye.y();
        for (int i = 0; i < 4; ++i) {
            boolean scoop = (i & 1) == 0;
            int top = scoop ? 0xffda904d : STEEL, blade = scoop ? 0xffe8bd7e : 0xff8ca8a9;
            var local = new SolidView(u,v,eye.z());
            LiquidMesh.solid(local, rotor, out, light, -.38F,.54F,.01F,.4F,3.37F,.37F,top,blade,STEEL);
            if (state.close) LiquidMesh.solid(local, rotor, out, i == 0 ? lit : light,
                    -.84F,2.35F,.37F,.36F,3.65F,.59F,top,i == 0 ? hub : blade,scoop ? 0xffa96231 : STEEL);
            rotor.rotateDegrees(Axis.ZP, 90F);
            double next = v;
            v = -u;
            u = next;
        }
        LiquidMesh.solid(eye, pose, out, lit, -.74F,-.74F,.37F,.74F,.74F,.91F,hub,hub,STEEL);
        if (!state.close && state.alarm == null) return;

        // Paint the front of the existing enamel, not floating cubes over the dial.
        var enamel = pose.copy();
        enamel.rotateDegrees(Axis.XP, 90);
        if (state.alarm != null)
            LiquidMesh.cap(enamel, out, state.alarm.light(light), -1.49f,1.72f,-7.07f,1.49f,-6.51f,state.alarm.top());
        if (!state.close) return;
        if (port != 0 && port <= ALL.length) {
            var d = ALL[port - 1];
            var edge = HydraulicDial.local(state.facing, d.getStepX(), d.getStepY(), d.getStepZ());
            float x = (float) edge.x(), y = (float) -edge.y();
            float dx = x * 4.54F, dy = y * 4.54F;
            int key = direction == VaneWindow.IN ? IN : direction == VaneWindow.OUT ? OUT : 0xffbccdc2;
            boolean axial = x == 0 && y == 0;
            LiquidMesh.cap(enamel, out, lit, dx-.29F,axial ? .94F : 1.90F,dy-.29F,dx+.29F,dy+.29F,key);
            if (!axial) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    if ((direction & (sign > 0 ? VaneWindow.OUT : VaneWindow.IN)) == 0) continue;
                    float tx = dx + sign * .52F * x, ty = dy + sign * .52F * y;
                    LiquidMesh.cap(enamel, out, lit, tx-.17F,1.90F,ty-.17F,tx+.17F,ty+.17F,sign > 0 ? OUT : IN);
                }
            }
        }
        var setting = VaneWindow.Trip.of(view >>> 10 & 7);
        int seconds = setting.delay / Electrical.TICKS_PER_SECOND;
        for (int i = 0; i < 4; ++i) {
            float x = -1.69F + i * .96F;
            int color = i < seconds ? OUT : setting == VaneWindow.Trip.BACKFLOW && (i == 1 || i == 2) ? IN : 0xff384651;
            LiquidMesh.cap(enamel, out, light, x,.51F,5.48F,x+.55F,5.95F,color);
        }
    }
}
