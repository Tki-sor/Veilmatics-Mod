package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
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
    private static final float TRACK = 3.625F;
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
        float mast, angle, drop, takeUp, slope, seat;
        int stationLight, cabinLight;
        int flag;
        boolean clearLine, active, cabin, freight, drive, amber;
        boolean detail, close, drawLead;
        double cx, cy, cz;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(RopewayStationEntity station) {
        var pos = station.getBlockPos();
        var here = new AABB(pos);
        var edge = station.span();
        if (edge == null) {
            var level = station.getLevel();
            return level == null ? here : here.expandTowards(0, RopeMastBlock.height(level, pos), 0);
        }
        var dir = station.face();
        int high = Math.max(edge.near(), edge.baseRise() + edge.far());
        return here.expandTowards(dir.getStepX() * edge.run(), high, dir.getStepZ() * edge.run())
                .expandTowards(0, Math.min(0, edge.baseRise()) - 1, 0);
    }

    @Override public void extractRenderState(RopewayStationEntity station, State s, float sub,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(station, s, sub, camera, overlay);
        s.item.clear();
        s.active = s.cabin = s.clearLine = s.drawLead = false;
        s.size = s.drop = s.angle = s.arm = s.takeUp = 0;
        var level = station.getLevel();
        if (level == null) return;
        var pos = station.getBlockPos();
        var dir = station.face();
        var head = pos.above(RopeMastBlock.height(level, pos));
        s.mast = (head.getY() - pos.getY()) * 16;
        s.yaw = -dir.toYRot();
        s.stationLight = LightCoordsUtil.getLightCoords(level, head);
        s.ceiling = WorkshopCutaway.ceiling() == Integer.MAX_VALUE
                ? 10000 : (WorkshopCutaway.ceiling() - pos.getY() + 1) * 16;
        s.active = s.ceiling > s.mast;
        s.close = camera.distanceToSqr(Vec3.atCenterOf(head)) < 21 * 21;
        s.drive = station.drive();
        s.span = station.span();
        s.flag = switch (station.state()) {
            case OPEN, EMPTY -> 0xFF587483;
            case MOVING -> 0xFF61E2C5;
            case READY, ARRIVED -> 0xFF86C2B5;
            case POWER, BRAKED -> 0xFFFFBD60;
            default -> 0xFFD55837;
        };
        if (s.span == null) return;
        var end = pos.relative(dir, s.span.run()).above(s.span.baseRise());
        if (!level.hasChunkAt(end) || !(level.getBlockEntity(end) instanceof RopewayStationEntity other)
                || !station.pairedWith(other) || s.mast != 16 * s.span.near()
                || RopeMastBlock.height(level, end) != s.span.far()) return;
        s.clearLine = s.drive;
        s.drawLead = true;
        long now = level.getGameTime();
        double stroke = station.location(now, sub);
        double distance = s.span.distance(stroke);
        double y = s.span.height(distance);
        double drop = s.span.drop(stroke);
        s.z = (float) distance * 16;
        s.y = (float) y * 16;
        s.drop = (float) drop * 16;
        s.angle = (float) station.swing(now, sub);
        s.x = station.otherLane() ? -TRACK : TRACK;
        s.amber = station.otherLane() != s.drive;
        // Each station has both drums. After exchange the same two sheaves
        // reverse without snapping their spokes back to the start of a trip.
        double running = station.otherLane() ? s.span.run() - distance : distance;
        s.arm = (float) Math.toDegrees(16 * running / 2.16) % 360;
        s.takeUp = (float) Math.sin(Math.PI * running / s.span.run()) * .38F;
        var at = pos.relative(dir, (int) Math.round(distance)).above((int) Math.floor(y - drop - .3));
        if (s.y - s.drop + .72F >= s.ceiling || !level.hasChunkAt(at)) return;
        s.cabin = true;
        s.cabinLight = LightCoordsUtil.getLightCoords(level, at);
        var payload = station.cargo();
        s.freight = !payload.isEmpty();
        s.detail = camera.distanceToSqr(Vec3.atCenterOf(at)) < 34 * 34;
        if (!s.freight || !s.detail) return;
        models.updateForTopItem(s.item, payload.copyWithCount(1), ItemDisplayContext.FIXED, level, null, 0);
        if (s.item.isEmpty()) return;
        var box = s.item.getModelBoundingBox();
        // Tip flat ingot sprites back into the cradle so that a top-down
        // player does not see a zero-width line. Keep all gear inside the rim.
        double w = box.maxX - box.minX, h = box.maxY - box.minY, d = box.maxZ - box.minZ;
        s.slope = d < .45 * Math.max(w, h) ? -33 : -9;
        double sn = Math.abs(Math.sin(Math.toRadians(s.slope)));
        double cs = Math.cos(Math.toRadians(s.slope));
        double height = cs * h + sn * d;
        double extent = Math.max(w, Math.max(height, cs * d + sn * h));
        if (!Double.isFinite(extent) || extent <= .001) return;
        s.size = (float) (4.45 / extent);
        s.cy = (box.minY + box.maxY) * -.5;
        s.cx = (box.minX + box.maxX) * -.5;
        s.cz = (box.minZ + box.maxZ) * -.5;
        s.seat = (float) (height * s.size * .5 - 9.96);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.active && !s.clearLine && !s.cabin) return;
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        if (s.active) {
            poses.pushPose();
            poses.translate(0, s.mast, 0);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> crown(s,p,mesh));
            for (int side = -1; side <= 1; side += 2) {
                poses.pushPose();
                poses.translate(side * TRACK, 11.34F, -5.57F + s.takeUp);
                poses.rotateDegrees(Axis.XP, side * s.arm);
                out.submitCustomGeometry(poses, metal, (p, mesh) -> HaulWheel.draw(p,mesh,s.stationLight,s.close));
                poses.popPose();
            }
            poses.popPose();
        }
        if (s.clearLine) out.submitCustomGeometry(poses, metal, (p, mesh) -> wires(s, p, mesh));
        if (s.cabin) {
            poses.translate(s.x, s.y - s.drop, s.z);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> grip(s,p,mesh));
            poses.rotateDegrees(Axis.XP, s.angle);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> cage(s,p,mesh));
            if (s.size > 0) {
                poses.translate(0, s.seat, 0);
                poses.rotateDegrees(Axis.XP, s.slope);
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

    /// The two brass slippers ride in a common slot on the top joint.
    /// Its travel is only 0.38 pixels, so the wheel never enters the cage.
    private static void crown(State s, PoseStack.Pose p, VertexConsumer v) {
        int light = s.stationLight;
        int key = s.drive ? 0xFFB97843 : 0xFF3C998F;
        int pilot = s.span != null ? LightCoordsUtil.lightCoordsWithEmission(light, 9) : light;
        bar(p,v,light,-.61F,10.62F,-7.15F,.61F,14.8F,-5.1F,0xFF7B9CA6,0xFF354863);
        float z = -5.57F + s.takeUp;
        bar(p,v,light,-7,10.99F,z-.33F,7,11.69F,z+.33F,0xFFBAC5B9,0xFF536675);
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * TRACK;
            float a = sign * 5.54F;
            bar(p,v,light,a-1,10.04F,-7.4F,a+1,10.52F,-3.6F,0xFF79909C,0xFF344961);
            bar(p,v,light,a-.76F,10.52F,z-.89F,a+.76F,12.12F,z+.89F,0xFFEDBC79,0xFF8A573E);
            if (s.drawLead) wire(p,v,light,x,z,13.5F,0,13.5F);
            if (s.close) {
                bar(p,v,light,a-.47F,10.94F,z+.89F,a+.47F,11.63F,-2.93F,0xFFAEBCBA,0xFF6A7474);
                bar(p,v,light,a-.69F,10.73F,-3.53F,a+.69F,11.93F,-2.1F,0xFF637B8F,0xFF2B4257);
                bar(p,v,light,a-.72F,10.11F,-3.02F,a+.72F,10.81F,-2.29F,0xFF8B9E9B,0xFF45566D);
            }
            int colour = sign < 0 ? key : s.flag;
            bar(p,v,pilot,x-1.37F,14.96F,7.09F,x+1.37F,15.81F,7.24F,colour,colour);
        }
        bar(p,v,pilot,-1.13F,14.97F,7.745F,1.13F,15.71F,7.86F,s.flag,s.flag);
    }

    /// The grip remains on the haul wire while the winch lowers the sling.
    /// Cutaway planes may remove the machine room, but not the lower cage.
    private static void grip(State s, PoseStack.Pose p, VertexConsumer v) {
        int light = s.cabinLight;
        float available = s.ceiling - s.y + s.drop;
        if (s.drop > .16F) {
            float stop = Math.min(s.drop, available - .1F);
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = sign * .63F;
                bar(p,v,light,x-.12F,.05F,-.13F,x+.12F,stop,.13F,0xFFC9DAD4,0xFF778F9A);
            }
        }
        if (available > s.drop + .85F)
            bar(p,v,light,-.98F,s.drop-.48F,-1.33F,.98F,s.drop+.8F,1.33F,0xFFBBC8C4,0xFF415D70);
        bar(p,v,light,-.91F,-1.13F,-.91F,.91F,.31F,.91F,0xFFFAD58C,0xFF956437);
    }

    private static void cage(State s, PoseStack.Pose p, VertexConsumer v) {
        int light = s.cabinLight;
        int upper = s.amber ? 0xFFFFDB8A : 0xFFB0EAD5;
        int side = s.amber ? 0xFFC77939 : 0xFF338E8D;
        bar(p,v,light,-.38F,-2.5F,-.38F,.38F,-1.13F,.38F,0xFF8F9C9D,0xFF446170);
        bar(p,v,light,-2.96F,-3.34F,-.44F,2.96F,-2.5F,.44F,upper,side);
        bar(p,v,light,-2.98F,-11,-2.98F,2.98F,-10,2.98F,0xFF81969D,0xFF344B63);
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * 2.62F, z = sign * 2.67F;
            bar(p,v,light,x-.35F,-4.28F,-.37F,x+.35F,-3.34F,.37F,0xFF91ABA9,0xFF526576);
            bar(p,v,light,-2.93F,-10,z-.31F,2.93F,-8.83F,z+.31F,upper,side);
            if (s.detail) {
                for (int end = -1; end <= 1; end += 2) brace(p,v,light,x,end);
                bar(p,v,light,x-.36F,-9.72F,-2.335F,x+.36F,-8.91F,2.335F,0xFFABBFBB,0xFF536674);
                bar(p,v,light,x-.325F,-4.32F,-.5F,x+.325F,-3.45F,.5F,0xFFFFDA8E,0xFFB9703D);
                bar(p,v,light,-1.12F,-10.8F,z-.25F,1.12F,-9.8F,z+.25F,0xFFFDE4A2,0xFF596673);
            } else {
                bar(p,v,light,x-.28F,-9.99F,-.32F,x+.28F,-4.28F,.32F,0xFF99B2B3,0xFF506578);
            }
        }
        if (s.freight && s.size == 0)
            bar(p,v,light,-2.15F,-10,-2.11F,2.15F,-5.57F,2.11F,0xFFF7DDA4,0xFF937444);
    }

    /// Angled struts afford an unobstructed 4.45px window for the item.
    private static void brace(PoseStack.Pose p, VertexConsumer v, int light, float x, int end) {
        final float slope = end * (2.1F / (9.08F - 4.14F));
        final float normal = .92F;
        for (int face = 2; face < 6; face++) {
            var q = LiquidMesh.FACES[face];
            for (int k = 0; k < 4; k++) {
                int corner = q[k];
                boolean high = (corner & 2) != 0;
                float z = end * (high ? .14F : 2.24F) + ((corner & 4) == 0 ? -.235F : .235F);
                v.addVertex(p,x + ((corner & 1) == 0 ? -.24F : .24F),high ? -4.14F : -9.08F,z)
                        .setColor(face == 2 || face == 4 ? 0xFF485F73 : 0xFF97AFAE)
                        .setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(p,q[4],q[6]*normal*slope,q[6]*normal);
            }
        }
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
            wire(pose, mesh, s.stationLight, -TRACK, z0, y0, z1, y1);
            wire(pose, mesh, s.stationLight, TRACK, z0, y0, z1, y1);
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
            int rgb = face == 0 ? 0xFF243449 : face == 1 ? 0xFFC6D2CA : 0xFF5B6A7D;
            float ny = quad[5] * normal;
            for (int i = 0; i < 4; i++) {
                int v = quad[i];
                float y = ((v & 4) == 0 ? y0 : y1) + ((v & 2) == 0 ? -.335F : .335F);
                mesh.addVertex(pose, x + ((v & 1) == 0 ? -.315F : .315F), y, (v & 4) == 0 ? z0 : z1)
                        .setColor(rgb).setUv(LiquidMesh.WHITE, LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, quad[4], ny, -slope * ny);
            }
        }
    }
}
