package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.CellDockBlock;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.ConduitBlock;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TwinOutfeedBlock;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import java.util.List;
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
        var badges = new ArrayList<Badge>();
        sheet(m, badges);
        if (m.pivot() >= 0 && m.anchor() != null)
            target(m.anchor().offset(m.pivotOffset()));
        if (!badges.isEmpty()) {
            var signs = Signs.view();
            for (var badge : badges) badge.draw(signs);
            for (var badge : badges) if (badge.fault()) signs.cross(badge.pos());
        }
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

    private static void sheet(ModulePlanner m, List<Badge> badges) {
        BlockPos p = m.anchor();
        if (p == null) return;
        if (m.source == null) {
            var a = m.origin == null ? p : m.origin;
            boolean okay = ModuleSpan.allowed((long)p.getX() - a.getX(), (long)p.getY() - a.getY(),
                    (long)p.getZ() - a.getZ());
            if (m.origin == null) cursor(p, MINT);
            else frame(a, p, okay ? MINT : FAULT);
            if (m.problem != null) Signs.view().cross(m.problem);
        } else {
            boolean settled = m.review != null && !m.review.cells().isEmpty();
            var sheet = settled ? m.review : m.source;
            var frustum = net.minecraft.client.Minecraft.getInstance().gameRenderer.gameRenderState()
                    .levelRenderState.cameraRenderState.cullFrustum;
            Rotation turn = m.turn();
            if (settled) submitted = sheet;
            var start = m.quotePin();
            var step = m.stride();
            var level=net.minecraft.client.Minecraft.getInstance().level;
            var shaped=settled&&level!=null&&m.copies==1
                    ?m.etchFigure.inspect(level,sheet,start,turn):EtchPlacementGhost.Proposal.EMPTY;
            shaped.draw(frustum);
            int unit = m.source.cells().size();
            int size = settled ? sheet.cells().size() : unit * m.copies;
            var bay = start;
            for (int i = 0; i < size; i++) {
                int slot = i % unit;
                if (slot == 0 && i > 0) bay = bay.offset(step);
                var stamp = m.source.cells().get(slot);
                var ink = settled ? sheet.cells().get(i) : stamp;
                var q = (settled ? start : bay).offset(ink.offset(sheet.span(), turn));
                if (frustum != null && !frustum.isVisible(new AABB(q).inflate(0.24))) continue;
                visible = true;
                // Reuse the original port marks only at their exact site.
                boolean match = !settled || stamp.shape().getBlock() == ink.shape().getBlock()
                        && (m.copies == 1 ? stamp.key() == ink.key()
                        : q.equals(bay.offset(stamp.offset(m.source.span(), turn))));
                int outlets = match && stamp.layout() != 0 ? stamp.outlets(turn) : WorkshopOverlay.SHOW_CASING;
                int in = match && slot < m.deckContacts.length ? m.deckContacts[slot] : 0;
                if (in != 0 && turn != Rotation.NONE) {
                    int rotated = 0;
                    for (var face : FACES) if ((in & (1 << face.ordinal())) != 0)
                        rotated |= 1 << turn.rotate(face).ordinal();
                    in = rotated;
                }
                int inlet = match ? inlet(stamp, turn) : 0;
                if(!shaped.replaces(q)||ink.issue()!=ModuleIssue.CLEAR)
                    ghost(q, ink, turn, settled, m.pinned != null, outlets, in, inlet, badges);
                if (match && !stamp.runs().isEmpty()) m.services.draw(m.source,turn,stamp,ink,q,settled);
            }
            var tip = m.highlight();
            if (tip != null && settled && sheet.issue() == ModuleIssue.CLEAR) {
                for (int first = 0; first + unit <= size; first += unit) {
                    for (var line : tip.stations())
                        mark(start.offset(sheet.cells().get(first + line.terminal()).offset(sheet.span(),turn)), MINT);
                    mark(start.offset(sheet.cells().get(first + tip.first().limiting()).offset(sheet.span(),turn)), OPEN);
                }
            }
        }
    }

    private static int inlet(Ink stamp, Rotation turn) {
        if (stamp.shape().getBlock() instanceof TwinOutfeedBlock) return stamp.faceMask(Role.FEED, turn);
        if (stamp.shape().getBlock() instanceof PowerAccumulatorBlock) return stamp.faceMask(Role.POWER, turn);
        return HydroGhost.fittings(stamp, turn);
    }

    private static void ghost(BlockPos pos, Ink cell, Rotation rotation, boolean settled, boolean pinned,
                              int outlets, int intakes, int inlet, List<Badge> badges) {
        if(settled&&cell.kept()&&cell.issue()==ModuleIssue.CLEAR)return;
        boolean conflict = settled && cell.issue() != ModuleIssue.CLEAR
                && cell.issue() != ModuleIssue.RANGE && cell.issue() != ModuleIssue.STOCK;
        int hue = conflict ? FAULT : cell.issue() == ModuleIssue.RANGE ? OPEN
                : !settled ? BLUE : pinned ? MINT : 0x6cd2d0;
        var state = settled ? cell.shape() : cell.shape().rotate(rotation);
        boolean belt = state.getBlock() instanceof TransportBlock.Belt;
        boolean service = state.getBlock() instanceof ConduitBlock;
        boolean under = belt && state.getValue(TransportBlock.UNDER);
        if (belt) BeltGhost.module(pos, state, hue, conflict, intakes | (settled && !under ? cell.joined() : 0));
        else if (!service) {
            if (CellRackBlock.hardware(state))
                inlet = intakes | (settled ? ExchangeGhost.existing(pos, state, cell.joined()) : 0);
            WorkshopOverlay.ghost(pos, state, hue, conflict, false, outlets, inlet);
        }
        int mask = service || under ? 0 : cell.pending() | cell.joined() | cell.conflict();
        if (mask != 0 || conflict || state.getBlock() instanceof CellDockBlock)
            badges.add(new Badge(pos, cell, mask, conflict, settled ? Rotation.NONE : rotation));
    }

    /// Paint faces after all bodies, then faults last. An overhead catwalk
    /// should never tint or cover a lower machine's open socket or cross.
    private record Badge(BlockPos pos, Ink cell, int mask, boolean fault, Rotation turn) {
        void draw(Signs signs) {
            var state = cell.shape();
            if (state.getBlock() instanceof CellDockBlock && !fault)
                signs.polarity(Vec3.atCenterOf(pos), CellDockBlock.isFull(state));
            if (mask == 0) return;
            var raised = state.getBlock() instanceof TransportBlock.Belt ? ConveyorGeometry.raisedEnd(state) : null;
            var mid = Vec3.atCenterOf(pos);
            for (Direction d : FACES) {
                int bit = 1 << d.ordinal();
                if ((mask & bit) == 0) continue;
                // For an unquoted slope both the mask and raised end are in
                // survey space. Only the stem needs a final world direction.
                var origin = raised == d ? mid.add(0,1,0) : mid;
                signs.socket(origin, turn.rotate(d), (cell.joined() & bit) != 0, (cell.conflict() & bit) != 0);
            }
        }
    }

    /// The stem stays on the real, rotated face. Only its diamond and the
    /// X face the camera, so an oblique or distant view never closes a hole.
    private record Signs(Vec3 eye, Vec3 right, Vec3 up, Vec3 pixel) {
        static Signs view() {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var camera = mc.gameRenderer.mainCamera();
            var clip = camera.getViewRotationProjectionMatrix(new org.joml.Matrix4f());
            var screenX = new Vec3(clip.m00(), clip.m10(), clip.m20());
            var screenY = new Vec3(clip.m01(), clip.m11(), clip.m21());
            // For a camera-relative point w / (projection Y * half-height)
            // is one framebuffer pixel in world units at that exact depth.
            double half = Math.max(1, screenY.length() * mc.getWindow().getHeight() * .5);
            var scaled = new Vec3(clip.m03(), clip.m13(), clip.m23()).scale(1 / half);
            return new Signs(camera.position(), screenX.normalize(), screenY.normalize(), scaled);
        }

        private double unit(Vec3 at) {
            return Math.max(1e-5, Math.abs(pixel.dot(at.subtract(eye))));
        }

        /// One small mark on the deck shows the outbound cell. It stays
        /// legible even when the captured rack sits directly above the belt.
        void polarity(Vec3 mid, boolean charged) {
            double scale = Math.clamp(unit(mid), .011, .027);
            var dx = right.scale(7 * scale);
            var dy = up.scale(4 * scale);
            var left = mid.subtract(dx);
            var end = mid.add(dx);
            int rim = charged ? 0xffcefff7 : 0xffead7ad;
            var cap = end.add(right.scale(2 * scale));
            Gizmos.line(end,cap,rim,3f).setAlwaysOnTop();
            Gizmos.rect(left.subtract(dy),left.add(dy),end.add(dy),end.subtract(dy),
                    GizmoStyle.strokeAndFill(0xff10232c, 3.6f, 0xff10232c)).setAlwaysOnTop();
            Gizmos.rect(left.subtract(dy),left.add(dy),end.add(dy),end.subtract(dy),
                    GizmoStyle.strokeAndFill(rim, 1.45f, charged ? 0xff38c5ac : 0)).setAlwaysOnTop();
        }

        void socket(Vec3 mid, Direction face, boolean live, boolean blocked) {
            int hue = blocked ? FAULT : live ? MINT : OPEN;
            var end = mid.relative(face, live ? .82 : .74);
            double scale = unit(end);
            double radius = Math.clamp(5.2 * scale, .154, .277);
            float rim = (float)Math.clamp(radius / scale * .39, 1.15, 2.5);
            var stem = mid.relative(face, .36);
            var vector = stem.subtract(end);
            // Intersect the projected stem with |x|+|y|=r. Never draw
            // through the hollow center, even when looking along the port.
            double reach = Math.abs(vector.dot(right)) + Math.abs(vector.dot(up));
            if (reach > radius)
                Gizmos.line(stem, end.add(vector.scale(radius/reach)), 0xff000000 | hue, rim).setAlwaysOnTop();
            var dx = right.scale(radius);
            var dy = up.scale(radius);
            var a = end.add(dy);
            var b = end.subtract(dx);
            var c = end.subtract(dy);
            var d = end.add(dx);
            Gizmos.rect(a, b, c, d, GizmoStyle.strokeAndFill(0xca12232d, rim * 1.65f, 0)).setAlwaysOnTop();
            Gizmos.rect(a, b, c, d, GizmoStyle.strokeAndFill(
                    0xff000000 | hue, rim, live && !blocked ? 0xed000000 | hue : 0)).setAlwaysOnTop();
        }

        void cross(BlockPos p) {
            var c = Vec3.atBottomCenterOf(p).add(0,1.035,0);
            double scale = unit(c);
            double arm = Math.clamp(4.5 * scale, .27, .34);
            float width = (float)Math.clamp(arm / scale * .58, 1.5, 4);
            var left = right.subtract(up).scale(arm);
            var rightArm = right.add(up).scale(arm);
            Gizmos.line(c.subtract(left), c.add(left), 0xff401c17, width * 1.75f).setAlwaysOnTop();
            Gizmos.line(c.subtract(rightArm), c.add(rightArm), 0xff401c17, width * 1.75f).setAlwaysOnTop();
            Gizmos.line(c.subtract(left), c.add(left), 0xff000000 | FAULT, width).setAlwaysOnTop();
            Gizmos.line(c.subtract(rightArm), c.add(rightArm), 0xff000000 | FAULT, width).setAlwaysOnTop();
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
