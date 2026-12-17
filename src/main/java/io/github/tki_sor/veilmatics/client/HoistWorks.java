package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.HoistFrameBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.PlantShape;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// Only the cable, skip and thin films move. The gantry, pulleys and troughs
/// are part of the terrain mesh, including the exposed end of each branch.
final class HoistWorks {
    private HoistWorks() {}

    // The owner's shape changes identity when any participating arm or chunk changes.
    // Bits refer to its immutable position order, never to a second copy of the world.
    private static final IdentityHashMap<PlantShape.View, Long> HANGERS = new IdentityHashMap<>();

    private static long weights(Level world, PlantShape.View tower) {
        var known = HANGERS.get(tower);
        if (known != null) return known;
        long mask = 0;
        for (int i = 0; i < tower.parts().size(); i++) {
            var state = PowerCableBlock.loaded(world, tower.parts().get(i));
            if (state == null) return 0;
            if (state.getBlock() instanceof HoistFrameBlock.Balance) mask |= 1L << i;
        }
        if (HANGERS.size() >= 256) HANGERS.clear();
        HANGERS.put(tower, mask);
        return mask;
    }

    static void sample(ProcessBuffer drive, VesselRenderer.State s, Level world, boolean close) {
        s.recipe = drive.recipe();
        s.towerLinks = 0;
        s.beds = List.of();
        s.hoistWeights = 0;
        var profile = HydroHoistBlock.profile(s.recipe);
        if (profile == null) return;
        var top = s.blockPos.above(profile.tiers());
        if (top.getY() > WorkshopCutaway.ceiling()) return;
        var crown = PowerCableBlock.loaded(world, top);
        if (crown == null || !(crown.getBlock() instanceof HoistFrameBlock)
                || !crown.getValue(HoistFrameBlock.END)) return;
        s.towerLinks = profile.tiers();
        s.crownLight = LightCoordsUtil.getLightCoords(world, top);
        s.ejecting = s.active && (s.recipe & HydroHoistBlock.LANDED) != 0;
        float work = s.ejecting ? profile.joules() : drive.joules();
        if (s.active && !WorkshopMotion.reduced())
            work -= HydroHoistBlock.drawn(s.recipe) * (1f - s.time / PowerWindow.TICKS);
        s.phase = Math.clamp(work / profile.joules(), 0f, 1f);
        if (profile.weights() == 0 && (!close || profile.trays() == 0
                || !(s.active || s.phase > 0 && drive.waterMb() > 0))) return;
        var tower = HoistFrameBlock.RIG.read(world, s.blockPos);
        if (!tower.active() || tower.parts().size() != profile.tiers() + profile.trays() + profile.weights()) return;
        if (profile.weights() != 0) {
            s.hoistWeights = weights(world, tower);
            if (Long.bitCount(s.hoistWeights) != profile.weights()) {
                s.hoistWeights = 0;
                return;
            }
        }
        s.beds = tower.parts();
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5, camera.pos.y - s.blockPos.getY() - .5,
                camera.pos.z - s.blockPos.getZ() - .5, s.facing.getStepX(), s.facing.getStepZ());
        boolean near = range < 28 * 28;
        boolean moving = s.active && !WorkshopMotion.reduced();
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        if (s.towerLinks > 0) {
            var station = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                    camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5, 0, -1);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
                lift(s, station, pose, sink, near);
                if (s.hoistWeights != 0) pendants(s, station, pose, sink, near);
                if (near && !s.beds.isEmpty() && (s.active || s.phase > 0)) flumes(s, pose, sink, moving);
            });
        }
        poses.translate(8, 0, 8);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            int light = s.lightCoords;
            solid(eye, pose, sink, light, 5.2f, 8.65f, 1.05f, 10.8f, 9.78f, 1.21f, s.pilot);
            if (s.mode == ProcessBuffer.JAMMED) {
                var port = Port.blocked(s.outlets);
                float x = switch (port) { case LEFT -> .4f; case RIGHT -> 15.6f; default -> 8; };
                float z = switch (port) { case FRONT -> .4f; case REAR -> 15.6f; default -> 8; };
                solid(eye, pose, sink, light, x - .45f, 13.8f, z - .45f, x + .45f, 15.8f, z + .45f, s.pilot);
            }
            if (near && moving && s.ejecting && Port.product(s.outlets) == Port.FRONT) {
                float z = .6f - 2.3f * s.time / PowerWindow.TICKS;
                solid(eye, pose, sink, light, 6.3f, 4.4f, z, 9.7f, 6.6f, z + 1.7f, metal(s), 0xff955b42, 0xff57423d);
            }
        });
        poses.popPose();
    }

    private static int metal(VesselRenderer.State s) {
        return HydroHoistBlock.source(s.recipe) == HydroHoistBlock.COPPER ? 0xffe89356 : 0xffebc9aa;
    }

    static float travel(float phase) {
        return CellMotion.eased(phase, .12f, .73f) - CellMotion.eased(phase, .84f, .995f);
    }

    static float charge(float phase) {
        return CellMotion.eased(phase, .06f, .17f) - CellMotion.eased(phase, .76f, .83f);
    }

    private static void lift(VesselRenderer.State s, SolidView eye, PoseStack.Pose pose, VertexConsumer sink, boolean near) {
        float p = s.phase;
        float drum = 16 + 16 * s.towerLinks - 3.5f;
        float travel = travel(p);
        float y = 16.2f + travel * (drum - 23.5f);
        int light = travel > .6f ? s.crownLight : s.lightCoords;
        solid(eye, pose, sink, light, 7.65f, y + 3.5f, 7.65f, 8.35f, drum, 8.35f,
                0xffa37850, 0xff785135, 0xff3e3229);
        solid(eye, pose, sink, light, 4.4f, y, 4.4f, 11.6f, y + 3.1f, 11.6f,
                0xff385763, 0xff436170, 0xff1b323d);
        solid(eye, pose, sink, light, 4.05f, y + 3.1f, 4.05f, 11.95f, y + 3.9f, 11.95f,
                0xffedab66, 0xffc17b44, 0xff66412d);
        if (s.active || p > 0) {
            float load = charge(p);
            if (load > 0) solid(eye, pose, sink, light, 5, y + 3.9f, 5, 11, y + 3.9f + load * 1.7f, 11,
                    metal(s), 0xff9a6545, 0xff47332e);
        }
        solid(eye, pose, sink, s.crownLight, 1.35f, drum + 3.5f, 5.2f, 3.95f, drum + 3.95f, 10.8f, s.pilot);
        if (!near) return;
        solid(eye, pose, sink, light, 4.95f, y + .35f, 4, 6.15f, y + 3.1f, 4.45f,
                0xffcc9559, 0xff97603d, 0xff593c34);
        solid(eye, pose, sink, light, 9.85f, y + .35f, 4, 11.05f, y + 3.1f, 4.45f,
                0xffcc9559, 0xff97603d, 0xff593c34);
        solid(eye, pose, sink, light, 6.6f, y + 1, 4.1f, 9.4f, y + 1.9f, 4.41f, s.pilot);
    }

    private static void pendants(VesselRenderer.State s, SolidView eye, PoseStack.Pose pose, VertexConsumer sink, boolean near) {
        float y0 = 8 - 5.8f * travel(s.phase);
        for (long remaining = s.hoistWeights; remaining != 0; remaining &= remaining - 1) {
            var at = s.beds.get(Long.numberOfTrailingZeros(remaining));
            int x = (at.getX() - s.blockPos.getX()) * 16 + 8;
            int row = (at.getY() - s.blockPos.getY()) * 16;
            int z = (at.getZ() - s.blockPos.getZ()) * 16 + 8;
            float y = row + y0;
            int light = row >= 32 ? s.crownLight : s.lightCoords;
            solid(eye, pose, sink, light, x-3.8f, y, z-3.5f, x+3.8f, y+3.8f, z+3.5f,
                    0xff79939a, 0xff506c76, 0xff2d4952);
            if (!near) continue;
            solid(eye, pose, sink, light, x-.5f, y+3.8f, z-.5f, x+.5f, row+12, z+.5f,
                    0xffa37850, 0xff785135, 0xff3e3229);
            solid(eye, pose, sink, light, x-4, y+2.5f, z-3.7f, x+4, y+3.3f, z+3.7f,
                    0xffedab66, 0xffc17b44, 0xff66412d);
        }
    }

    private static void flumes(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink, boolean moving) {
        int color = s.active ? 0xff427d8c : 0xff315464;
        float phase = moving ? s.phase * 12 : 0;
        for (int i = 0; i < s.beds.size(); i++) {
            if ((s.hoistWeights & 1L << i) != 0) continue;
            BlockPos part = s.beds.get(i);
            int dx = part.getX() - s.blockPos.getX(), dz = part.getZ() - s.blockPos.getZ();
            if (dx == 0 && dz == 0) continue;
            float x = 16 * dx + 8, y = 16 * (part.getY() - s.blockPos.getY()) + 7.95f, z = 16 * dz + 8;
            float wx = dx == 0 ? 3.95f : 6.9f, wz = dz == 0 ? 3.95f : 6.9f;
            LiquidMesh.cap(pose, sink, s.crownLight, x - wx, y, z - wz, x + wx, z + wz, color);
            if (moving) {
                float pulse = 6.85f - (phase % 1) * 13.7f;
                float sx = dx == 0 ? 2.5f : .56f, sz = dz == 0 ? 2.5f : .56f;
                x += Math.signum(dx) * pulse;
                z += Math.signum(dz) * pulse;
                LiquidMesh.cap(pose, sink, s.crownLight, x - sx, y + .05f, z - sz, x + sx, z + sz, 0xff75abb5);
            }
        }
    }
}
