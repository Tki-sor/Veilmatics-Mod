package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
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

/// One basket per real inventory. Only the drive emits the two continuous ropes.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RopewayStationRenderer implements BlockEntityRenderer<RopewayStationEntity, RopewayStationRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROPEWAY_STATION_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<RopewayStationEntity, State>) RopewayStationRenderer::new);
    }

    private RopewayStationRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        RopeSpan span;
        float yaw, x, y, z, size, arm, ceiling;
        int stationLight, cabinLight;
        int flag;
        boolean clearLine, active, cabin, freight, drive, amber;
        boolean detail;
        double cx, cy, cz;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(RopewayStationEntity station) {
        var here = new AABB(station.getBlockPos());
        var edge = station.span();
        if (edge == null) return here;
        var dir = station.face();
        return here.expandTowards(dir.getStepX() * edge.run(), edge.rise(), dir.getStepZ() * edge.run())
                .expandTowards(0, -1, 0);
    }

    @Override public void extractRenderState(RopewayStationEntity station, State s, float sub,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(station, s, sub, camera, overlay);
        s.item.clear();
        s.active = s.cabin = s.clearLine = false;
        s.size = 0;
        var level = station.getLevel();
        if (level == null) return;
        var pos = station.getBlockPos();
        var dir = station.face();
        s.yaw = -dir.toYRot();
        s.stationLight = s.lightCoords;
        s.ceiling = WorkshopCutaway.ceiling() == Integer.MAX_VALUE
                ? 10000 : (WorkshopCutaway.ceiling() - pos.getY() + 1) * 16;
        s.active = s.ceiling > 0;
        s.drive = station.drive();
        s.span = station.span();
        s.arm = 0;
        s.flag = switch (station.state()) {
            case OPEN, EMPTY -> 0xFF587483;
            case MOVING -> 0xFF61E2C5;
            case READY, ARRIVED -> 0xFF86C2B5;
            case POWER, BRAKED -> 0xFFFFBD60;
            default -> 0xFFD55837;
        };
        if (s.span == null) return;
        var end = pos.relative(dir, s.span.run()).above(s.span.rise());
        if (!level.hasChunkAt(end) || !(level.getBlockEntity(end) instanceof RopewayStationEntity other)
                || other.face() != dir.getOpposite() || other.span() == null
                || other.span().run() != s.span.run() || other.span().rise() != -s.span.rise()) return;
        s.clearLine = s.drive;
        double distance = s.span.distance(station.location(level.getGameTime(), sub));
        double y = s.span.height(distance);
        s.z = (float) distance * 16;
        s.y = (float) y * 16;
        s.x = station.otherLane() ? -3.625f : 3.625f;
        s.amber = station.otherLane() != s.drive;
        s.arm = (float) (distance * 180) * (s.amber ? 1 : -1);
        var at = pos.relative(dir, (int)Math.round(distance)).above((int)Math.floor(y - .3));
        if (s.y + .72F >= s.ceiling || !level.hasChunkAt(at)) return;
        s.cabin = true;
        s.cabinLight = LightCoordsUtil.getLightCoords(level, at);
        var payload = station.cargo();
        s.freight = !payload.isEmpty();
        double d2 = camera.distanceToSqr(Vec3.atCenterOf(at));
        s.detail = d2 < 28 * 28;
        if (!s.freight || !s.detail) return;
        models.updateForTopItem(s.item, payload.copyWithCount(1), ItemDisplayContext.FIXED, level, null, 0);
        if (s.item.isEmpty()) return;
        var box = s.item.getModelBoundingBox();
        double extent = Math.max(box.maxX - box.minX, Math.max(box.maxY - box.minY, box.maxZ - box.minZ));
        if (!Double.isFinite(extent) || extent <= .001) return;
        s.size = (float) (4.25 / extent);
        s.cx = -(box.minX + box.maxX) * .5;
        s.cy = -box.minY;
        s.cz = -(box.minZ + box.maxZ) * .5;
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.active && !s.clearLine && !s.cabin) return;
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        if (s.active) {
            out.submitCustomGeometry(poses, metal, (p, mesh) -> {
                // Driver / follower key is bronze or green, status flag independent.
                int key = s.drive ? 0xFFCA7D40 : 0xFF50A899;
                bar(p, mesh, s.stationLight, -1.25F, 14.6F, 7, 1.25F, 15.7F, 7.12F, s.flag, s.flag);
                bar(p, mesh, s.stationLight, -4.7F, 14.8F, 6, -2.3F, 15.8F, 6.15F, key, 0xFF485466);
                bar(p, mesh, s.stationLight, 2.3F, 14.8F, 6, 4.7F, 15.8F, 6.15F, s.flag, s.flag);
            });
            if (s.span != null) {
                // Two drums counterrotate. The brake holds the spoke at its paid angle.
                for (int side = -1; side <= 1; side += 2) {
                    poses.pushPose();
                    poses.translate(side * 3.625F, 12.8F, -2.3F);
                    poses.rotateDegrees(Axis.XP, side * s.arm);
                    out.submitCustomGeometry(poses, metal, (p, mesh) -> spool(p, mesh, s.stationLight));
                    poses.popPose();
                }
            }
        }
        if (s.clearLine) out.submitCustomGeometry(poses, metal, (p, mesh) -> wires(s, p, mesh));
        if (s.cabin) {
            poses.translate(s.x, s.y, s.z);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> cage(s, p, mesh));
            if (s.size > 0) {
                poses.translate(0, -9.96F, 0);
                poses.scale(s.size, s.size, s.size);
                poses.translate(s.cx, s.cy, s.cz);
                s.item.submit(poses, out, s.cabinLight, OverlayTexture.NO_OVERLAY, 0);
            }
        }
        poses.popPose();
    }

    private static void bar(PoseStack.Pose p, VertexConsumer mesh, int light,
                            float x, float y, float z, float X, float Y, float Z, int cap, int face) {
        LiquidMesh.volume(p, mesh, light, x, y, z, X, Y, Z, cap, face, 0xFF263045);
    }

    private static void spool(PoseStack.Pose p, VertexConsumer v, int light) {
        bar(p,v,light,-2,-.7F,-.7F,2,.7F,.7F,0xFF96AAB0,0xFF36435A);
        for (float x = -1.8F; x < 2; x += 3) {
            bar(p,v,light,x,-1.25F,-.65F,x+.5F,1.25F,.65F,0xFFF8CC86,0xFFAD5B34);
            bar(p,v,light,x,-.65F,-1.25F,x+.5F,.65F,1.25F,0xFFCF8749,0xFF924B2A);
        }
    }

    private static void cage(State s, PoseStack.Pose p, VertexConsumer v) {
        int light = s.cabinLight;
        int upper = s.amber ? 0xFFFACD79 : 0xFF9BDFCA;
        int side = s.amber ? 0xFFB66A35 : 0xFF318984;
        bar(p,v,light,-.95F,-1.2F,-1.6F,.95F,.72F,1.6F,0xFFB1C5C6,0xFF455568);
        bar(p,v,light,-2.85F,-3.35F,-.42F,2.85F,-2.55F,.42F,upper,side);
        bar(p,v,light,-.46F,-2.55F,-.45F,.46F,-1.2F,.45F,0xFF879DA8,0xFF364053);
        bar(p,v,light,-2.96F,-11,-2.96F,2.96F,-10,2.96F,0xFF779399,0xFF39485D);
        for (int direction = -1; direction <= 1; direction += 2) {
            float x = direction * 2.62F, z = direction * 2.625F;
            bar(p,v,light,x-.27F,-10,-.37F,x+.27F,-3.3F,.37F,0xFF8AA4AC,0xFF33495B);
            bar(p,v,light,-2.92F,-10,z-.32F,2.92F,-8.55F,z+.32F,upper,side);
            if (!s.detail) continue;
            bar(p,v,light,x-.35F,-9.35F,-2.34F,x+.35F,-8.6F,2.34F,upper,side);
            bar(p,v,light,x-.38F,-4.6F,-.5F,x+.38F,-3.36F,.5F,0xFFDECC95,0xFF976139);
        }
        if (s.freight && s.size == 0) bar(p,v,light,-1.9F,-10,-2,1.9F,-5.85F,2,0xFFC4B785,0xFF756846);
    }

    private static void wires(State s, PoseStack.Pose pose, VertexConsumer mesh) {
        RopeSpan span = s.span;
        int n = 7 + span.run() / 3;
        double previous = 0;
        for (int i = 0; i <= n + 1; i++) {
            double d = i > n ? span.run() : RopeSpan.LEAD + i * (span.run() - 2 * RopeSpan.LEAD) / n;
            float z0 = (float) previous * 16;
            float z1 = (float) d * 16;
            float y0 = (float) span.height(previous) * 16;
            float y1 = (float) span.height(d) * 16;
            previous = d;
            if (y0 > s.ceiling && y1 > s.ceiling) continue;
            if (y0 > s.ceiling || y1 > s.ceiling) {
                float cut = z0 + (z1 - z0) * ((s.ceiling - y0) / (y1 - y0));
                if (y0 > s.ceiling) { z0 = cut; y0 = s.ceiling; }
                else { z1 = cut; y1 = s.ceiling; }
            }
            wire(pose, mesh, s.stationLight, -3.625F, z0, y0, z1, y1);
            wire(pose, mesh, s.stationLight, 3.625F, z0, y0, z1, y1);
        }
    }

    /// Equal end sections share four vertices exactly, with no caps or little
    /// copper bands per block. Dark seats and a narrow upper glint read at dusk.
    private static void wire(PoseStack.Pose pose, VertexConsumer mesh, int light,
                             float x, float z0, float y0, float z1, float y1) {
        float slope = (y1 - y0) / Math.max(.001F, z1 - z0);
        float normal = (float) (1 / Math.sqrt(1 + slope * slope));
        for (int face = 0; face < 4; face++) {
            var quad = LiquidMesh.FACES[face];
            int rgb = face == 0 ? 0xFF243449 : face == 1 ? 0xFFADBEB4 : 0xFF49566A;
            float ny = quad[5] * normal;
            for (int i = 0; i < 4; i++) {
                int v = quad[i];
                float y = ((v & 4) == 0 ? y0 : y1) + ((v & 2) == 0 ? -.28F : .28F);
                mesh.addVertex(pose, x + ((v & 1) == 0 ? -.235F : .235F), y, (v & 4) == 0 ? z0 : z1)
                        .setColor(rgb).setUv(LiquidMesh.WHITE, LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, quad[4], ny, -slope * ny);
            }
        }
    }
}
