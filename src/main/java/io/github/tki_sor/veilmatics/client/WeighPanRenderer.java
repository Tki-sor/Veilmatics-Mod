package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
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
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Static enamel housing and scale marks are part of the chunk. The shoe,
/// arrow and flag are driven by the real landing slot, even with HUD hidden.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WeighPanRenderer implements BlockEntityRenderer<WeighPanEntity, WeighPanRenderer.State> {
    private static final int DETAIL = 17;
    private static final float RIM_X = 2.85F, NOSE = 1.66F, HEEL = 10.92F, INSET = .09F;
    private final DeckIcons icons;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.WEIGH_PAN_BED.getId(),
                () -> (BlockEntityRendererProvider<WeighPanEntity, State>) WeighPanRenderer::new);
    }

    private WeighPanRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState icon;
        SolidView eye = SolidView.RELATIVE;
        boolean visible, full, near, upright;
        int count;
        float turn, load, notch;
        @Nullable Delivery delivery;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(WeighPanEntity pan, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(pan, state, partial, camera, overlay);
        var level = pan.getLevel();
        var pos = pan.getBlockPos();
        state.visible = false;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        state.visible = true;
        var face = pan.getBlockState().getValue(WeighPanBlock.FACE);
        state.turn = 180 - face.toYRot();
        double x = camera.x - pos.getX() - .5;
        double y = camera.y - pos.getY() - .5;
        double z = camera.z - pos.getZ() - .5;
        state.eye = SolidView.facing(x, y, z, face.getStepX(), face.getStepZ());
        double distance = x * x + y * y + z * z;
        state.near = distance < DETAIL * DETAIL;
        state.count = pan.count();
        state.full = pan.count() >= pan.span();
        state.load = pressure(pan, level.getGameTime(), partial);
        // Seven brass nicks correspond to 1, 2, 4, 8, 16, 32 and 64.
        int lo = Integer.highestOneBit(pan.setting());
        state.notch = Integer.numberOfTrailingZeros(lo) + (pan.setting() - lo) / (float) lo;
        state.icon = pan.silhouette() != Items.AIR && distance < 30 * 30 ? icons.icon(pan.silhouette(), level) : null;
        state.upright = state.icon != null && CarriedPart.upright(pan.silhouette(), state.icon.getModelBoundingBox());
        state.delivery = null;
        if (state.icon == null || !state.near || WorkshopMotion.reduced()) return;
        long now = level.getGameTime();
        var feed = pan.inlet(now);
        if (feed != null) {
            var box = state.icon.getModelBoundingBox();
            float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
            boolean flat = state.upright || ConveyorMotion.laidFlat(w, h, d);
            float length = flat ? d : h, span = Math.max(w, length);
            float scale = 16 * TransportRenderer.cargoScale(span);
            state.delivery = Delivery.at(face, feed, pan.stroke(now, partial), top(state.load),
                    shims(state.count), length * scale, span * scale, (flat ? h : d) * scale);
        }
    }

    /// The pan owns the moving top piece. The other pieces keep their shims.
    /// Coordinates are in bed-local texels, with the dial at the back (+Z).
    private record Delivery(float x, float y, float z, float yaw, float span, float height) {
        static Delivery at(Direction face, Direction feed, float t, float top,
                           int layers, float length, float span, float height) {
            int x = feed == face.getClockWise() ? 1 : feed == face.getCounterClockWise() ? -1 : 0;
            int z = feed == face ? -1 : feed == face.getOpposite() ? 1 : 0;
            float reach = ease(t);
            float edge = 16 * (1 - ConveyorMotion.terminal(length / 32));
            float distance = (8 + edge) * (1 - reach);
            float enter = ease((8 + edge - distance) * 4);
            float seat = top + .15F + layers * .56F;
            float bottom = Mth.lerp(enter, 16 * (ConveyorMotion.DECK + .008F), Math.max(7.18F, Math.max(top + .42F, seat + .05F)));
            float depth = 8 + z * distance - 1.75F * reach;
            // Clear both the pointer frame above a rear delivery and the
            // moving metal rim on either side. Only then settle on the pile.
            float settle = ease(1 - Math.max(Math.abs(depth - 6.25F) / .66F,
                    distance * Math.abs(x) / 1.92F));
            float headroom = z > 0 ? Math.min(2.25F, 9.88F - bottom) : 2.25F;
            float yaw = (z > 0 ? 180 : -x * 90) * (1 - reach);
            float width = Mth.lerp(reach, span, 7.76F);
            if (yaw != 0) {
                float angle = yaw * Mth.DEG_TO_RAD;
                width = Math.min(width, 7.76F / (Math.abs(Mth.cos(angle)) + Math.abs(Mth.sin(angle))));
            }
            return new Delivery(8 + x * distance, Mth.lerp(settle, bottom, seat), depth, yaw, width,
                    Mth.lerp(settle, Mth.lerp(enter, height, headroom), 2.25F));
        }

        private static float ease(float u) {
            float t = Math.clamp(u, 0, 1);
            return t * t * (3 - 2 * t);
        }
    }

    private static float pressure(WeighPanEntity pan, long now, float partial) {
        return WorkshopMotion.reduced() ? Math.min(1, pan.count() / (float) pan.span())
                : pan.compression(now, partial);
    }

    /// A suspended load casts on the spring bed, not on the collision
    /// box at 8 px or the higher dial behind it. The recess is offset
    /// towards the recipient's front even on a sideways approach.
    static void footprint(WeighPanEntity pan, long now, float partial, Vec3 eye, LandingShade shade) {
        var pos = pan.getBlockPos();
        boolean close = eye.distanceToSqr(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5) < DETAIL * DETAIL;
        double y = (top(pressure(pan, now, partial)) + (close ? INSET : 0)) / 16;
        var face = pan.getBlockState().getValue(WeighPanBlock.FACE);
        int dx = face.getStepX(), dz = face.getStepZ();
        double offset = 8 - (NOSE + HEEL) * .5;
        double x = (8 + dx * offset) / 16, z = (8 + dz * offset) / 16;
        double w = (dx == 0 ? 8 - RIM_X : (HEEL - NOSE) * .5) / 16;
        double d = (dz == 0 ? 8 - RIM_X : (HEEL - NOSE) * .5) / 16;
        shade.consume(x - w, 0, z - d, x + w, y, z + d);
    }

    private static float top(float pressure) { return 7.72F - 2.6F * pressure; }

    private static int shims(int count) {
        return count <= 1 ? 0 : count < 5 ? 1 : count < 16 ? 2 : 3;
    }

    static float rollerBed(WeighPanEntity pan, long tick, float partial) {
        return top(pressure(pan, tick, partial));
    }

    static float stackHeight(WeighPanEntity pan, long tick, float partial) {
        float t = WorkshopMotion.reduced() ? 1 : pan.settling(tick, partial);
        int layers = shims(pan.count());
        return .15F + .56F * (layers + (shims(pan.previousCount()) - layers) * (1 - t));
    }

    private static float clearance(int count) {
        return count == 0 ? .45F : 2.6F + .56F * shims(count);
    }

    /// Behind the rim is a sprung weighing plate, not a full-height lid.
    /// Leave room for the 2.25 px display load and its underlying spacers.
    static float seat(WeighPanEntity pan, long now, float partial) {
        float support = clearance(pan.count());
        float t = WorkshopMotion.reduced() ? 1 : pan.settling(now, partial);
        if (t < 1) support += (clearance(pan.previousCount()) - support) * (1 - t);
        return top(pressure(pan, now, partial)) + support;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        int light = state.lightCoords;
        float load = state.load, top = top(load);
        boolean full = state.full, near = state.near;
        int count = state.count;
        float stop = 14F - 2F * state.notch;
        var eye = state.eye;
        poses.pushPose();
        poses.translate(.5F,.5F,.5F);
        poses.rotateDegrees(Axis.YP, state.turn);
        poses.scale(.0625F,.0625F,.0625F);
        poses.translate(-8,-8,-8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) -> {
            final int black = 0xFF19232C, steel = 0xFF566E78, dark = 0xFF344853;
            final int brass = 0xFFD19A5C, copper = 0xFFA76440, brown = 0xFF684134;
            var gauge = (full ? RunLight.FULL : RunLight.IDLE).still();
            final int lit = gauge.top(), tint = gauge.side();
            final int reading = gauge.light(light);
            if (near && top > 5.18F) {
                // Bellows between the fixed bed and the moving cradle.
                LiquidMesh.solid(eye,pose,mesh,light,4,4.03F,3,12,top-.91F,10,steel,dark,black);
                if (top > 6.11F)
                    LiquidMesh.solid(eye,pose,mesh,light,3.8F,4.68F,2.8F,12.2F,5F,10.2F,copper,brown,dark);
            }
            // Chamfered plated rim, with one corner clear for the weight rod.
            LiquidMesh.solid(eye,pose,mesh,light,2,top-.9F,.75F,14,top,11.85F,0xFF556B6F,steel,black);
            LiquidMesh.solid(eye,pose,mesh,light,1,top-.75F,1.8F,2,top+.32F,10.85F,brass,copper,brown);
            LiquidMesh.solid(eye,pose,mesh,light,14,top-.75F,1.8F,15,top+.32F,10.85F,brass,copper,brown);
            if (near) {
                LiquidMesh.solid(eye,pose,mesh,light,2,top,.75F,14,top+.32F,NOSE,brass,copper,brown);
                LiquidMesh.solid(eye,pose,mesh,light,2,top,HEEL,14,top+.32F,11.85F,brass,copper,brown);
                LiquidMesh.solid(eye,pose,mesh,light,RIM_X,top,NOSE,16-RIM_X,top+INSET,HEEL,dark,dark,black);
                // A load needle below the adjustable brass stop, on the face
                // and on the cap so it reads even from overhead.
                float needle = 14F - 12F * load;
                LiquidMesh.solid(eye,pose,mesh,reading,needle-.42F,10.18F,11.57F,
                        needle+.42F,11.88F,12F,lit,tint,black);
                LiquidMesh.solid(eye,pose,mesh,reading,needle-.42F,12.97F,12.02F,
                        needle+.42F,13.3F,13.1F,lit,tint,black);
                LiquidMesh.solid(eye,pose,mesh,light,stop-.65F,13,13.22F,stop+.65F,14,15.67F,
                        0xFFD8AD70,copper,brown);
                if (count > 1) {
                    float bed = top + .1F;
                    int layers = shims(count);
                    for (int i = 0; i < layers; i++) {
                        float layer = bed + .56F*i;
                        LiquidMesh.solid(eye,pose,mesh,light,4,layer,2.5F,12,layer+.45F,10,
                                0xFF94AEB1,steel,black);
                    }
                }
            }
            if (!near && count > 1 && state.icon != null) {
                // Coalesce the shims, without moving the load down as the
                // camera crosses the detail range of the pickup.
                LiquidMesh.solid(eye,pose,mesh,light,4,top,2.5F,12,top+.56F*shims(count),10,
                        0xFF94AEB1,steel,black);
            }
            // This is a physical flag, not just a red/green pixel swap.
            if (full) {
                LiquidMesh.solid(eye,pose,mesh,light,.3F,7,12.3F,.92F,15.86F,13.46F,brass,copper,brown);
                LiquidMesh.solid(eye,pose,mesh,reading,.92F,14.1F,12.15F,4.1F,15.86F,13.62F,lit,tint,brown);
                if (near) LiquidMesh.solid(eye,pose,mesh,light,2.4F,14.6F,12.1F,3.66F,15.36F,12.15F,
                        0xFFF6DFA5,0xFFF6DFA5,brown);
            }
        });
        if (state.icon != null) {
            var cargo = state.delivery;
            if (cargo == null) {
                poses.translate(8, top + .56F * shims(count) + .15F, 6.25F);
                CarriedPart.bed(state.icon, poses, out, light, 7.76F, 2.25F, state.upright);
            } else {
                poses.translate(cargo.x, cargo.y, cargo.z);
                if (cargo.yaw != 0) poses.rotateDegrees(Axis.YP, cargo.yaw);
                CarriedPart.bed(state.icon, poses, out, light, cargo.span, cargo.height, state.upright);
            }
        }
        poses.popPose();
    }
}
