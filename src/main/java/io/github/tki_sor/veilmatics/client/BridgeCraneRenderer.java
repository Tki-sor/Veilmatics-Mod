package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One render state per drive, not one per beam. The item and tongs share
/// the paid stroke, including its very last pose while the outlet is full.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BridgeCraneRenderer implements BlockEntityRenderer<BridgeCraneEntity, BridgeCraneRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.BRIDGE_CRANE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<BridgeCraneEntity, State>) BridgeCraneRenderer::new);
    }

    private BridgeCraneRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        SolidView eye = SolidView.RELATIVE;
        float yaw, run, jaw, tray, size, pitch;
        int layers;
        double x, y, z;
        int lens;
        boolean visible, near, detail, loaded, lieFlat;
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override public AABB getRenderBoundingBox(BridgeCraneEntity crane) {
        var face = crane.direction();
        int length = crane.travel().span();
        return new AABB(crane.getBlockPos()).expandTowards(face.getStepX() * length, -1, face.getStepZ() * length);
    }

    @Override
    public void extractRenderState(BridgeCraneEntity crane, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(crane, state, partialTicks, camera, overlay);
        state.visible = false;
        state.size = 0;
        state.item.clear();
        var level = crane.getLevel();
        var pos = crane.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var stroke = crane.travel();
        float t = ((level.getGameTime() - crane.started()) + partialTicks) / OverheadTravel.PERIOD;
        var face = crane.direction();
        float reach = stroke.reach(t);
        var at = pos.relative(face, Math.round(reach)).below();
        if (!level.hasChunkAt(at)) return;
        double dx = camera.x - pos.getX() - .5 - face.getStepX() * reach;
        double dz = camera.z - pos.getZ() - .5 - face.getStepZ() * reach;
        double dy = camera.y - pos.getY();
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > 52 * 52) return;

        state.visible = true;
        state.near = d2 < 28 * 28;
        state.detail = d2 < 15 * 15;
        state.lightCoords = LightCoordsUtil.getLightCoords(level, at);
        state.eye = new SolidView(16 * (dx * face.getStepZ() - dz * face.getStepX()), 16 * dy,
                16 * (dx * face.getStepX() + dz * face.getStepZ()));
        state.yaw = -face.toYRot();
        state.run = reach * 16;
        state.loaded = stroke.loaded();
        state.tray = -6.5F - 9.25F * stroke.lowered(t);
        state.jaw = state.loaded ? 3.625F : 5.25F;
        state.lens = switch (crane.status()) {
            case READY, EMPTY -> 0xFF63848C;
            case WAIT_POWER -> 0xFFFFB65A;
            case STOPPED -> 0xFFE3C193;
            case MOVING -> state.loaded ? 0xFF5CE4CD : 0xFF6BA5B5;
            default -> 0xFFD86343;
        };
        if (!state.loaded || !state.near) return;
        var item = crane.cargo();
        if (item.isEmpty()) return;
        models.updateForTopItem(state.item, item.copyWithCount(1), ItemDisplayContext.FIXED, level, null, 0);
        if (state.item.isEmpty()) return;
        var bounds = state.item.getModelBoundingBox();
        double width = bounds.maxX - bounds.minX;
        double height = bounds.maxY - bounds.minY;
        double depth = bounds.maxZ - bounds.minZ;
        double span = Math.max(width, Math.max(height, depth));
        if (!Double.isFinite(span) || span <= .0001) return;
        state.x = -(bounds.minX + bounds.maxX) * .5;
        state.lieFlat = depth < span * .24 && height >= depth;
        state.y = state.lieFlat ? -(bounds.minY + bounds.maxY) * .5 : -bounds.minY;
        state.z = state.lieFlat ? -bounds.maxZ : -(bounds.minZ + bounds.maxZ) * .5;
        state.size = (float) (6d / span);
        // Show a short stack through the two open cheeks. Use the model's *real*
        // depth, not a generic "thin item" flag: blocks remain a single load.
        double heightPx = (state.lieFlat ? depth : height) * state.size;
        state.pitch = (float) heightPx + .125F;
        int fit = Math.max(1, (int) (6.375F / state.pitch));
        state.layers = !state.detail ? 1 : Math.min(fit, Math.min(5, item.getCount()));
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1/16F, 1/16F, 1/16F);
        poses.translate(0, 0, state.run);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) ->
                draw(state, pose, mesh));
        if (state.size > 0) {
            poses.translate(0, state.tray + 1.1F, 0);
            for (int i = 0; i < state.layers; i++) {
                poses.pushPose();
                if (state.lieFlat) poses.rotateDegrees(Axis.XP, 90);
                poses.scale(state.size, state.size, state.size);
                poses.translate(state.x, state.y, state.z);
                state.item.submit(poses, out, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
                poses.popPose();
                poses.translate(0F, state.pitch, 0F);
            }
        }
        poses.popPose();
    }

    private static void draw(State s, PoseStack.Pose p, VertexConsumer v) {
        var eye = s.eye;
        int light = s.lightCoords;
        float h = s.tray;
        // A shallow trolley nests in the recess between the cast cheeks.
        LiquidMesh.solid(eye,p,v,light, -4.25F,4.125F,-3.25F,4.25F,8.875F,3.25F,
                0xFF99AEB5,0xFF355467,0xFF142431);
        LiquidMesh.solid(eye,p,v,light, -3.125F,3.375F,-2.25F,3.125F,4.125F,2.25F,
                0xFFE2B56E,0xFFB66838,0xFF603123);
        float jaw = s.jaw;
        for (int sign = -1; sign <= 1; sign += 2) {
            float dz = 2.25F * sign, x = jaw * sign;
            LiquidMesh.solid(eye,p,v,light, -.375F,h+8.125F,dz-.375F,.375F,4.125F,dz+.375F,
                    0xFFD0DCCB,0xFF829CA6,0xFF2C4153);
            LiquidMesh.solid(eye,p,v,light, -jaw-.5F,h+7.625F,dz-.5F,jaw+.5F,h+8.5F,dz+.5F,
                    0xFFFFD58B,0xFFC6773E,0xFF623324);
            // The empty jaws retract sideways, so they never replay a fake parcel.
            if (s.near) {
                // The centre of each cheek is open, even from the working aisle.
                LiquidMesh.solid(eye,p,v,light, x-.5F,h,-3F,x+.5F,h+1.375F,3F,
                        0xFF97BDC3,0xFF365268,0xFF142636);
                LiquidMesh.solid(eye,p,v,light, x-.5F,h+6.875F,-3F,x+.5F,h+7.625F,3F,
                        0xFFADC1C6,0xFF5C7E91,0xFF19354A);
                for (int side = -1; side <= 1; side += 2) {
                    float upright = side * 2.5F;
                    LiquidMesh.solid(eye,p,v,light, x-.5F,h+1.375F,upright-.5F,x+.5F,h+6.875F,upright+.5F,
                            0xFF79979F,0xFF4F7487,0xFF213F52);
                    if (s.detail) {
                        float brass = x + sign * .625F;
                        LiquidMesh.solid(eye,p,v,light, brass-.125F,h+5.75F,upright-.75F,brass+.125F,h+7.25F,upright+.75F,
                                0xFFF5CD89,0xFFBD7440,0xFF6F3A29);
                        float notch = brass + sign * .25F;
                        LiquidMesh.solid(eye,p,v,light, notch-.125F,h+6.25F,upright-.25F,notch+.125F,h+6.75F,upright+.25F,
                                0xFFCCE0DE,0xFF303D44,0xFF132633);
                    }
                }
            } else {
                LiquidMesh.solid(eye,p,v,light, x-.5F,h,-3F,x+.5F,h+7.625F,3F,
                        0xFF79979F,0xFF486977,0xFF19354A);
            }
            float foot = x - 1.25F * sign;
            LiquidMesh.solid(eye,p,v,light, foot-.75F,h,-3F,foot+.75F,h+1F,3F,
                    0xFFC8D6CF,0xFF6B8C97,0xFF243D4C);
            if (!s.near) continue;
            float z = 3.375F * sign;
            LiquidMesh.solid(eye,p,v,light, -2.625F,5.5F,z-.125F,2.625F,7.5F,z+.125F,
                    s.lens,s.lens,0xFF263F4C);
            float outer = x + .625F * sign;
            LiquidMesh.solid(eye,p,v,light, outer-.125F,h+.375F,-2.75F,outer+.125F,h+1.125F,2.75F,
                    0xFFECB468,0xFFAB652F,0xFF653321);
            if (s.detail) {
                // Wheel shoes advance with real carriage position, including a stalled mid-span stop.
                float bearing = 4.36F * sign;
                for (int axle = -1; axle <= 1; axle += 2) {
                    float pin = 1.875F * axle;
                    LiquidMesh.solid(eye,p,v,light, bearing-.11F,6.25F,pin-1.25F,bearing+.11F,8.75F,pin+1.25F,
                            0xFFD4BA8C,0xFFA86736,0xFF613724);
                    double angle = s.run * .84;
                    float center = pin + .625F * (float)Math.sin(angle);
                    float rise = 7.5F + .625F * (float)Math.cos(angle);
                    float peg = bearing + sign * .24F;
                    LiquidMesh.solid(eye,p,v,light, peg-.125F,rise-.375F,center-.375F,peg+.125F,rise+.375F,center+.375F,
                            0xFFCDDED7,0xFFA0B8BD,0xFF3E6171);
                }
            }
        }
        if (s.loaded) {
            // A rigid slatted bed keeps plates, tall blocks and narrow rods seated.
            LiquidMesh.solid(eye,p,v,light, -3.125F,h+.5F,-3F,3.125F,h+1.03125F,3F,
                    0xFF507780,0xFF36776C,0xFF144246);
            if (s.size <= 0) LiquidMesh.solid(eye,p,v,light, -2.875F,h+1.0625F,-2.875F,2.875F,h+6.75F,2.875F,
                    0xFFE3C899,0xFFBB8552,0xFF624136);
        }
    }
}
