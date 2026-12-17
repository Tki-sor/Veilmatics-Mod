package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.GondolaRig;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One renderer owns the moving load, including all curved transfers. The
/// inactive branches remain part of the static, cut-to-length block model.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FreightHubRenderer implements BlockEntityRenderer<FreightHubEntity, FreightHubRenderer.State> {
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.FREIGHT_HUB_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<FreightHubEntity, State>) FreightHubRenderer::new);
    }

    private FreightHubRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        DispatchSlip slip = DispatchSlip.NONE;
        ItemStackRenderState icon;
        SolidView eye = SolidView.RELATIVE;
        RunLight.Lens panel;
        boolean upright, pad;
        float x, y, z, angle, width, height, phase;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(FreightHubEntity hub) {
        var at = hub.getBlockPos();
        int x = 0, z = 0, west = 0, north = 0, east = 1, south = 1;
        for (int i = 0; i < hub.length(); i++) {
            var step = hub.face(i);
            x += step.getStepX();
            z += step.getStepZ();
            west = Math.min(west, x);
            east = Math.max(east, x+1);
            north = Math.min(north, z);
            south = Math.max(south, z+1);
        }
        // The clamp may take a cartridge from a socket two bays away.
        var level = hub.getLevel();
        if (level != null && hub.intake() < 0 && hub.entry(level.getGameTime(), 0) < 1
                && (hub.article() == ContentRegistry.MOON_CELL.get()
                    || hub.article() == ContentRegistry.CHARGED_MOON_CELL.get()))
            return new AABB(at).inflate(2, 0, 2);
        // Include the entry sweep even for the first partly visible frame.
        return new AABB(at.getX()+west-.5, at.getY(), at.getZ()+north-.5,
                at.getX()+east+.5, at.getY()+1.6, at.getZ()+south+.5);
    }

    @Override public void extractRenderState(FreightHubEntity hub, State s, float partial,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(hub, s, partial, camera, overlay);
        s.panel = null;
        s.icon = null;
        var level = hub.getLevel();
        var pos = hub.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        double dx = camera.x - pos.getX(), dy = camera.y - pos.getY(), dz = camera.z - pos.getZ();
        double d2 = dx*dx + dy*dy + dz*dz;
        if (d2 > 52*52 || d2 > 32*32 && hub.pieces() == 0) return;
        long now = level.getGameTime();
        s.eye = new SolidView(16*dx, 16*dy, 16*dz);
        boolean moving = hub.length() > 0;
        boolean reduced = WorkshopMotion.reduced();
        s.panel = hub.blocked() ? RunLight.BLOCKED.at(now, partial, pos)
                : (hub.powerless() ? RunLight.OFF : moving ? RunLight.WORK : RunLight.IDLE).still();
        s.pad = d2 < 26*26;
        s.phase = 0;
        if (hub.pieces() == 0 || hub.article() == Items.AIR) return;
        s.slip = d2 <= 30*30 ? hub.slip() : DispatchSlip.NONE;
        s.icon = deck.icon(hub.article(), level);
        if (s.icon == null) return;
        s.upright = CarriedPart.upright(hub.article(), s.icon);
        s.x = s.z = 8;
        s.y = 9.02F;
        s.width = 6.75F;
        s.height = 4.12F;
        s.angle = 0;
        float entry = reduced ? 1 : hub.entry(now, partial);
        if (entry < 1) {
            if (hub.intake() > 0) {
                if (pos.getY() >= WorkshopCutaway.ceiling()) return;
                lower(s, entry, hub.intake());
            } else {
                Direction from = Direction.from3DDataValue(-hub.intake());
                var grip = CellRackRenderer.pickup(level, pos, from, hub.article(), hub.receivedAt(), entry, s.y);
                belt(s, from, entry);
                if (grip != null) {
                    s.x = 8 + grip.x();
                    s.z = 8 + grip.z();
                    s.y = grip.y();
                }
            }
        } else if (moving) {
            float travel = hub.travel(now, partial);
            if (reduced) travel = Math.min(hub.length()-.5F, Math.round(travel));
            s.phase = reduced ? .5F : 1 - Math.abs((travel % 1) * 2 - 1);
            arc(hub, s, travel);
        }
    }

    static void belt(State s, Direction from, float t) {
        var box = s.icon.getModelBoundingBox();
        float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
        boolean flat = s.upright || ConveyorMotion.laidFlat(w, h, d);
        float span = Math.max(w, flat ? d : h), ratio = TransportRenderer.cargoScale(span);
        float walk = 16 * (1 - ConveyorMotion.terminal(.5F * ratio * (flat ? d : h))) * (1-t);
        s.x += walk * from.getStepX();
        s.z += walk * from.getStepZ();
        s.angle = -from.getOpposite().toYRot();
        s.y = Mth.lerp(t, 16 * (ConveyorMotion.DECK + .008F), s.y) + 5*t*(1-t);
        s.width = Mth.lerp(t, 16*span*ratio, s.width);
        s.height = Mth.lerp(t, 16*(flat ? h : d)*ratio, s.height);
    }

    /// Cut only the inner quarter of a corner. The parabolic arc preserves
    /// both approach speeds, so a tray never snags at a branching rail.
    private static void arc(FreightHubEntity hub, State s, float travel) {
        int pivot = Math.min(hub.length()-1, (int) (travel+.5F));
        for (int i = 0; i < pivot; i++) {
            var step = hub.face(i);
            s.x += 16 * step.getStepX();
            s.z += 16 * step.getStepZ();
        }
        var out = hub.face(pivot);
        var in = pivot == 0 ? out : hub.face(pivot-1);
        corner(s, in, out, 16 * (travel - pivot));
    }

    static void lower(State s, float entry, int intake) {
        float fall = 1 - CableFeed.sweep(entry);
        float shift = GondolaRig.LANE * fall;
        s.x += intake == 2 ? shift : intake == 4 ? -shift : 0;
        s.z += intake == 3 ? shift : intake == 1 ? -shift : 0;
        s.y += (16 + CableFeed.PLATFORM - s.y) * fall;
        s.width = Mth.lerp(fall, s.width, CableFeed.width(1));
    }

    static void corner(State s, Direction in, Direction out, float t) {
        if (in == out || Math.abs(t) >= 4) {
            var dir = t < 0 ? in : out;
            s.x += t * dir.getStepX();
            s.z += t * dir.getStepZ();
            s.angle = -dir.toYRot();
            return;
        }
        float u = (t+4)*.125F;
        float a = -4 * (1-u)*(1-u), b = 4*u*u;
        s.x += a * in.getStepX() + b * out.getStepX();
        s.z += a * in.getStepZ() + b * out.getStepZ();
        s.angle = -in.toYRot() - Mth.wrapDegrees(out.toYRot()-in.toYRot()) * u;
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        display(s, poses, out);
    }

    static void display(State s, PoseStack poses, SubmitNodeCollector out) {
        if (s.panel == null) return;
        int light = s.lightCoords;
        poses.pushPose();
        poses.scale(.0625F,.0625F,.0625F);
        var lens = s.panel;
        var eye = s.eye;
        float slide = s.phase * 1.76F;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            for (int i = 0; i < 2; i++) {
                float a = i == 0 ? .42F : 15.1F;
                LiquidMesh.solid(eye,p,m,light,6+slide,2.43F,a,8.24F+slide,3.94F,a+.48F,lens);
                LiquidMesh.solid(eye,p,m,light,a,2.43F,6+slide,a+.48F,3.94F,8.24F+slide,lens);
            }
            if (s.pad) {
                LiquidMesh.solid(eye,p,m,light,1.62F,8.7F,1.62F,2.55F,8.91F,2.55F,lens);
                LiquidMesh.solid(eye,p,m,light,13.45F,8.7F,13.45F,14.38F,8.91F,14.38F,lens);
            }
        });
        if (s.icon != null) {
            poses.translate(s.x, s.y, s.z);
            poses.rotateDegrees(Axis.YP, s.angle);
            DispatchPaper.dock(s.slip, poses, out, light);
            CarriedPart.bed(s.icon, poses, out, light, s.width, s.height, s.upright);
        }
        poses.popPose();
    }
}
