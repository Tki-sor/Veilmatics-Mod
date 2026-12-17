package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BlastSectionBlock;
import io.github.tki_sor.veilmatics.server.BlastStoveBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Moving parts belong to the hearth alone; none of the refractory courses
/// adds a ticking block entity. An open tap requires a confirmed delivery.
final class BlastWorks {
    private static final Identifier METAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/blast_lining.png");
    private static final KineticSkin IRON = cut(0, 8, 4, 12), COPPER = cut(4, 8, 8, 12);
    private static final KineticSkin SLAG = cut(8, 12, 12, 16), WATER = cut(12, 8, 16, 12);
    private static final KineticSkin GOLD = cut(8, 8, 12, 12), HONEY = cut(4, 12, 8, 16);
    private static final KineticSkin SEAL = cut(0, 12, 4, 16), EDGE = cut(12, 12, 16, 16);
    private static final int HOT = 0xf000f0;

    private BlastWorks() {}

    /// The hearth is the sole source of timing and work. Do not animate an old
    /// crown for the interval between changing its stack and the next paid beat.
    static void sample(VesselRenderer.State s, Level level, boolean sense) {
        s.coilCaps = 0;
        s.blastCourses = 0;
        s.stoveCaps = 0;
        int n = s.recipe & 7;
        if (n < 1 || n > HotBlast.MAX || s.blockPos.getY() + n > WorkshopCutaway.ceiling()) return;
        var top = s.blockPos.above(n);
        var state = level.getBlockState(top);
        if (!(state.getBlock() instanceof BlastSectionBlock) || !state.getValue(BlastSectionBlock.CROWN)
                || state.getValue(BlastSectionBlock.COURSE) != n) return;
        s.blastCourses = n;
        s.crownLight = LightCoordsUtil.getLightCoords(level, top);
        int fans = HotBlast.banks(s.recipe);
        if (sense) {
            // Only the top of a stack of jackets carries a flux window.
            // A stove directly overhead is a different fitting, not a riser.
            int slots = (1 << (4 * n)) - 1;
            for (int test = slots & ~fans; test != 0; test &= test - 1) {
                int bit = Integer.numberOfTrailingZeros(test);
                var dir = BlastStoveBlock.radial(bit);
                var shell = PowerCableBlock.loaded(level, s.blockPos.above(1 + bit / 4).relative(dir));
                if (shell != null && shell.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.INDUCTION_COIL.get())
                        && shell.getValue(BlastStoveBlock.FACING) == dir && shell.getValue(BlastStoveBlock.HEAD))
                    s.coilCaps |= 1 << bit;
            }
        }
        if (!s.active || fans == 0) return;
        for (int caps = fans & ~(fans >>> 4); caps != 0; caps &= caps - 1) {
            int bit = Integer.numberOfTrailingZeros(caps);
            var face = BlastStoveBlock.radial(bit);
            var bank = PowerCableBlock.loaded(level, s.blockPos.above(1 + bit / 4).relative(face));
            if (bank != null && bank.getBlock() instanceof BlastStoveBlock && bank.getValue(BlastStoveBlock.FACING) == face
                    && bank.getValue(BlastStoveBlock.HEAD)) s.stoveCaps |= 1 << bit;
        }
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 48 * 48) return;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        boolean front = eye.z() <= 5 && eye.y() >= 1;
        boolean close = range < 22 * 22;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        if (front) out.submitCustomGeometry(poses, RenderTypes.entitySolid(METAL), (pose, sink) ->
                pit(s, pose, sink, eye, close));
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            pilot(s, pose, sink, eye);
            if (s.blastCourses > 0) damper(s, pose, sink, eye, close);
            if (s.stoveCaps != 0) vents(s, pose, sink, eye, close);
            if (s.coilCaps != 0) windows(s, pose, sink, eye);
        });
        poses.popPose();
    }

    /// The lamp is inset into the copper return; it fills with the actual
    /// paid fraction, never with wall-clock time or the blower's stroke.
    private static void windows(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink, SolidView eye) {
        int facing = (s.facing.get2DDataValue() + 2) & 3;
        int light = LightCoordsUtil.lightCoordsWithEmission(s.crownLight, 8);
        float charge = WorkshopMotion.reduced() ? 1f : .12f + .88f * s.phase;
        for (int left = s.coilCaps; left != 0; left &= left - 1) {
            int bit = Integer.numberOfTrailingZeros(left);
            float y = (bit / 4 + 2) * 16 - .2f;
            if (eye.y() <= y) continue;
            var face = BlastStoveBlock.radial(bit - facing);
            boolean alongX = face.getAxis() == Direction.Axis.Z;
            float x = 8 + 15 * face.getStepX(), z = 8 + 15 * face.getStepZ();
            float dx = alongX ? 2.25f : 1.1f, dz = alongX ? 1.1f : 2.25f;
            LiquidMesh.cap(pose, sink, light, x - dx, y, z - dz,
                    alongX ? x - dx + 2 * dx * charge : x + dx,
                    alongX ? z + dz : z - dz + 2 * dz * charge, 0xff69d0c7);
        }
    }

    /// Stacked ducts share one intake. Each exposed cowl breathes against
    /// the actual delivery stroke, staggered on opposite sides of the column.
    private static void vents(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                              SolidView eye, boolean close) {
        int facing = (s.facing.get2DDataValue() + 2) & 3;
        int light = LightCoordsUtil.lightCoordsWithEmission(s.crownLight, 8);
        for (int caps = s.stoveCaps; caps != 0; caps &= caps - 1) {
            int bit = Integer.numberOfTrailingZeros(caps);
            float y = (bit / 4 + 2) * 16f;
            if (eye.y() <= y - .5f) continue;
            var face = BlastStoveBlock.radial(bit - facing);
            boolean vertical = face.getAxis() == Direction.Axis.X;
            float x = 8 + 15 * face.getStepX(), z = 8 + 15 * face.getStepZ();
            float dx = vertical ? 2.15f : 3.15f, dz = vertical ? 3.15f : 2.15f;
            LiquidMesh.cap(pose, sink, light, x - dx, y - .45f, z - dz, x + dx, z + dz,
                    s.ejecting ? 0xffffbe72 : 0xffc67942);
            if (!close) continue;
            float stroke = WorkshopMotion.reduced() ? .5f
                    : .5f + .5f * (float)Math.sin(s.time * Math.PI / PowerWindow.TICKS + (bit & 3) * 1.57f);
            float gate = .4f + 2.15f * stroke;
            for (int sign = -1; sign <= 1; sign += 2) {
                float x0 = x - dx, x1 = x + dx, z0 = z - dz, z1 = z + dz;
                if (vertical) {
                    if (sign < 0) z1 = z - gate; else z0 = z + gate;
                } else {
                    if (sign < 0) x1 = x - gate; else x0 = x + gate;
                }
                LiquidMesh.solid(eye, pose, sink, s.crownLight, x0, y - .42f, z0, x1, y - .12f, z1,
                        0xff54737a, 0xff314750, 0xff1d3038);
            }
        }
    }

    /// Keep draught between paid strokes. Only a stopped stack should look cold.
    private static float opening(VesselRenderer.State s, boolean close) {
        if (!s.active) return .18f;
        if (!close || WorkshopMotion.reduced()) return 1.96f;
        float stroke = (float) Math.sin(s.time * Math.PI / PowerWindow.TICKS);
        return 1.24f + (s.ejecting ? 1.58f : .94f) * stroke * stroke;
    }

    /// The blast damper is sunk into the top flange; neither leaf nor its
    /// guides protrude through a supply crate sitting directly on the crown.
    private static void damper(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                               SolidView eye, boolean close) {
        float y = (s.blastCourses + 1) * 16f;
        if (eye.y() <= y - 1.9f) return;
        int light = s.crownLight;
        float gap = opening(s, close);
        if (s.active) {
            int heat = LightCoordsUtil.lightCoordsWithEmission(light, 12);
            LiquidMesh.cap(pose, sink, heat, 5.08f, y - 1.68f, 4.32f, 10.92f, 11.68f,
                    close ? 0xffdd713b : 0xfff39b52);
            if (close) LiquidMesh.cap(pose, sink, heat, 7.12f, y - 1.65f, 5.15f, 8.88f, 10.85f,
                    s.ejecting ? 0xffffcb76 : 0xfff6b363);
        }
        // A widening split in two iron leaves is visible even without bloom.
        for (int side = -1; side <= 1; side += 2) {
            float x0 = side < 0 ? 4.06f : 8 + gap;
            float x1 = side < 0 ? 8 - gap : 11.94f;
            LiquidMesh.solid(eye, pose, sink, light, x0, y - 1.48f, 4.1f, x1, y - .56f, 11.9f,
                    0xff455e68, 0xff2c4049, 0xff1c3039);
            if (!close) continue;
            float toe = side < 0 ? x1 - .82f : x0;
            LiquidMesh.solid(eye, pose, sink, light, toe, y - .57f, 4.94f, toe + .82f, y - .27f, 11.06f,
                    0xffb7744c, 0xff774132, 0xff512f28);
        }
    }

    /// Both lights are physical fittings, not HUD markers. In particular a
    /// blocked tap stays on the actual outlet, even after it was rerouted.
    private static void pilot(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                              SolidView eye) {
        var side = CellEnvelope.port(s.facing, Direction.from3DDataValue(s.outlets & 7));
        var lens = s.pilot;
        if (side.y != 0) {
            float y = side.y > 0 ? 14.68f : 1.38f;
            LiquidMesh.solid(eye, pose, sink, s.lightCoords, 5.62f, y, -.04f, 10.38f, y + .92f, .05f, lens);
        } else {
            strip(eye, pose, sink, s.lightCoords, lens, side.x, side.z, 0, 14.65f, 15.55f);
        }
        if (s.blastCourses == 0 || side.y < 0 && s.mode == ProcessBuffer.JAMMED) return;
        float rim = s.blastCourses - 1;
        float y = (s.blastCourses + 1) * 16f;
        strip(eye, pose, sink, s.crownLight, lens, side.x, side.y == 0 ? side.z : -1,
                rim, y - 1.16f, y + .018f);
    }

    private static void strip(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light,
                              RunLight.Lens lens, int dx, int dz, float inset, float bottom, float top) {
        float outer = inset - .025f;
        float inner = inset + 1.27f;
        float x0 = dx < 0 ? outer : dx > 0 ? 16 - inner : 5.5f;
        float z0 = dz < 0 ? outer : dz > 0 ? 16 - inner : 5.5f;
        float x1 = dx < 0 ? inner : dx > 0 ? 16 - outer : 10.5f;
        float z1 = dz < 0 ? inner : dz > 0 ? 16 - outer : 10.5f;
        LiquidMesh.solid(eye, pose, sink, light, x0, bottom, z0, x1, top, z1, lens);
    }

    private static void pit(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                            SolidView eye, boolean close) {
        int light = s.lightCoords;
        int left = HotBlast.credit(s.recipe);
        if (left > 0)
            box(pose, sink, light, eye, 2.1f, 5, .54f, 3.5f, 5 + 6f * left / HotBlast.MAX_CREDIT, .98f, GOLD, COPPER);
        if (s.level > 0)
            box(pose, sink, light, eye, 12.5f, 5, .54f, 13.9f, 5 + 6f * s.level, .98f, WATER, WATER);

        float p = Math.clamp(s.time / PowerWindow.TICKS, 0f, 1f);
        float lift = s.ejecting ? 1.8f * (float) Math.sin(p * Math.PI) : 0;
        box(pose, sink, light, eye, 6.5f, 9.35f + lift, 1.8f, 9.5f, 11.5f + lift, 3.1f, EDGE, SEAL);
        if (s.active || s.phase > 0 && (s.recipe & HotBlast.METAL) != 0 && s.mode != ProcessBuffer.NO_STOCK) {
            int glow = s.active ? HOT : light;
            float band = s.ejecting ? 1 - p : s.phase;
            box(pose, sink, glow, eye, 5.13f, 6.15f, 4.7f, 10.87f, 7 + band * 3, 5.8f, GOLD, s.active ? HONEY : SLAG);
        }
        if (!s.ejecting) return;
        if (p < .62f) {
            float bottom = 5.04f + Math.max(0, 1 - p * 5) * 4.3f;
            box(pose, sink, HOT, eye, 7.36f, bottom, 2.2f, 8.64f, 9.6f + lift, 2.9f, GOLD, HONEY);
        }
        if (p > .14f && p < .96f) {
            float z = 2.14f - Math.max(0, p - .49f) * 4;
            float h = Math.min(1f, (p - .14f) * 3.4f);
            boolean sheet = (s.recipe & HotBlast.METAL) == HotBlast.STEEL;
            var casting = sheet ? EDGE : (s.recipe & HotBlast.COPPER) != 0 ? COPPER : IRON;
            box(pose, sink, p < .57f ? HOT : light, eye,
                    sheet ? 5.3f : 5.88f, 4.99f, z, sheet ? 10.7f : 10.12f, 4.99f + (sheet ? .47f : 1) * h, z + 1.75f,
                    p < .57f ? GOLD : casting, p < .57f ? HONEY : casting);
        }
        // Flecks stop inside the firebox. No particle entities or ambient loop.
        if (close && p > .18f && p < .75f) {
            float t = (p - .18f) / .57f;
            for (int i = 0; i < 3; i++) {
                float x = 8f + (i == 0 ? -1 : 1) * (1 + t * (i == 2 ? 1.55f : .95f));
                float y = 5.88f + (2.3f + .46f * i) * (float) Math.sin(t * Math.PI);
                box(pose, sink, HOT, eye, x, y, 1.52f, x + .21f, y + .24f, 1.76f, GOLD, HONEY);
            }
        }
    }
}
