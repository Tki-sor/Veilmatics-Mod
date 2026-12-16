package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.TransportBlock;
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

/// The ruler encloses floor space only during capture. Site feedback belongs
/// to the actual machines and their sockets, never to an enclosing box.
final class ModuleOverlay {
    private static final int MINT = 0x6be5d5, BLUE = 0x9bbdc9, OPEN = 0xf4b873, FAULT = 0xff6741;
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
        sheet(m);
        if (m.pivot() >= 0 && m.anchor() != null)
            target(m.anchor().offset(m.pivotOffset()));
        var peg = m.pegged();
        if (peg != null) locate(peg);
    }

    /// Draw the locator last. Its white corner brackets stay visible even
    /// when a roof, track or neighboring preview cell covers this position.
    private static void locate(BlockPos p) {
        var cap = Vec3.atBottomCenterOf(p).add(0,1.055,0);
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            var c = cap.add(.545*x,0,.545*z);
            bracket(c, c.add(-.28*x,0,0));
            bracket(c, c.add(0,0,-.28*z));
            bracket(c, c.add(0,-.31,0));
        }
        bracket(cap.add(0,.12,0), cap.add(0,.95,0));
        var head = cap.add(0,1.09,0);
        Gizmos.cuboid(new AABB(head,head).inflate(.14), GizmoStyle.strokeAndFill(
                0xff102236, 2.4f, 0xffc3eaff)).setAlwaysOnTop();
    }

    private static void bracket(Vec3 a, Vec3 b) {
        Gizmos.line(a,b,0xff0b1a26,6f).setAlwaysOnTop();
        Gizmos.line(a,b,0xffe0f5ff,3f).setAlwaysOnTop();
    }

    private static void sheet(ModulePlanner m) {
        BlockPos p = m.anchor();
        if (p == null) return;
        if (m.source == null) {
            var a = m.origin == null ? p : m.origin;
            boolean okay = ModuleSpan.allowed((long)p.getX() - a.getX(), (long)p.getY() - a.getY(),
                    (long)p.getZ() - a.getZ());
            if (m.origin == null) cursor(p, MINT);
            else frame(a, p, okay ? MINT : FAULT);
            if (m.problem != null) cross(m.problem);
        } else {
            boolean settled = m.review != null && !m.review.cells().isEmpty();
            var sheet = settled ? m.review : m.source;
            var frustum = net.minecraft.client.Minecraft.getInstance().gameRenderer.gameRenderState()
                    .levelRenderState.cameraRenderState.cullFrustum;
            Rotation turn = m.turn();
            if (settled) submitted = sheet;
            for (int i = 0; i < sheet.cells().size(); i++) {
                var ink = sheet.cells().get(i);
                var q = p.offset(ink.offset(sheet.span(), turn));
                if (frustum != null && !frustum.isVisible(new AABB(q).inflate(0.24))) continue;
                visible = true;
                // Site quotes deliberately omit the frozen port layout. Pair
                // by survey order and key, never by a changing world lookup.
                var stamp = i < m.source.cells().size() ? m.source.cells().get(i) : null;
                int outlets = stamp != null && stamp.key() == ink.key()
                        && stamp.shape().getBlock() == ink.shape().getBlock() && stamp.layout() != 0
                        ? stamp.outlets(turn) : WorkshopOverlay.SHOW_CASING;
                ghost(q, ink, turn, settled, m.pinned != null, outlets);
            }
            var tip = m.highlight();
            if (tip != null && settled && sheet.issue() == ModuleIssue.CLEAR) {
                for (var line : tip.stations())
                    mark(p.offset(sheet.cells().get(line.terminal()).offset(sheet.span(),turn)), MINT);
                mark(p.offset(sheet.cells().get(tip.first().limiting()).offset(sheet.span(),turn)), OPEN);
            }
        }
    }

    private static void ghost(BlockPos pos, Ink cell, Rotation rotation, boolean settled, boolean pinned, int outlets) {
        boolean conflict = settled && cell.issue() != ModuleIssue.CLEAR
                && cell.issue() != ModuleIssue.RANGE && cell.issue() != ModuleIssue.STOCK;
        int hue = conflict ? FAULT : cell.issue() == ModuleIssue.RANGE ? OPEN
                : !settled ? BLUE : pinned ? MINT : 0x6cd2d0;
        var state = settled ? cell.shape() : cell.shape().rotate(rotation);
        boolean belt = state.getBlock() instanceof TransportBlock.Belt;
        if (belt) BeltGhost.module(pos, state, hue, conflict);
        else WorkshopOverlay.ghost(pos, state, hue, conflict, false, outlets);
        if (conflict) cross(pos);
        int mask = cell.pending() | cell.joined() | cell.conflict();
        if (mask == 0) return;
        Vec3 mid = Vec3.atCenterOf(pos);
        for (Direction d : FACES) {
            int bit = 1 << d.ordinal();
            if ((mask & bit) == 0) continue;
            var side = settled ? d : rotation.rotate(d);
            var origin = mid;
            if (belt) {
                var grade = ConveyorGeometry.slope(state);
                var exit = TransportBlock.output(state);
                if (side == exit && grade == TransportBlock.Slope.UP
                        || side == exit.getOpposite() && grade == TransportBlock.Slope.DOWN)
                    origin = mid.add(0,1,0);
            }
            socket(origin, side, (cell.joined() & bit) != 0, (cell.conflict() & bit) != 0);
        }
    }

    /// A horizontal collar reads from any workshop yaw, even when the face
    /// behind it is exactly edge-on. The stem still points at the real port.
    private static void socket(Vec3 mid, Direction face, boolean live, boolean blocked) {
        int hue = blocked ? FAULT : live ? MINT : OPEN;
        var stem = mid.relative(face, .36);
        var end = mid.relative(face, live ? .82 : .74);
        Gizmos.line(stem, end.relative(face, -.15), 0xff000000 | hue, 3f).setAlwaysOnTop();
        var rim = GizmoStyle.strokeAndFill(0xff000000 | hue, 2.5f, live ? 0xed000000 | hue : 0);
        Gizmos.rect(end.add(0,0,-.19), end.add(-.19,0,0), end.add(0,0,.19), end.add(.19,0,0), rim)
                .setAlwaysOnTop();
    }

    private static void cross(BlockPos p) {
        var c = Vec3.atBottomCenterOf(p).add(0,1.035,0);
        for (int flip = -1; flip <= 1; flip += 2) {
            var a = c.add(-.35,0,-.35*flip);
            var b = c.add(.35,0,.35*flip);
            Gizmos.line(a,b,0xff401c17,7f).setAlwaysOnTop();
            Gizmos.line(a.add(0,.018,0),b.add(0,.018,0),0xff000000 | FAULT,4f).setAlwaysOnTop();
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

    /// A copper sight on the chosen part. Keep the socket and the fault
    /// marks readable through the middle of the sight.
    private static void target(BlockPos p) {
        var cap = Vec3.atBottomCenterOf(p).add(0,1.036,0);
        for (int d : new int[]{-1,1}) {
            for (int axis = 0; axis < 2; axis++) {
                var dir = axis == 0 ? new Vec3(d,0,0) : new Vec3(0,0,d);
                var a = cap.add(dir.scale(.20));
                var b = cap.add(dir.scale(.51));
                Gizmos.line(a,b,0xff231e18,6f).setAlwaysOnTop();
                Gizmos.line(a,b,0xffffbd68,3f).setAlwaysOnTop();
            }
        }
    }

    private static void cursor(BlockPos p, int color) {
        var a = Vec3.atBottomCenterOf(p).add(0,.045,0);
        Gizmos.cuboid(new AABB(a, a).inflate(.45,.045,.45), GizmoStyle.strokeAndFill(
                0xff000000 | color, 2.5f, 0x5f000000 | color)).setAlwaysOnTop();
    }

    private static void frame(BlockPos start, BlockPos end, int ink) {
        var zone = new AABB(start).minmax(new AABB(end)).inflate(.013);
        Gizmos.cuboid(zone, GizmoStyle.strokeAndFill(0xda000000 | ink, 1.25f, 0x10000000 | ink))
                .setAlwaysOnTop();
        for (int i = 0; i < 4; i++) {
            double x = (i & 1) == 0 ? zone.minX : zone.maxX;
            double z = (i & 2) == 0 ? zone.minZ : zone.maxZ;
            var q = new Vec3(x, zone.maxY, z);
            Gizmos.line(q, q.add(x == zone.minX ? .43 : -.43, 0, 0), 0xff000000 | ink, 3).setAlwaysOnTop();
            Gizmos.line(q, q.add(0, 0, z == zone.minZ ? .43 : -.43), 0xff000000 | ink, 3).setAlwaysOnTop();
            Gizmos.line(q, q.add(0, -.43, 0), 0xff000000 | ink, 3).setAlwaysOnTop();
        }
    }
}
