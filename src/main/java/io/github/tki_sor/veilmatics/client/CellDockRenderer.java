package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// The two cam shoes close only after a real cargo handoff. At rest the
/// full frame, collar and polarity inlays stay in the static chunk mesh.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CellDockRenderer implements BlockEntityRenderer<CellDockEntity, CellDockRenderer.State> {
    private final DeckIcons icons;

    private CellDockRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CELL_DOCK_LIFT.getId(),
                () -> (BlockEntityRendererProvider<CellDockEntity, State>) CellDockRenderer::new);
    }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState load;
        @Nullable Item kind;
        float close, approach, yaw, dx, dz;
        float panY, panSize;
        boolean near;
        RunLight.Lens lamp;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(CellDockEntity dock, Vec3 camera) {
        return (dock.loaded() || dock.phase().working() || dock.phase().blocked())
                && dock.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(dock, camera);
    }

    @Override public AABB getRenderBoundingBox(CellDockEntity dock) {
        var at = dock.getBlockPos();
        var from = dock.gate();
        return dock.phase() == CellDockEntity.State.ACCEPTING
                ? new AABB(at).expandTowards(from.getStepX(), 0, from.getStepZ()) : new AABB(at);
    }

    private static float ease(float x) {
        float t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override public void extractRenderState(CellDockEntity dock, State s, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(dock, s, partial, camera, overlay);
        var level = dock.getLevel();
        long now = level.getGameTime();
        var phase = dock.phase();
        long dt = now - dock.started();
        boolean active = phase.working() && dt >= 0 && dt < CellDockEntity.STROKE;
        boolean animate = active && !WorkshopMotion.reduced();
        float t = animate ? (dt + partial) / CellDockEntity.STROKE : 1;
        s.near = s.blockPos.distToCenterSqr(camera) < 30 * 30;
        s.lamp = phase.blocked() ? RunLight.BLOCKED.at(now, partial, s.blockPos)
                : (active ? RunLight.WORK : dock.loaded() ? RunLight.FULL : RunLight.IDLE).still();
        s.kind = !dock.loaded() ? null : dock.charged()
                ? ContentRegistry.CHARGED_MOON_CELL.get() : ContentRegistry.MOON_CELL.get();
        s.load = icons.icon(s.kind, level);
        pose(s, phase, dock.gate(), dock.loaded(), t);
        s.panSize = 0;
        if (s.approach <= 0) return;
        var at = s.blockPos.relative(dock.gate());
        if (!ChunkView.loaded(level, at)) return;
        var source = level.getBlockEntity(at);
        if (source instanceof RopeLoaderEntity tray && tray.face() == dock.gate().getOpposite()) {
            s.panY = CableFeed.pan(tray.displayed() + 1) + .01F;
            s.panSize = CableFeed.TRAY;
        } else if (source instanceof FreightGateEntity bay && bay.face() == dock.gate().getOpposite()) {
            s.panY = 9.01F;
            s.panSize = FreightGateRenderer.WIDTH;
        }
    }

    static void pose(State s, CellDockEntity.State phase, Direction gate, boolean loaded, float t) {
        s.approach = phase == CellDockEntity.State.ACCEPTING && gate.getAxis().isHorizontal()
                ? 1 - ease(1.36F * t) : 0;
        s.dx = gate.getStepX() * s.approach;
        s.dz = gate.getStepZ() * s.approach;
        s.yaw = s.approach * net.minecraft.util.Mth.wrapDegrees(-gate.getOpposite().toYRot());
        s.close = loaded ? 1 - ease(1.6F * s.approach)
                : phase == CellDockEntity.State.SHIPPING ? 4 * t * (1 - t) : 1 - ease(t);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(s, poses, out, camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY(), camera.pos.z - s.blockPos.getZ() - .5);
    }

    static void draw(State s, PoseStack poses, SubmitNodeCollector out, double x, double y, double z) {
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        int light = s.lightCoords;
        var eye = new SolidView(x * 16, y * 16, z * 16);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
            for (int side = -1; side <= 1; side += 2) {
                float pin = side * 4.95F;
                LiquidMesh.solid(eye, p, v, light, pin - .8F, 10, pin - .8F, pin + .8F, 10.18F, pin + .8F, s.lamp);
                if (!s.near || s.close <= .025F) continue;
                float at = side * (4.14F - 1.04F * s.close);
                LiquidMesh.solid(eye, p, v, light, Math.min(pin, at) - .48F, 8.38F, at - .47F,
                        Math.max(pin, at) + .48F, 9.25F, at + .47F,
                        0xffe5ab73, 0xff985939, 0xff543929);
                LiquidMesh.solid(eye, p, v, light, at - .54F, 7.14F, at - .72F, at + .54F, 9.44F, at + .72F,
                        0xff71949b, 0xff3b5b67, 0xff1b303a);
            }
        });
        if (s.load != null && s.kind != null) place(s, poses, out);
        poses.popPose();
    }

    private static void place(State s, PoseStack poses, SubmitNodeCollector out) {
        var box = s.load.getModelBoundingBox();
        boolean upright = CarriedPart.upright(s.kind, box);
        float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
        boolean flat = upright || ConveyorMotion.laidFlat(w, h, d);
        float length = flat ? d : h;
        float extent = Math.max(w, length);
        float scale = TransportRenderer.cargoScale(extent);
        float stop = 16 * (1.5F - ConveyorMotion.terminal(length * scale / 2));
        float width = extent * scale * 16, height = (flat ? h : d) * scale * 16, y = 7.128F;
        if (s.panSize > 0) {
            stop = 16;
            float a = s.approach;
            y += a * (s.panY - y) + 6 * a * (1 - a);
            width += a * (s.panSize - width);
            height += a * (CableFeed.HEADROOM - height);
        }
        poses.translate(s.dx * stop, y, s.dz * stop);
        if (s.yaw != 0) poses.rotateDegrees(Axis.YP, s.yaw);
        CarriedPart.bed(s.load, poses, out, s.lightCoords, width, height, upright);
    }
}
