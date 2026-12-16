package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FlowVane;
import io.github.tki_sor.veilmatics.server.FlowVaneBlock;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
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

/// The bezel, lens, switches and alarm flag are baked. Only two opposed
/// scoops, two index bars and the selected edge are driven by the shaft.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FlowVaneRenderer implements BlockEntityRenderer<FlowVane, FlowVaneRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.VANE_SPINDLE.getId(),
                () -> (BlockEntityRendererProvider<FlowVane, State>) context -> new FlowVaneRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float angle;
        int view;
        Direction facing = Direction.NORTH;
    }
    private static final Direction[] ALL = Direction.values();

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FlowVane meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var face = meter.getBlockState().getValue(FlowVaneBlock.FACING);
        double distance = pos.distToCenterSqr(eye);
        state.visible = pos.getY() <= WorkshopCutaway.ceiling() && distance <= 30 * 30
                && face.getAxis().choose(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5)
                    * face.getAxisDirection().getStep() < .15;
        if (!state.visible) return;
        state.facing = face;
        state.angle = meter.getLevel() == null ? 0 : meter.angle(meter.getLevel().getGameTime(), partial);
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
        poses.translate(0, 0, -2.4f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int view = state.view, port = view & 7, direction = view >>> 3 & 3;
        boolean active = direction != 0;
        int hub = !active ? 0xff486370 : (view & 256) == 0 ? 0xff6ee6f2 : 0xffff942e;
        int brass = 0xffed9d50, iron = 0xff4b707c;
        int light = state.lightCoords;
        int lit = active ? 0xf000f0 : light;
        var rotor = pose.copy();
        rotor.rotateDegrees(Axis.ZP, -state.angle);
        for (int i = 0; i < 4; ++i) {
            boolean scoop = (i & 1) == 0;
            int top = scoop ? brass : iron;
            int blade = scoop ? 0xfff8c371 : 0xff8ca8a9;
            LiquidMesh.volume(rotor, out, light, -.38F,.54F,.01F,.4F,3.37F,.37F,top,blade,iron);
            if (state.close) LiquidMesh.volume(rotor, out, lit, -.84F,2.35F,.37F,.36F,3.65F,.59F,top,
                    i == 0 ? hub : blade, scoop ? 0xffa96231 : iron);
            rotor.rotateDegrees(Axis.ZP, 90F);
        }
        LiquidMesh.volume(pose, out, lit, -.74F,-.74F,.37F,.74F,.74F,.91F,hub,hub,iron);
        if (!state.close) return;

        // A keyed mark on the real selected face; the axial bore points
        // into the glass, so use a concentric pip instead of a fake arrow.
        if (port != 0 && port <= ALL.length) {
            var d = ALL[port - 1];
            int x = switch (state.facing) {
                case EAST -> d.getStepZ();
                case WEST -> -d.getStepZ();
                case SOUTH -> -d.getStepX();
                default -> d.getStepX();
            };
            int y = switch (state.facing) {
                case UP -> d.getStepZ();
                case DOWN -> -d.getStepZ();
                default -> d.getStepY();
            };
            float dx = x * 4.86F, dy = y * 4.86F;
            int key = !active ? 0xffa6b8af : direction == VaneWindow.IN ? 0xff7bf7c6
                    : direction == VaneWindow.OUT ? 0xffffc157 : 0xffe49bf1;
            LiquidMesh.volume(pose, out, lit, dx-.39F,dy-.39F,1.81F,dx+.39F,dy+.39F,2.02F,key,key,iron);
            if (x != 0 || y != 0) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    if ((direction & (sign > 0 ? VaneWindow.OUT : VaneWindow.IN)) == 0) continue;
                    float tx = dx + sign * .77F * x, ty = dy + sign * .77F * y;
                    LiquidMesh.volume(pose, out, lit, tx-.23F,ty-.23F,1.85F,tx+.23F,ty+.23F,2F,key,key,iron);
                }
            }
        }
        int setting = view >>> 10 & 7;
        for (int i = 0; i < 4; ++i) {
            float x = -1.69F + i * .96F;
            int color = i < setting ? setting == 4 ? 0xffcba5ec : 0xffffb866 : 0xff384651;
            LiquidMesh.volume(pose, out, light, x,-5.95F,.65F,x+.55F,-5.48F,.91F,color,color,iron);
        }
    }
}
