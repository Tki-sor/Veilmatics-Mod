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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.SampleCarouselEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SampleCarouselRenderer implements BlockEntityRenderer<SampleCarouselEntity, SampleCarouselRenderer.State> {
    private final DeckIcons icons;

    private SampleCarouselRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CAROUSEL.getId(),
                () -> (BlockEntityRendererProvider<SampleCarouselEntity, State>) SampleCarouselRenderer::new);
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] loads = new ItemStackRenderState[4];
        final Item[] kinds = new Item[4];
        final float[] entering = new float[4];
        final int[] fromX = new int[4], fromZ = new int[4];
        final boolean[] routed = new boolean[4];
        final float[] slideX = new float[4], slideY = new float[4], slideZ = new float[4];
        float quarters, extension;
        boolean returning;
        int active;
        RunLight.Lens lamp;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(SampleCarouselEntity head) {
        var body = new AABB(head.getBlockPos());
        return head.moving() == 0 ? body : body.inflate(9);
    }

    @Override public boolean shouldRender(SampleCarouselEntity entity, Vec3 camera) {
        return !entity.isEmpty() && entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    @Override public void extractRenderState(SampleCarouselEntity table, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, state, partial, camera, overlay);
        var level = table.getLevel();
        long tick = level.getGameTime();
        int turn = table.quarterTurns();
        int total = SampleCarouselEntity.travelTicks(turn);
        float elapsed = tick - table.startedAt() + partial;
        boolean working = table.activeSlot() >= 0 && elapsed >= 0 && elapsed < total;
        state.active = working ? table.activeSlot() : -1;
        state.quarters = table.phase() + SampleCarouselEntity.rotation(turn, elapsed);
        state.extension = working ? ease((elapsed - total + 3) / 3) : 0;
        state.returning = table.mode() == SampleCarouselEntity.Mode.RETURNING;
        state.lamp = switch (table.mode()) {
            case TURNING -> working || table.moving() > 0 ? RunLight.WORK.still() : RunLight.IDLE.still();
            case BLOCKED, RETURN_BLOCKED -> RunLight.BLOCKED.at(tick, partial, state.blockPos);
            case NO_BENCH, SURPLUS, RETURNING -> RunLight.FULL.still();
            case PAUSED, UNLOADED -> RunLight.OFF.still();
            case IDLE, QUEUED -> RunLight.IDLE.still();
        };
        boolean near = state.blockPos.distToCenterSqr(camera) < 26 * 26;
        for (int i = 0; i < 4; i++) {
            var stack = table.getItem(i);
            state.kinds[i] = stack.isEmpty() ? null : stack.getItem();
            state.loads[i] = near ? icons.parcel(stack, level) : null;
            var ride = table.ride(i);
            state.routed[i] = ride != null;
            if (ride != null) {
                float age = table.heldAt() >= 0 ? table.heldAt() - ride.started() : tick - ride.started() + partial;
                slide(state, i, ride, age);
                if (state.blockPos.getY() + (int) Math.floor((state.slideY[i] + 7) / 16) > WorkshopCutaway.ceiling())
                    state.kinds[i] = null;
                continue;
            }
            var from = table.receivedFrom(i);
            state.fromX[i] = from.getStepX();
            state.fromZ[i] = from.getStepZ();
            state.entering[i] = from.getAxis().isHorizontal()
                    ? 1 - ease((tick - table.receivedAt(i) + partial) / 2F) : 0;
        }
    }

    /// Follow the actual socket-by-socket path. A raised bench is reached
    /// through its vertical guide, not via a diagonal through the floor.
    static void slide(State s, int slot, SampleCarouselEntity.Carriage ride, float age) {
        int edges = ride.edges();
        float x = 0, y = 0, z = 0;
        float distance = Math.clamp(age / SampleCarouselEntity.Carriage.TICKS, 0, edges - 1F);
        float along = .5F + distance;
        for (int i = 0; i < edges && along > 0; i++, along--) {
            var side = ride.step(i);
            float length = Math.min(1, along) * 16;
            x += side.getStepX() * length;
            y += side.getStepY() * length;
            z += side.getStepZ() * length;
        }
        s.slideX[slot] = x;
        s.slideY[slot] = y;
        s.slideZ[slot] = z;
    }

    /// Idle housings and the recessed transfer bridges live in the chunk mesh.
    /// Only occupied pockets, the index light and sliding pushers need a pose.
    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(s, poses, out, camera);
    }

    static void draw(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double x = 16 * (camera.pos.x - s.blockPos.getX() - .5);
        double y = 16 * (camera.pos.y - s.blockPos.getY());
        double z = 16 * (camera.pos.z - s.blockPos.getZ() - .5);
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        int light = s.lightCoords;
        var lamp = s.lamp;
        var center = new SolidView(x, y, z);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) ->
                LiquidMesh.solid(center, pose, sink, light, -.69F, 7.5F, -.69F, .69F, 7.62F, .69F, lamp));
        if (x * x + y * y + z * z < 26 * 26 * 256) {
            for (int i = 0; i < 4; i++) {
                if (s.kinds[i] == null) continue;
                if (s.routed[i]) {
                    carriage(s, i, poses, out, x, y, z);
                    continue;
                }
                float quarter = s.quarters + i;
                double angle = quarter * Math.PI / 2;
                float sn = (float) Math.sin(angle), cs = (float) Math.cos(angle);
                var eye = new SolidView(x * cs + z * sn, y, z * cs - x * sn);
                boolean selected = i == s.active;
                float r = 4.9F + (selected ? 2.35F * s.extension : 0);
                var nib = selected ? lamp : RunLight.IDLE.still();
                poses.pushPose();
                poses.rotateDegrees(Axis.YP, -90F * quarter);
                out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
                    LiquidMesh.solid(eye, pose, sink, light, -.52F, 6.26F, -r + 1.45F, .52F, 6.62F, -1.47F,
                            0xffdd9656, 0xff955335, 0xff382b24);
                    LiquidMesh.solid(eye, pose, sink, light, -2.33F, 6.22F, -r - 1.87F, 2.33F, 6.78F, -r + 1.99F,
                            0xff64868c, 0xff354b53, 0xff14262d);
                    LiquidMesh.solid(eye, pose, sink, light, -2.05F, 6.78F, -r - 1.87F, 2.05F, 7F, -r + 1.99F,
                            0xff192f3b, 0xff172932, 0xff0e191f);
                    LiquidMesh.solid(eye, pose, sink, light, -1.26F, 6.95F, -r + 1.62F, 1.26F, 7.36F, -r + 1.99F, nib);
                });
                if (s.loads[i] != null) place(s, i, poses, out, r, sn, cs);
                poses.popPose();
            }
        }
        poses.popPose();
    }

    private static void carriage(State s, int i, PoseStack poses, SubmitNodeCollector out,
                                 double x, double y, double z) {
        float dx = s.slideX[i], dy = s.slideY[i], dz = s.slideZ[i];
        var eye = new SolidView(x - dx, y - dy, z - dz);
        int light = s.lightCoords;
        poses.pushPose();
        poses.translate(dx, dy, dz);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            LiquidMesh.solid(eye, pose, sink, light, -2.38F, 6.21F, -2.38F, 2.38F, 6.7F, 2.38F,
                    0xffe7ae70, 0xffa65e39, 0xff452f27);
            LiquidMesh.solid(eye, pose, sink, light, -1.98F, 6.7F, -1.98F, 1.98F, 7F, 1.98F,
                    0xff19303a, 0xff223c43, 0xff0e191f);
        });
        var icon = s.loads[i];
        if (icon != null) {
            poses.translate(0, 7.02F, 0);
            CarriedPart.bed(icon, poses, out, light, 4.12F, 2.04F,
                    CarriedPart.upright(s.kinds[i], icon.getModelBoundingBox()));
        }
        poses.popPose();
    }

    /// The belt keeps ownership up to its mechanical stop. Continue from
    /// that same footprint only after the server accepts this exact piece.
    private static void place(State s, int i, PoseStack poses, SubmitNodeCollector out, float r, float sn, float cs) {
        var icon = s.loads[i];
        var box = icon.getModelBoundingBox();
        boolean upright = CarriedPart.upright(s.kinds[i], box);
        float enter = s.entering[i], span = 4.12F, height = 2.04F;
        float dx = 0, dz = -r;
        float exit = s.returning && s.active == i ? s.extension : 0;
        float blend = Math.max(enter, exit);
        if (blend > 0) {
            float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
            boolean flat = upright || ConveyorMotion.laidFlat(w, h, d);
            float length = flat ? d : h;
            float extent = Math.max(w, length);
            float scale = TransportRenderer.cargoScale(extent);
            float end = 16 * (1.5F - ConveyorMotion.terminal(length * scale / 2));
            dx = enter * end * (s.fromX[i] * cs + s.fromZ[i] * sn);
            dz += enter * (r + end * (s.fromZ[i] * cs - s.fromX[i] * sn));
            // A return belt starts at the block seam, not the recessed
            // stop of an incoming belt. Slide off the last 0.75 px of shoe.
            dz -= .75F * exit;
            span += blend * (extent * scale * 16 - span);
            height += blend * ((flat ? h : d) * scale * 16 - height);
        }
        poses.translate(dx, 7.02F + .108F * blend, dz);
        CarriedPart.bed(icon, poses, out, s.lightCoords, span, height, upright);
    }
}
