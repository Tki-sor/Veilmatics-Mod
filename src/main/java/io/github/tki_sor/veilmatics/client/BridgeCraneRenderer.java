package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.FreightSight;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.item.Item;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.BlockAndLightGetter;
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
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.BRIDGE_CRANE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<BridgeCraneEntity, State>) BridgeCraneRenderer::new);
    }

    private BridgeCraneRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        final LandingShade shade = new LandingShade();
        ItemStackRenderState item;
        SolidView eye = SolidView.RELATIVE;
        float yaw, run, jaw, tray, size, pitch, cross, lead;
        int layers, jawLight;
        double x, y, z;
        RunLight.Lens lens = RunLight.OFF.still();
        boolean visible, near, detail, loaded, lieFlat;
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override public boolean shouldRender(BridgeCraneEntity crane, Vec3 camera) {
        var p = crane.getBlockPos();
        var f = crane.direction();
        int length = crane.travel().span();
        return FreightSight.visible(camera.x - p.getX() - .5, camera.y - p.getY() - .5, camera.z - p.getZ() - .5,
                f.getStepX() * length, 0, f.getStepZ() * length, CameraController.planning());
    }

    @Override public AABB getRenderBoundingBox(BridgeCraneEntity crane) {
        var face = crane.direction();
        int length = crane.travel().span();
        return new AABB(crane.getBlockPos()).expandTowards(face.getStepX() * length, -HoistChain.DEEP, face.getStepZ() * length);
    }

    @Override
    public void extractRenderState(BridgeCraneEntity crane, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(crane, state, partialTicks, camera, overlay);
        state.visible = false;
        state.size = 0;
        state.shade.clear();
        state.item = null;
        var level = crane.getLevel();
        var pos = crane.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var stroke = crane.travel();
        float t = ((level.getGameTime() - crane.started()) + partialTicks) / OverheadTravel.PERIOD;
        var face = crane.direction();
        float reach = stroke.reach(t);
        var at = pos.relative(face, Math.round(reach)).below();
        double dx = camera.x - pos.getX() - .5 - face.getStepX() * reach;
        double dz = camera.z - pos.getZ() - .5 - face.getStepZ() * reach;
        double dy = camera.y - pos.getY();
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > FreightSight.FOLLOW_HOIST * FreightSight.FOLLOW_HOIST && !CameraController.planning()) return;

        if (!level.getChunkSource().hasChunk(at.getX() >> 4, at.getZ() >> 4)) return;
        state.visible = true;
        state.near = d2 < 28 * 28;
        state.detail = d2 < 15 * 15;
        state.lightCoords = LightCoordsUtil.getLightCoords(level, at);
        state.eye = new SolidView(16 * (dx * face.getStepZ() - dz * face.getStepX()), 16 * dy,
                16 * (dx * face.getStepX() + dz * face.getStepZ()));
        state.yaw = -face.toYRot();
        state.run = reach * 16;
        state.loaded = stroke.loaded();
        state.tray = -6.5F - crane.chain().payout(stroke, t);
        state.cross = state.lead = 0;
        float grip = crane.chain().grip(stroke, t);
        state.jaw = 5.25F - 1.625F * grip;
        // Only the last bite can reach an inset scale. Never query a berth
        // in another column or scan the floor while the carriage is travelling.
        int berth = crane.chain().depth(stroke.phase());
        float bite = (-state.tray - 6.5F - (berth - HoistChain.SHALLOW) * 16) / 9.25F;
        if (bite > 0 && level.getBlockEntity(at.below(berth - 1)) instanceof WeighPanEntity pan
                && !pan.isRemoved() && pan.getBlockState().getBlock() instanceof WeighPanBlock) {
            var front = pan.getBlockState().getValue(WeighPanBlock.FACE);
            float guide = Math.min(1, 3 * bite);
            guide *= guide * (3 - 2 * guide);
            float offset = 1.75F * guide;
            state.cross = offset * (front.getStepX() * face.getStepZ() - front.getStepZ() * face.getStepX());
            state.lead = offset * (front.getStepX() * face.getStepX() + front.getStepZ() * face.getStepZ());
            state.jaw -= .875F * guide * (1 - grip);
            state.tray -= bite * (16.25F - WeighPanRenderer.seat(pan, level.getGameTime(), partialTicks));
        }
        boolean readLoad = state.loaded && d2 <= FreightSight.READ_LOAD * FreightSight.READ_LOAD;
        state.jawLight = state.near || readLoad
                ? liftLight(level, at, state.lightCoords, state.tray) : state.lightCoords;
        // A paid step may outlive its server tick (sleeping chunk or a late
        // update). The trolley must not advertise motion after its jaws stop.
        RunLight signal = switch (crane.status()) {
            case READY, EMPTY, WHOLE_LOT -> RunLight.IDLE;
            case MOVING -> t >= 0 && t < 1 ? RunLight.WORK : RunLight.IDLE;
            case STOCKED -> RunLight.FULL;
            case FULL -> stroke.phase() == OverheadTravel.Phase.LOWER ? RunLight.BLOCKED : RunLight.FULL;
            default -> RunLight.OFF;
        };
        state.lens = signal.at(level.getGameTime(), partialTicks, pos);
        state.shade.grip(level, pos, face, camera, state.cross / 16d, state.tray / 16d,
                reach + state.lead / 16d, state.jaw, state.loaded, partialTicks);
        // The cargo used to turn into a wooden box before even reaching
        // ordinary zoom-out. Keep one cached layer, not all five plates.
        if (!readLoad) return;
        int quantity = crane.cargoSize();
        if (quantity == 0) return;
        var plain = crane.plainLayer();
        if (plain != null) state.item = deck.icon(plain, level);
        else {
            var item = crane.cargo();
            plain = item.getItem();
            item.setCount(1);
            state.item = deck.parcel(item, level);
        }
        load(state, plain, quantity);
    }

    static void load(State state, Item plain, int quantity) {
        if (state.item == null) return;
        var bounds = state.item.getModelBoundingBox();
        double width = bounds.maxX - bounds.minX;
        double height = bounds.maxY - bounds.minY;
        double depth = bounds.maxZ - bounds.minZ;
        double span = Math.max(width, Math.max(height, depth));
        if (!Double.isFinite(span) || span <= .0001) return;
        state.x = -(bounds.minX + bounds.maxX) * .5;
        // A crane jaw is not a separate inventory display. Use the same face
        // as the scale and belt on both sides of the lift.
        state.lieFlat = !CarriedPart.upright(plain, bounds) && !ConveyorMotion.laidFlat(width, height, depth);
        state.y = state.lieFlat ? -(bounds.minY + bounds.maxY) * .5 : -bounds.minY;
        state.z = state.lieFlat ? -bounds.minZ : -(bounds.minZ + bounds.maxZ) * .5;
        state.size = (float) (6d / span);
        // Show a short stack through the two open cheeks. Use the model's *real*
        // depth, not a generic "thin item" flag: blocks remain a single load.
        double heightPx = (state.lieFlat ? depth : height) * state.size;
        state.pitch = (float) heightPx + .125F;
        int fit = Math.max(1, (int) (6.375F / state.pitch));
        state.layers = !state.detail ? 1 : Math.min(fit, Math.min(5, quantity));
    }

    /// At each lower detent the shoes clear the floor by a quarter pixel.
    /// Sample the shaft itself, never the receiving crate or an unloaded chunk.
    private static int liftLight(BlockAndLightGetter level, BlockPos top, int beam, float tray) {
        float extra = (-tray + .25F) / 16 - 1;
        if (extra <= 0) return beam;
        int drop = (int) Math.ceil(extra);
        int bottom = LightCoordsUtil.getLightCoords(level, top.below(drop));
        float rise = drop - extra;
        if (rise == 0) return bottom;
        int upper = drop == 1 ? beam : LightCoordsUtil.getLightCoords(level, top.below(drop - 1));
        return LightCoordsUtil.smoothWeightedBlend(bottom, upper, 0, 0, 1 - rise, rise, 0, 0);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        display(state, poses, out);
    }

    static void display(State state, PoseStack poses, SubmitNodeCollector out) {
        if (!state.visible) return;
        state.shade.submit(poses, out);
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1/16F, 1/16F, 1/16F);
        poses.translate(0, 0, state.run);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) ->
                draw(state, pose, mesh));
        if (state.size > 0) {
            poses.translate(state.cross, state.tray + 1.1F, state.lead);
            for (int i = 0; i < state.layers; i++) {
                poses.pushPose();
                if (state.lieFlat) poses.rotateDegrees(Axis.XP, -90);
                poses.scale(state.size, state.size, state.size);
                poses.translate(state.x, state.y, state.z);
                state.item.submit(poses, out, state.jawLight, OverlayTexture.NO_OVERLAY, 0);
                poses.popPose();
                poses.translate(0F, state.pitch, 0F);
            }
        }
        poses.popPose();
    }

    private static void draw(State s, PoseStack.Pose p, VertexConsumer v) {
        var eye = s.eye;
        int light = s.jawLight;
        float h = s.tray;
        RunwayGear.draw(s, p, v);
        float jaw = s.jaw;
        for (int sign = -1; sign <= 1; sign += 2) {
            float dz = 2.5F * sign + s.lead, x = jaw * sign + s.cross;
            // The cable eyes stay under the drums. The spreader slides over
            // those eyes toward the centre of the scale, clear of its dial.
            LiquidMesh.solid(eye,p,v,light, Math.min(-2.75F,s.cross-jaw-.5F),h+7.625F,dz-.5F,
                    Math.max(2.75F,s.cross+jaw+.5F),h+8.5F,dz+.5F,
                    0xFFFFD58B,0xFFC6773E,0xFF623324);
            if (s.lead != 0) {
                float rod = 2.375F*sign;
                LiquidMesh.solid(eye,p,v,light,rod-.32F,h+7.75F,-2.875F+Math.min(0,s.lead),
                        rod+.32F,h+8.56F,2.875F+Math.max(0,s.lead),
                        0xFFBCD5D8,0xFF568399,0xFF223D53);
            }
            // The empty jaws retract sideways, so they never replay a fake parcel.
            if (s.near) {
                // The centre of each cheek is open, even from the working aisle.
                LiquidMesh.solid(eye,p,v,light, x-.5F,h,s.lead-3F,x+.5F,h+1.375F,s.lead+3F,
                        0xFF97BDC3,0xFF365268,0xFF142636);
                LiquidMesh.solid(eye,p,v,light, x-.5F,h+6.875F,s.lead-3F,x+.5F,h+7.625F,s.lead+3F,
                        0xFFADC1C6,0xFF5C7E91,0xFF19354A);
                for (int side = -1; side <= 1; side += 2) {
                    float upright = side * 2.5F + s.lead;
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
            } else if (s.size > 0) {
                // Leave the two sides open between the spreader and the foot.
                // The far cheek otherwise conceals the load on the last lift.
                for (int side = -1; side <= 1; side += 2) {
                    float post = s.lead + 2.5F * side;
                    LiquidMesh.solid(eye,p,v,light, x-.5F,h,post-.5F,x+.5F,h+7.625F,post+.5F,
                            0xFF79979F,0xFF486977,0xFF19354A);
                }
            } else {
                LiquidMesh.solid(eye,p,v,light, x-.5F,h,s.lead-3F,x+.5F,h+7.625F,s.lead+3F,
                        0xFF79979F,0xFF486977,0xFF19354A);
            }
            float foot = x - 1.25F * sign;
            LiquidMesh.solid(eye,p,v,light, foot-.75F,h,s.lead-3F,foot+.75F,h+1F,s.lead+3F,
                    0xFFC8D6CF,0xFF6B8C97,0xFF243D4C);
            if (!s.near) continue;
            float outer = x + .625F * sign;
            LiquidMesh.solid(eye,p,v,light, outer-.125F,h+.375F,s.lead-2.75F,outer+.125F,h+1.125F,s.lead+2.75F,
                    0xFFECB468,0xFFAB652F,0xFF653321);
        }
        if (s.loaded) {
            // A rigid slatted bed keeps plates, tall blocks and narrow rods seated.
            LiquidMesh.solid(eye,p,v,light, s.cross-3.125F,h+.5F,s.lead-3F,s.cross+3.125F,h+1.03125F,s.lead+3F,
                    0xFF507780,0xFF36776C,0xFF144246);
            if (s.size <= 0) LiquidMesh.solid(eye,p,v,light, s.cross-2.875F,h+1.0625F,s.lead-2.875F,s.cross+2.875F,h+6.75F,s.lead+2.875F,
                    0xFFE3C899,0xFFBB8552,0xFF624136);
        }
    }
}
