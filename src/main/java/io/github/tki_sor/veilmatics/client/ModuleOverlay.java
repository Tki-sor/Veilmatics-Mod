package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Brass stubs are intentionally left for the player. Green couplings are
/// already compatible at this site. A red transverse blade marks a bad contact.
final class ModuleOverlay {
    private static final int MINT = 0x5af0cd, BLUE = 0x8ab9ec, OPEN = 0xffb553, FAULT = 0xff6d51;
    private static final Direction[] FACES = Direction.values();
    private static Report submitted;
    private static boolean visible;

    private ModuleOverlay() {}

    static void begin() {
        submitted = null;
        visible = false;
    }

    static void finish() {
        var m = ModulePlanner.current();
        if (m != null) m.shown = visible && m.review == submitted ? submitted : null;
    }

    static void draw(ModulePlanner m) {
        var receipt = m.receipt();
        if (receipt != null) {
            var span = receipt.span().turn(m.turns);
            frame(receipt.pin(),receipt.pin().offset(span.x(),span.y(),span.z()),MINT,false);
            return;
        }
        BlockPos p = m.anchor();
        if (p == null) return;
        if (m.source == null) {
            var a = m.origin == null ? p : m.origin;
            boolean okay = ModuleSpan.allowed((long)p.getX() - a.getX(), (long)p.getY() - a.getY(),
                    (long)p.getZ() - a.getZ());
            frame(a, p, okay ? MINT : FAULT, true);
            cursor(a, OPEN);
            if (m.origin != null) cursor(p, okay ? MINT : FAULT);
        } else {
            var span = m.source.span().turn(m.turns);
            var to = p.offset(span.x(), span.y(), span.z());
            boolean settled = m.review != null && !m.review.cells().isEmpty();
            var sheet = settled ? m.review : m.source;
            int color = !settled ? BLUE : sheet.issue() == ModuleIssue.CLEAR ? MINT : OPEN;
            frame(p, to, color, false);
            cursor(p, m.pinned != null ? OPEN : color);
            var frustum = net.minecraft.client.Minecraft.getInstance().gameRenderer.gameRenderState()
                    .levelRenderState.cameraRenderState.cullFrustum;
            Rotation turn = m.turn();
            if (settled) submitted = sheet;
            for (var ink : sheet.cells()) {
                var q = p.offset(ink.offset(sheet.span(), turn));
                if (frustum != null && !frustum.isVisible(new AABB(q).inflate(0.24))) continue;
                visible = true;
                ghost(q, ink, turn, settled, m.pinned != null);
            }
            var tip = m.highlight();
            if (tip != null && color == MINT) {
                for (var line : tip.stations())
                    mark(p.offset(sheet.cells().get(line.terminal()).offset(sheet.span(),turn)), MINT);
                mark(p.offset(sheet.cells().get(tip.first().limiting()).offset(sheet.span(),turn)), OPEN);
            }
        }
        if (m.problem != null) cursor(m.problem, FAULT);
    }

    private static void ghost(BlockPos pos, Ink cell, Rotation rotation, boolean settled, boolean pinned) {
        int hue = switch (cell.issue()) {
            case CLEAR -> !settled ? BLUE : pinned ? MINT : 0x6edef4;
            case RANGE, STOCK -> OPEN;
            default -> FAULT;
        };
        var state = settled ? cell.shape() : cell.shape().rotate(rotation);
        WorkshopOverlay.ghost(pos, state, hue, cell.issue() != ModuleIssue.CLEAR, false);
        if (settled && cell.issue() != ModuleIssue.CLEAR && cell.issue() != ModuleIssue.RANGE) {
            var middle = Vec3.atCenterOf(pos);
            Gizmos.line(middle.add(-.33, .52, -.33), middle.add(.33, .52, .33), 0xff000000 | hue, 3).setAlwaysOnTop();
            Gizmos.line(middle.add(-.33, .52, .33), middle.add(.33, .52, -.33), 0xff000000 | hue, 3).setAlwaysOnTop();
        }
        int mask = cell.pending() | cell.joined() | cell.conflict();
        if (mask == 0) return;
        Vec3 mid = Vec3.atCenterOf(pos);
        for (Direction d : FACES) {
            int bit = 1 << d.ordinal();
            if ((mask & bit) == 0) continue;
            var side = settled ? d : rotation.rotate(d);
            boolean connected = (cell.joined() & bit) != 0;
            int ink = (cell.conflict() & bit) != 0 ? FAULT : connected ? MINT : OPEN;
            Vec3 end = mid.relative(side, connected ? .89 : .7);
            Gizmos.line(mid.relative(side, .29), end, 0xd409111c, 6f).setAlwaysOnTop();
            Gizmos.line(mid.relative(side, .29), end, 0xff000000 | ink, 3f).setAlwaysOnTop();
            var cap = GizmoStyle.strokeAndFill(0xff000000 | ink, 1.9f,
                    connected || ink == FAULT ? 0x92000000 | ink : 0);
            Gizmos.rect(end.subtract(.122,.122,.122), end.add(.122,.122,.122), side, cap).setAlwaysOnTop();
        }
    }

    /// Two plumb bobs, never a straight "pipe" suggesting a wiring path.
    private static void mark(BlockPos p, int hue) {
        var a = Vec3.atBottomCenterOf(p).add(0,1.13,0);
        int ink = 0xff000000 | hue;
        Gizmos.cuboid(new AABB(p).inflate(.025), GizmoStyle.strokeAndFill(
                ink, 2.6f, 0x22000000 | hue)).setAlwaysOnTop();
        Gizmos.line(a, a.add(0,.72,0), 0xe1081218, 6f).setAlwaysOnTop();
        Gizmos.line(a, a.add(0,.72,0), ink, 3f).setAlwaysOnTop();
        Gizmos.cuboid(new AABB(a, a).move(0,.78,0).inflate(.137), GizmoStyle.strokeAndFill(
                ink, 2f, 0xdb000000 | hue)).setAlwaysOnTop();
    }

    private static void cursor(BlockPos p, int color) {
        var a = Vec3.atBottomCenterOf(p).add(0,.045,0);
        Gizmos.cuboid(new AABB(a, a).inflate(.45,.045,.45), GizmoStyle.strokeAndFill(
                0xff000000 | color, 2.5f, 0x5f000000 | color)).setAlwaysOnTop();
    }

    private static void frame(BlockPos start, BlockPos end, int ink, boolean selecting) {
        var zone = new AABB(start).minmax(new AABB(end)).inflate(.013);
        Gizmos.cuboid(zone, GizmoStyle.strokeAndFill(0xb9000000 | ink, 1.3f, selecting ? 0x0d000000 | ink : 0))
                .setAlwaysOnTop();
        for (int i = 0; i < 4; i++) {
            double x = (i & 1) == 0 ? zone.minX : zone.maxX;
            double z = (i & 2) == 0 ? zone.minZ : zone.maxZ;
            var q = new Vec3(x, zone.minY, z);
            Gizmos.line(q, q.add(x == zone.minX ? .43 : -.43, 0, 0), 0xff000000 | ink, 3).setAlwaysOnTop();
            Gizmos.line(q, q.add(0, 0, z == zone.minZ ? .43 : -.43), 0xff000000 | ink, 3).setAlwaysOnTop();
            Gizmos.line(q, q.add(0, .43, 0), 0xff000000 | ink, 3).setAlwaysOnTop();
        }
    }
}
