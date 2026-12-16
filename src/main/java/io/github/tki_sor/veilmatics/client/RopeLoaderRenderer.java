package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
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

/// The weighing pan pushes the tally up the enamel face. Four long
/// brass teeth show the batch setting; teal enamel identifies a discharge.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RopeLoaderRenderer implements BlockEntityRenderer<RopeLoaderEntity, RopeLoaderRenderer.State> {
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROPE_LOADER_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<RopeLoaderEntity, State>) RopeLoaderRenderer::new);
    }

    private RopeLoaderRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        ItemStackRenderState icon;
        SolidView eye = SolidView.RELATIVE;
        boolean active, loaded, near, receiver, upright, blocked;
        int goal, count, lane;
        float turn, load, placing;
        float startX, startZ, startYaw, startWidth, startHeight;
        RunLight.Lens needle = RunLight.IDLE.still(), outlet = RunLight.IDLE.still();
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(RopeLoaderEntity table) {
        var face = table.face();
        return new AABB(table.getBlockPos()).expandTowards(face.getStepX(), .6, face.getStepZ());
    }

    @Override public void extractRenderState(RopeLoaderEntity table, State s, float partial,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, s, partial, camera, overlay);
        s.active = false;
        s.icon = null;
        var level = table.getLevel();
        var pos = table.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var face = table.face();
        double x = camera.x - pos.getX() - .5;
        double y = camera.y - pos.getY() - .5;
        double z = camera.z - pos.getZ() - .5;
        double distance = x*x + y*y + z*z;
        s.loaded = table.displayed() != 0;
        if (distance > 38*38 || !s.loaded && distance > 22*22) return;
        s.active = true;
        s.near = distance < 14*14;
        s.turn = 180 - face.toYRot();
        s.eye = SolidView.facing(x, y, z, face.getStepX(), face.getStepZ());
        s.receiver = s.loaded ? table.unloading() : table.belowStation(level);
        s.goal = s.receiver ? 16 : io.github.tki_sor.veilmatics.server.RopeLoaderBlock.batch(table.getBlockState());
        s.count = table.displayed();
        s.lane = table.lane();
        s.placing = WorkshopMotion.reduced() || (s.receiver && pos.getY() >= WorkshopCutaway.ceiling())
                ? 1 : table.placing(level.getGameTime(), partial);
        float travelling = table.scale(level.getGameTime(), partial);
        s.load = WorkshopMotion.reduced() ? s.count : travelling;
        boolean moving = Math.abs(travelling - s.count) > .001F;
        s.needle = (moving ? RunLight.WORK : s.count >= s.goal ? RunLight.FULL : RunLight.IDLE).still();
        s.blocked = table.blocked();
        s.outlet = s.blocked ? RunLight.BLOCKED.at(level.getGameTime(), partial, pos)
                : (moving ? RunLight.WORK : RunLight.IDLE).still();
        if (!s.loaded || table.article() == Items.AIR) return;
        s.icon = deck.icon(table.article(), level);
        if (s.icon == null) return;
        s.upright = CarriedPart.upright(table.article(), s.icon.getModelBoundingBox());
        if (!s.receiver && s.placing < 1) {
            var source = pos.relative(face);
            var entry = level.hasChunkAt(source) && level.getBlockEntity(source) instanceof TransportBlockEntity belt
                    ? belt.entrySide() : face;
            intake(s, face, entry);
        }
    }

    /// Until the pan accepts a piece it rests behind the belt's end stop.
    /// Start at that footprint, including the tangent of a curved approach.
    private static void intake(State s, Direction face, Direction entry) {
        var box = s.icon.getModelBoundingBox();
        float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
        boolean flat = s.upright || ConveyorMotion.laidFlat(w, h, d);
        float span = Math.max(w, flat ? d : h);
        float scale = TransportRenderer.cargoScale(span);
        s.startWidth = 16 * span * scale;
        s.startHeight = 16 * (flat ? h : d) * scale;
        float length = flat ? d : h;
        boolean bend = entry.getAxis().isHorizontal() && entry.getAxis() != face.getAxis();
        float radius = .5F * scale * (bend ? (float) Math.hypot(w, length) : length);
        float stop = ConveyorMotion.terminal(1, radius, bend);
        if (bend) {
            float side = entry == face.getClockWise() ? 1 : -1;
            s.startX = 8 + side * 16 * ConveyorMotion.cornerOffset(stop);
            s.startZ = 16 * ConveyorMotion.cornerOffset(1 - stop) - 8;
            s.startYaw = Mth.wrapDegrees(BeltContact.bearing(entry, face.getOpposite(), stop, true, false) - s.turn);
        } else {
            s.startX = 8;
            s.startZ = 16 * (stop - 1);
            s.startYaw = 0;
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.active) return;
        int light = state.lightCoords;
        boolean receiver = state.receiver, detail = state.near;
        float value = Math.min(16, state.load);
        float y = CableFeed.pan(value);
        float gauge = 3.75F + value * .52F;
        float marker = 3.75F + state.goal * .52F;
        // The jaw catches the load while it waits for its next basket.
        float catchUp = state.count > 1 ? Math.max(0, 1 - 6 * state.placing) : 0;
        float caught = Math.max(catchUp, Math.max(0, 32 * state.placing - 31));
        float jaw = y - .36F + (state.blocked ? 1.51F : state.loaded && !receiver ? 1.51F * caught : 0);
        var eye = state.eye;
        poses.pushPose();
        poses.translate(.5F,.5F,.5F);
        poses.rotateDegrees(Axis.YP, state.turn);
        poses.scale(.0625F,.0625F,.0625F);
        poses.translate(-8,-8,-8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            final int edge = 0xffafbbb6, plate = 0xff647e89, dark = 0xff304753;
            final int brass = 0xffffd393, cu = 0xffc3794a, umber = 0xff854933;
            // Pressed steel weighing pan and its central pushrod
            LiquidMesh.solid(eye,p,m,light,3.1F,y-1.04F,3.11F,12.9F,y,12.88F,edge,plate,dark);
            LiquidMesh.solid(eye,p,m,light,6.84F,1.3F,6.38F,9.16F,y-1.04F,9.62F,plate,dark,dark);
            LiquidMesh.solid(eye,p,m,light,3.11F,y,12.38F,12.89F,y+1.24F,12.89F,brass,cu,umber);
            var lip = state.outlet;
            LiquidMesh.solid(eye,p,m,receiver ? lip.light(light) : light,4.19F,jaw-1.96F,2.23F,11.81F,jaw,3.02F,
                    receiver ? lip.top() : brass, receiver ? lip.side() : cu, receiver ? lip.shade() : umber);
            // One large head travels over both enamel scales. Smaller
            // movable stops on either side mark the same batch from afar.
            for (int i = 0; i < 2; i++) {
                float x = i == 0 ? .14F : 14.18F;
                LiquidMesh.solid(eye,p,m,light,x,3.12F,12.15F,x+1.68F,gauge,13.07F,edge,plate,dark);
                var needle = state.needle;
                LiquidMesh.solid(eye,p,m,needle.light(light),x,gauge,11.72F,x+1.68F,gauge+.78F,13.2F,
                        needle.top(),needle.side(),needle.shade());
                if (!receiver)
                    LiquidMesh.solid(eye,p,m,light,x,marker,13.09F,x+1.68F,marker+.72F,15.77F,brass,cu,umber);
                if (!detail) continue;
                float sx = 4.18F + 5.82F*i;
                for (int k = 0; k < 3; k++) {
                    float sy = 1.75F + (y-2.97F) * (k+.35F) / 3;
                    LiquidMesh.solid(eye,p,m,light,sx,sy,5.87F,sx+1.78F,sy+.43F,10.13F,brass,cu,umber);
                }
                LiquidMesh.solid(eye,p,m,light,sx+.51F,1.52F,7.04F,sx+1.27F,y-1.04F,8.96F,plate,dark,dark);
                LiquidMesh.solid(eye,p,m,light,x+.17F,2.65F,10.27F,x+1.51F,gauge+.33F,11.18F,brass,cu,umber);
            }
        });
        if (state.icon != null) {
            float t = state.placing;
            if (t == 1 || !receiver && state.count > 1) {
                poses.pushPose();
                poses.translate(8, y+.01F, CableFeed.PAN_Z);
                if (receiver) poses.rotateDegrees(Axis.YP, 180);
                CarriedPart.bed(state.icon, poses, out, light, CableFeed.TRAY, CableFeed.HEADROOM, state.upright);
                poses.popPose();
            }
            if (t < 1 && receiver) {
                // The tray can face any side, not necessarily the cable.
                // Keep the cargo under the correct opening until clear.
                float fold = 1 - CableFeed.sweep(t);
                float side = GondolaRig.LANE * fold;
                float x = state.lane == 2 ? side : state.lane == 4 ? -side : 0;
                float z = state.lane == 3 ? side : state.lane == 1 ? -side : 0;
                poses.translate(8+x, (16 + CableFeed.PLATFORM)*(1-t) + (y+.01F)*t, CableFeed.PAN_Z+z);
                poses.rotateDegrees(Axis.YP, 180);
                CarriedPart.bed(state.icon, poses, out, light, CableFeed.width(fold), CableFeed.HEADROOM, state.upright);
            } else if (t < 1) {
                // One new piece arrives. Only show a second silhouette if
                // the physical tray really has at least one older piece.
                float top = Mth.lerp(t, 16 * (ConveyorMotion.DECK + .008F), y+.01F) + 6*t*(1-t);
                poses.translate(Mth.lerp(t, state.startX, 8), top, Mth.lerp(t, state.startZ, CableFeed.PAN_Z));
                if (state.startYaw != 0) poses.rotateDegrees(Axis.YP, state.startYaw * (1-t));
                CarriedPart.bed(state.icon, poses, out, light, Mth.lerp(t, state.startWidth, CableFeed.TRAY),
                        Mth.lerp(t, state.startHeight, CableFeed.HEADROOM), state.upright);
            }
        }
        poses.popPose();
    }
}
