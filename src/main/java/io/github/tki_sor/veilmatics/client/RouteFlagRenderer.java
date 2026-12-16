package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagEntity;
import io.github.tki_sor.veilmatics.simulation.SightLane.Face;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;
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

/// Mark both directions at once. The head shape is as important as the
/// hue: hanging drop, split lightning blade, stock bin or upright stop bar.
/// Distance rollers are repeated on both sides of the catwalk.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RouteFlagRenderer implements BlockEntityRenderer<RouteFlagEntity, RouteFlagRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROUTE_INDICATOR.getId(),
                () -> (BlockEntityRendererProvider<RouteFlagEntity, State>) ignored -> new RouteFlagRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close, guidePort, guideStarboard;
        float left, right;
        Direction front = Direction.NORTH;
        Face port = Face.EMPTY, starboard = Face.EMPTY;
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(RouteFlagEntity unit) {
        return GalleryGuide.bounds(unit);
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(RouteFlagEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        double distance = pos.distToCenterSqr(eye);
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && distance <= 60 * 60;
        if (!state.visible) return;
        state.close = distance < 22 * 22;
        state.front = unit.getBlockState().getValue(RouteFlagBlock.FACING);
        state.port = unit.side(false);
        state.starboard = unit.side(true);
        state.guidePort = distance < 32 * 32 && GalleryGuide.intact(level, pos, state.front.getCounterClockWise(), state.port);
        state.guideStarboard = distance < 32 * 32 && GalleryGuide.intact(level, pos, state.front.getClockWise(), state.starboard);
        state.left = unit.angle(false, level.getGameTime(), partial);
        state.right = unit.angle(true, level.getGameTime(), partial);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (root, out) -> {
                    if (state.guidePort) GalleryGuide.show(root, out, state.port, true);
                    if (state.guideStarboard) GalleryGuide.show(root, out, state.starboard, false);
                    arm(root, out, state.lightCoords, true, state.left, state.port, state.close);
                    arm(root, out, state.lightCoords, false, state.right, state.starboard, state.close);
                });
        if (state.close && (state.port.raised() || state.starboard.raised())) {
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(TallyRenderer.SPRITE),
                    (root, out) -> {
                        windows(root, out, state, false);
                        windows(root, out, state, true);
                    });
        }
        poses.popPose();
    }

    private static void windows(PoseStack.Pose root, VertexConsumer out, State state, boolean back) {
        var face = root.copy();
        face.translate(8, 4.91F, back ? 4.30F : 11.70F);
        if (back) face.rotateDegrees(Axis.YP, 180);
        face.rotateDegrees(Axis.XP, 90);
        float dx = back ? 4.04F : -4.04F;
        if (state.port.raised()) TallyRenderer.pair(face, out, state.lightCoords,
                state.port.blocks(), dx, 0, 0);
        if (state.starboard.raised()) TallyRenderer.pair(face, out, state.lightCoords,
                state.starboard.blocks(), -dx, 0, 0);
    }

    private static final int LIGHT = 0xffb4ced0, SHADE = 0xff374a59, DARK = 0xff17232e;

    private static void arm(PoseStack.Pose root, VertexConsumer out, int light, boolean left, float lift,
                            Face flag, boolean close) {
        var pose = root.copy();
        pose.translate(left ? 6.14F : 9.86F, 12.26F, 8);
        if (left) pose.rotateDegrees(Axis.YP, 180);
        var beam = pose.copy();
        beam.rotateDegrees(Axis.ZP, -59F * (1 - lift));
        LiquidMesh.volume(beam, out, light, .22F,-.36F,-.61F,5.67F,.38F,.61F,LIGHT,SHADE,DARK);
        if (close) LiquidMesh.volume(beam, out, light, 1.16F,.36F,-.57F,2.35F,.7F,.57F,
                0xffffead2,0xff986433,0xff5a432d);
        if (!flag.raised()) {
            // The caution mark is amber for an unloaded/unbound contact,
            // dark for a missing route and silver for a verified clear run.
            int tint = flag.partial() ? 0xffffa559 : flag.posts() == 0 ? DARK : 0xff8aa6ad;
            LiquidMesh.volume(beam, out, light, 3.74F,-.65F,-.9F,5.71F,.66F,.9F,tint,tint,DARK);
        } else {
            head(beam, out, light, flag);
        }
        if (!close) return;
        if (flag.held()) LiquidMesh.volume(pose, out, light, 1.35F,-5.82F,-1.03F,3.28F,-5.35F,1.03F,
                0xffffeccd,0xffca9849,DARK);
        if (!flag.raised()) {
            int tint = flag.partial() ? 0xfff9a656 : flag.posts() == 0 ? 0xff42505c : 0xff7ba998;
            LiquidMesh.volume(pose, out, light, 1.04F,-8.97F,-3.7F,3.18F,-8.58F,3.7F,tint,tint,DARK);
        }
        for (int i = 1; i < Math.min(flag.matches(), 4); i++) {
            float x = 1.1F + .97F * i;
            LiquidMesh.volume(pose, out, light, x,-6.3F,-3.49F,x+.47F,-6.08F,-2F,
                    0xfff9dc8c,0xffd47b3b,DARK);
            LiquidMesh.volume(pose, out, light, x,-6.3F,2F,x+.47F,-6.08F,3.49F,
                    0xfff9dc8c,0xffd47b3b,DARK);
        }
    }

    private static void head(PoseStack.Pose p, VertexConsumer out, int light, Face reading) {
        switch (RouteFlagBlock.cause(reading)) {
            case DRY, RESERVE, HOT_CORE -> {
                int hue = RouteFlagBlock.cause(reading) == io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Flag.HOT_CORE ? 0xffff8a40 : 0xff54dcd9;
                LiquidMesh.volume(p,out,light,2.74F,-.96F,-1.09F,5.55F,1.05F,1.09F,0xffcdfbf4,hue,DARK);
                LiquidMesh.volume(p,out,light,3.36F,-1.82F,-.81F,4.93F,-.96F,.81F,hue,hue,SHADE);
                LiquidMesh.volume(p,out,light,3.69F,-2.46F,-.55F,4.59F,-1.82F,.55F,LIGHT,0xffbdebee,hue);
            }
            case DRIVE -> {
                LiquidMesh.volume(p,out,light,2.88F,-1.82F,-.94F,3.85F,1.82F,.94F,0xfffff6c1,0xfffbad4e,DARK);
                LiquidMesh.volume(p,out,light,4.54F,-1.82F,-.94F,5.51F,1.82F,.94F,0xfffff6c1,0xfffbad4e,DARK);
            }
            case JAM, QUEUE, TAIL -> {
                LiquidMesh.volume(p,out,light,2.71F,-1.7F,-1.06F,5.52F,1.76F,1.06F,0xffffaf68,0xffef5639,0xff84232f);
                LiquidMesh.volume(p,out,light,3.70F,-2.07F,-1.12F,4.62F,2.15F,1.12F,SHADE,DARK,DARK);
            }
            case SHORT -> {
                LiquidMesh.volume(p,out,light,2.89F,-1.14F,-1.1F,5.61F,1.14F,1.1F,0xfffff2d8,0xffe0c093,0xff986433);
                LiquidMesh.volume(p,out,light,2.66F,.72F,-1.28F,5.84F,1.41F,1.28F,0xffcec3a6,0xff996b42,DARK);
            }
            default -> {
                LiquidMesh.volume(p,out,light,3.01F,-.87F,-1.05F,5.42F,.84F,1.05F,0xffc8ffd7,0xff67e3a0,DARK);
                LiquidMesh.volume(p,out,light,3.75F,-1.58F,-.85F,4.68F,1.52F,.85F,0xffc8ffd7,0xff67e3a0,DARK);
            }
        }
    }
}
