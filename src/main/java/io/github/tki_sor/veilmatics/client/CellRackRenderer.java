package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.server.CellRackBlock.Shelf;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;

/// The four physical cells share a single opaque pass. The coloured glass
/// follows only the seat that just gained or returned charge, not a timer.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CellRackRenderer implements BlockEntityRenderer<Shelf, CellRackRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CELL_SHELF.getId(),
                () -> (BlockEntityRendererProvider<Shelf, State>) context -> new CellRackRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        SolidView eye;
        int seats, previous;
        float stroke, tx, ty, tz;
        int stowing = -1;
        boolean close;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(Shelf shelf, Vec3 camera) {
        return shelf.seats() != 0 && shelf.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(shelf, camera);
    }

    @Override public void extractRenderState(Shelf shelf, State s, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(shelf, s, partial, camera, overlay);
        var level = shelf.getLevel();
        var pos = shelf.getBlockPos();
        s.seats = shelf.seats();
        s.previous = shelf.previous();
        s.close = pos.distToCenterSqr(camera) < 22 * 22;
        long now = level == null ? -1 : level.getGameTime();
        s.stroke = PhaseWheel.moving(shelf.moved(), now)
                ? Math.clamp((now - shelf.moved() + partial) / PhaseWheel.RATCHET_TICKS, 0f, 1f) : 1;
        s.stowing = -1;
        if (level != null && s.close && s.stroke < 1 && !WorkshopMotion.reduced()) {
            // A direct deposit and a swap move the real sleeve into its new seat.
            // Match both ends of the same transaction, never a nearby busy tray.
            for (var face : HORIZONTAL) {
                var p = pos.relative(face);
                if (ChunkView.loaded(level, p) && level.getBlockState(p).is(ContentRegistry.CELL_DOCK.get())
                        && level.getBlockEntity(p) instanceof CellDockEntity dock && dock.phase().stores()
                        && dock.rack() == face.getOpposite() && dock.started() == shelf.moved()
                        && PhaseWheel.occupied(s.seats, dock.seat())
                        && PhaseWheel.full(s.seats, dock.seat()) != dock.exportFull()) {
                    stow(s, face, dock.seat(), dock.phase().ships());
                    break;
                }
            }
        }
        s.eye = new SolidView((camera.x-pos.getX()-.5)*16, (camera.y-pos.getY())*16, (camera.z-pos.getZ()-.5)*16);
    }

    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static float pinX(int i) { return i == 1 || i == 2 ? 3.65f : -3.65f; }
    private static float pinZ(int i) { return i < 2 ? -3.65f : 3.65f; }
    private static float ease(float t) { return t*t * (3 - 2*t); }

    static void stow(State s, Direction from, int seat, boolean swap) {
        float t = swap ? Math.max(0, (s.stroke - .32F) / .68F) : s.stroke;
        float left = 1 - ease(t);
        s.stowing = seat;
        s.tx = (16 * from.getStepX() - pinX(seat)) * left;
        s.tz = (16 * from.getStepZ() - pinZ(seat)) * left;
        s.ty = 2.53F * left + 15 * t * (1 - t);
    }

    /// On a direct dispatch the tray already owns the cell. Carry it
    /// from the emptied socket through the shoes before the tray settles.
    record Grip(float x, float y, float z) {}

    static @Nullable Grip pickup(Level level, BlockPos receiver, Direction from, Item article, long received,
                                  float t, float trayY) {
        boolean full = article == ContentRegistry.CHARGED_MOON_CELL.get();
        if (!full && article != ContentRegistry.MOON_CELL.get()) return null;
        var at = receiver.relative(from);
        if (!ChunkView.loaded(level, at) || !(level.getBlockEntity(at) instanceof CellDockEntity dock)
                || !dock.phase().ships() || dock.exportFull() != full || dock.started() != received
                || dock.gate() != from.getOpposite()) return null;
        float head = 1 - ease(Math.clamp((t - .23F) / .77F, 0, 1));
        float pin = dock.rack().getAxis().isHorizontal() ? 1 - ease(Math.min(1, t * 2.25F)) : 0;
        float x = 16 * from.getStepX() * head + (16 * dock.rack().getStepX() + pinX(dock.seat())) * pin;
        float z = 16 * from.getStepZ() * head + (16 * dock.rack().getStepZ() + pinZ(dock.seat())) * pin;
        float y = trayY + (7.128F - trayY) * head - 2.528F * pin
                + 13 * pin * (1 - pin) + 6 * head * (1 - head);
        return new Grip(x, y, z);
    }

    /// The first belt owns the extracted part, even while the clamp takes
    /// it from the socket. Converge on the normal belt path at the seam.
    static void release(TransportRenderer.State s, Direction toward, int seat, float progress) {
        float t = Math.clamp(1 + 2 * progress, 0, 1);
        float left = 1 - ease(t);
        s.x += (toward.getStepX() + pinX(seat) / 16) * left;
        s.z += (toward.getStepZ() + pinZ(seat) / 16) * left;
        s.y += (-2.53F * left + 15 * t * (1 - t)) / 16;
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(s, poses, out);
    }

    static void draw(State s, PoseStack poses, SubmitNodeCollector out) {
        if (s.seats == 0) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.scale(1f/16, 1f/16, 1f/16);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
            for (int seat = 0; seat < PhaseWheel.SEATS; seat++) {
                if (!PhaseWheel.occupied(s.seats, seat)) continue;
                cell(p, v, s, seat, pinX(seat), pinZ(seat));
            }
        });
        poses.popPose();
    }

    private static void cell(PoseStack.Pose p, VertexConsumer v, State s, int seat, float x, float z) {
        int l = s.lightCoords;
        var eye = s.eye;
        boolean full = PhaseWheel.full(s.seats, seat);
        float charge = full ? 1 : 0;
        float dy = 0;
        if (seat == s.stowing) {
            x += s.tx;
            z += s.tz;
            dy = s.ty;
        } else if (s.stroke < 1 && PhaseWheel.full(s.previous, seat) != full) {
            float f = s.stroke * s.stroke * (3 - 2 * s.stroke);
            charge = full ? f : 1 - f;
        }
        int a = LightCoordsUtil.lightCoordsWithEmission(l, 12);
        float split = dy+5.2f + 5.62f * charge;
        if (s.close)
            LiquidMesh.solid(eye,p,v,l,x-1.9f,dy+4.6f,z-1.9f,x+1.9f,dy+5.2f,z+1.9f,0xFFC19262,0xFF98563F,0xFF4A3940);
        if (charge > 0)
            LiquidMesh.solid(eye,p,v,a,x-1.75f,s.close ? dy+5.2f : dy+4.6f,z-1.75f,x+1.75f,split,z+1.75f,
                    0xFFEAD7FF,0xFFB99AF8,0xFF74569F);
        if (charge < 1)
            LiquidMesh.solid(eye,p,v,l,x-1.75f,s.close || charge > 0 ? split : dy+4.6f,z-1.75f,x+1.75f,dy+10.82f,z+1.75f,
                    0xFF748793,0xFF4A6271,0xFF2A4150);
        boolean lit = charge > .5f;
        LiquidMesh.solid(eye,p,v,l,x-1.88f,dy+10.82f,z-1.88f,x+1.88f,dy+11.68f,z+1.88f,
                lit ? 0xFFFAC47F : 0xFF8CA5AA,0xFF80523B,0xFF503438);
        float y = dy+12.16f + 1.06f * charge;
        LiquidMesh.solid(eye,p,v,lit ? a : l,x-1.24f,dy+11.68f,z-1.24f,x+1.24f,y,z+1.24f,
                lit ? 0xFFF7E8FF : 0xFF425664,lit ? 0xFFC7AAFF : 0xFF314958,lit ? 0xFF745498 : 0xFF263947);
        if (s.close && eye.y() > y)
            LiquidMesh.cap(p,v,lit ? a : l,x-.78f,y+.018f,z-.35f,x+.78f,z+.35f,lit ? 0xFFC594EB : 0xFF1D2C35);
    }
}
