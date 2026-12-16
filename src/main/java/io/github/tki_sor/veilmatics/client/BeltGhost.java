package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// The preview is a transfer stencil: a square heel, a continuous chalk stripe and
/// a pointed toe. Draw a quiet rail between the marks, not one arrow per block.
final class BeltGhost {
    private static final int SEA = 0xff72e3ca;
    private static final int HONEY = 0xffffc574;
    private static final int IVORY = 0xffffefc9;
    private static final int ERROR = 0xffff775e;
    private static final int SHADE = 0xe0132430;

    private BeltGhost() {}

    static boolean shown() {
        // HUD extraction may precede this frame's gizmo pass. Check the same live
        // snapshot, not identity with the previous frame's disposable list.
        if (!WorkshopPlan.belt() || WorkshopMode.combat() || ModulePlanner.active()
                || Minecraft.getInstance().isPaused() || !WorkshopDock.visible()
                || !CameraController.projectionReady()) return false;
        var cells = WorkshopPlan.preview();
        return !cells.isEmpty() && cells.getFirst().state().is(ContentRegistry.BELT.get());
    }

    static Vec3 top(Cell tile) {
        return Vec3.atCenterOf(tile.pos()).add(0, ConveyorGeometry.slope(tile.state()) == Slope.FLAT ? .03 : .53, 0);
    }

    private static Vec3 lip(Cell tile, Direction side, boolean input) {
        var grade = ConveyorGeometry.slope(tile.state());
        return Vec3.atCenterOf(tile.pos()).relative(side, input ? -.5 : .5)
                .add(0, grade == (input ? Slope.DOWN : Slope.UP) ? 1.03 : .03, 0);
    }

    /// Blueprint cells are not an ordered route. Reuse the same deck,
    /// grade and arrowhead as the one-line tool, reading *each* stored exit.
    static void module(BlockPos pos, BlockState state, int rgb, boolean conflict) {
        var cell = new Cell(pos, state, Status.READY);
        var exit = TransportBlock.output(state);
        var right = exit.getClockWise();
        var back = lip(cell, exit, true);
        var front = lip(cell, exit, false);
        Gizmos.rect(back.relative(right, -.45), back.relative(right, .45),
                front.relative(right, .45), front.relative(right, -.45),
                GizmoStyle.strokeAndFill(withAlpha(rgb, 215), 1.5f, withAlpha(rgb, 58))).setAlwaysOnTop();
        if (conflict) return;
        var root = back.lerp(front, .46);
        stroke(back.lerp(front, .14), root, IVORY, 3);
        nib(right, root, back.lerp(front,.85), .235, IVORY);
    }

    static void reversal(BlockPos pos, BlockState after) {
        var cell = new Cell(pos, after, Status.READY);
        var exit = TransportBlock.output(after);
        var back = lip(cell, exit, true);
        var front = lip(cell, exit, false);
        var tip = back.lerp(front, .93);
        var root = back.lerp(front, .53);
        stroke(back.lerp(front, .07), root, IVORY, 3);
        nib(exit.getClockWise(), root, tip, .27, SEA);
    }

    static void draw(List<Cell> run, int i, int rgb) {
        var tile = run.get(i);
        boolean first = i == 0, last = i == run.size() - 1;
        boolean bad = tile.status() == Status.BLOCKED;
        var exit = TransportBlock.output(tile.state());
        var entry = first ? exit : TransportBlock.output(run.get(i - 1).state());
        var right = exit.getClockWise();
        var grade = ConveyorGeometry.slope(tile.state());
        boolean turn = entry != exit;
        var flatStart = lip(tile, exit, true);
        var start = turn ? lip(tile, entry, true) : flatStart;
        var end = lip(tile, exit, false);
        var centre = top(tile);
        int steel = tile.status() == Status.READY ? SEA : 0xff000000 | rgb;
        if (bad) steel = ERROR;
        int ink = first || last || turn || grade != Slope.FLAT ? steel : withAlpha(steel, 148);
        Gizmos.rect(flatStart.relative(right, -.47), flatStart.relative(right, .47),
                end.relative(right, .47), end.relative(right, -.47),
                GizmoStyle.strokeAndFill(ink, bad || first || last ? 2.2f : 1.35f,
                        withAlpha(steel, bad ? 102 : first || last ? 68 : 42))).setAlwaysOnTop();
        if (bad) {
            stroke(centre.add(-.27,0,-.27), centre.add(.27,0,.27), 0xffffd2ab, 4);
            stroke(centre.add(.27,0,-.27), centre.add(-.27,0,.27), 0xffffd2ab, 4);
            return;
        }
        if (first) stroke(start.relative(entry.getClockWise(), -.28), start.relative(entry.getClockWise(), .28), HONEY, 3.5f);
        if (turn) {
            var prev = start;
            for (int segment = 1; segment <= 4; segment++) {
                var point = corner(centre, entry, exit, segment * .25F);
                stroke(prev, point, IVORY, 2.1f);
                prev = point;
            }
        } else stroke(start, end, last ? IVORY : steel, first || last ? 3.5f : 1.8f);
        if (last || first || turn || grade != Slope.FLAT || i % 4 == 0) {
            var tip = end.lerp(centre, last ? .02 : turn ? .1 : .48);
            var base = tip.lerp(centre, turn ? .69 : .97);
            if (last || first) base = tip.lerp(centre, .83);
            double wing = last || first ? .24 : .17;
            int arrow = last ? IVORY : grade != Slope.FLAT ? HONEY : SEA;
            nib(right, base, tip, wing, arrow);
        }
        // The little brass shuttle is a direction cue on a drawing, never a
        // parcel in the world. Keep the end marks and the dial legible.
        float t = BeltDrawing.trial(i);
        if (t < 0 || first && t < .15F || last && t > .85F) return;
        var point = turn ? corner(centre, entry, exit, t) : start.lerp(end, t);
        var tangent = turn
                ? corner(centre, entry, exit, Math.min(1F, t + .08F))
                        .subtract(corner(centre, entry, exit, Math.max(0F, t - .08F)))
                : end.subtract(start);
        var wing = new Vec3(-tangent.z, 0, tangent.x).normalize().scale(.115);
        var nose = tangent.normalize().scale(.185);
        var p = point.add(0, .105, 0);
        Gizmos.rect(p.subtract(nose), p.add(wing), p.add(nose), p.subtract(wing),
                GizmoStyle.strokeAndFill(SHADE, 1.65F, 0xffffdd85)).setAlwaysOnTop();
    }

    private static Vec3 corner(Vec3 centre, Direction entry, Direction exit, float t) {
        // Physical parcels in TransportRenderer take this same tangent arc.
        return centre.relative(entry, -ConveyorMotion.cornerOffset(t))
                .relative(exit, ConveyorMotion.cornerOffset(1F - t));
    }

    private static int withAlpha(int rgb, int alpha) { return rgb & 0xffffff | alpha << 24; }

    private static void stroke(Vec3 a, Vec3 b, int color, float width) {
        // Equal-depth wide and narrow lines can alternate fragments in
        // the terrain pass. Use a single strip, offset from the wash.
        Gizmos.line(a.add(0, .014, 0), b.add(0, .014, 0), color, width).setAlwaysOnTop();
    }

    private static void nib(Direction right, Vec3 base, Vec3 tip, double width, int color) {
        var a = base.add(0, .03, 0);
        var b = tip.add(0, .03, 0);
        Gizmos.rect(a.relative(right, -width), a.relative(right, width),
                b.relative(right, .014), b.relative(right, -.014),
                GizmoStyle.strokeAndFill(SHADE, 1.6f, color)).setAlwaysOnTop();
    }

    private static Component word(String key) { return Component.translatable("belt.veilmatics." + key); }
    private record Cap(Component key, Component title, int size, int color) {}

    private static void key(List<Cap> list, KeyMapping binding, String verb, int color) {
        if (binding.isUnbound()) return;
        var key = binding.getTranslatedKeyMessage();
        var title = word(verb);
        var font = Minecraft.getInstance().font;
        int size = 12 + font.width(key) + font.width(title);
        list.add(new Cap(key, title, size, color));
    }

    /// Use the real view/projection and the same reservations as Jade, the
    /// inspection pen and the dock. Nothing here is a separate mouse target.
    static void legend(GuiGraphicsExtractor g, FactorySpace space) {
        var view = PlantProjection.current(g);
        if (view == null || !shown()) return;
        var path = WorkshopPlan.preview();
        boolean one = path.size() == 1;
        var issue = BeltDrawing.issue();
        var first = path.getFirst();
        var last = path.getLast();
        var in = view.project(lip(first, TransportBlock.output(first.state()), true));
        var out = view.project(lip(last, TransportBlock.output(last.state()), false));
        var pointer = BeltDrawing.backwards() ? in : out;
        if (pointer == null) pointer = in != null ? in : out;
        if (issue.index() >= 0 && issue.index() < path.size()) {
            var spot = view.project(top(path.get(issue.index())));
            tag(g, space, spot, BeltDrawing.problem(), ERROR, 13);
            if (spot != null) pointer = spot;
        } else {
            for (var cell : path) {
                if (cell.status() != Status.BLOCKED) continue;
                var spot = view.project(top(cell));
                tag(g, space, spot, BeltTurnDraft.active() ? BeltTurnDraft.problem() : word("blocked"), ERROR, 13);
                if (spot != null) pointer = spot;
                break;
            }
        }
        if (!one) {
            if (issue.index() != 0) tag(g, space, in, word(BeltTurnDraft.active() && BeltTurnDraft.store(true)
                    ? "rewind_from" : "entry"), HONEY, 9);
            if (issue.index() != path.size()-1) tag(g, space, out, word(BeltTurnDraft.active() && BeltTurnDraft.store(false)
                    ? "rewind_to" : "exit"), SEA, 9);
        }
        if (pointer == null || WorkshopPlan.confirmed() || !CameraController.worldPointer()) return;
        var keys = new ArrayList<Cap>(4);
        // A live belt is a possible starting pin, never another purchase.
        if (BeltTurnDraft.active()) {
            if (BeltTurnDraft.submitted()) return;
            if (BeltTurnDraft.ready()) key(keys, ClientEntry.CONFIRM, "rewind_commit", HONEY);
            key(keys, ClientEntry.REVERSE, "cancel", IVORY);
            strip(g, space, pointer, keys, view);
            return;
        }
        if (one && WorkshopPlan.turnCandidate()) key(keys, ClientEntry.REVERSE, "rewind_open", HONEY);
        if (one && first.status() == Status.BUILT) {
            if (CameraController.planning() && WorkshopPlan.anchorCount() == 0)
                key(keys, ClientEntry.ANCHOR, "auto", SEA);
            else if (WorkshopPlan.anchorCount() > 0) key(keys, ClientEntry.CLEAR, "cancel", IVORY);
            strip(g, space, pointer, keys, view);
            return;
        }
        if (!one) key(keys, ClientEntry.REVERSE, "reverse", HONEY);
        if (!one && WorkshopPlan.bridgeKey())
            key(keys, ClientEntry.AXIS, WorkshopPlan.raised() ? "flatten" : "span", SEA);
        else if (one || WorkshopPlan.canBend()) key(keys, ClientEntry.AXIS, one ? "turn" : "bend", SEA);
        if ((one || WorkshopPlan.draggingBelt()) && CameraController.planning())
            key(keys, ClientEntry.ANCHOR, "pin", IVORY);
        if (!WorkshopPlan.invalidBelt() && !WorkshopPlan.overflow()
                && WorkshopPlan.count(Status.READY) != 0) {
            if (CameraController.planning()) key(keys, ClientEntry.CONFIRM, "confirm", IVORY);
            else key(keys, Minecraft.getInstance().options.keyUse, "place", IVORY);
        }
        key(keys, ClientEntry.CLEAR, "cancel", 0xffbed1cd);
        strip(g, space, pointer, keys, view);
    }

    private static void avoidPlayer(FactorySpace space, PlantProjection view) {
        var player = Minecraft.getInstance().player;
        if (player != null && CameraController.bodyVisible()) {
            var foot = view.project(player.position());
            var head = view.project(player.getEyePosition());
            if (foot != null && head != null) {
                int radius = Math.clamp(Math.abs(head.y() - foot.y()) / 2 + 3, 8, 27);
                space.reserve(Math.min(foot.x(), head.x()) - radius, Math.min(foot.y(), head.y()) - radius,
                        Math.abs(head.x() - foot.x()) + 2*radius + 1, Math.abs(head.y() - foot.y()) + 2*radius + 1);
            }
        }
    }

    private static void tag(GuiGraphicsExtractor g, FactorySpace space, PlantProjection.Point point,
                            Component title, int color, int gap) {
        if (point == null) return;
        var font = Minecraft.getInstance().font;
        int w = font.width(title) + 11;
        int mark = space.mark();
        var view = PlantProjection.current(g);
        if (view != null) avoidPlayer(space, view);
        var b = space.place(point.x(), point.y(), w, 14, gap);
        space.rollback(mark);
        if (b == null) return;
        int x = b.x(), y = b.y();
        FactoryLabels.leader(g, space, b, point.x(), point.y(), color);
        g.fill(x, y, x+w, y+14, 0xf00c1c23);
        g.fill(x, y+2, x+2, y+12, color);
        g.text(font, title, x+6, y+3, color, false);
        space.reserve(b);
    }

    private static void strip(GuiGraphicsExtractor g, FactorySpace space, PlantProjection.Point near,
                              List<Cap> keys, PlantProjection view) {
        if (keys.isEmpty()) return;
        int mark = space.mark();
        avoidPlayer(space, view);
        int width = 6;
        for (var key : keys) width += key.size;
        var b = space.place(near.x(), near.y(), width, 17, 21);
        int split = keys.size();
        if (b == null || width > Math.min(217, g.guiWidth() - 40)) {
            split = (keys.size()+1)/2;
            int first = 6, last = 6;
            for (int i = 0; i < keys.size(); i++) {
                if (i < split) first += keys.get(i).size;
                else last += keys.get(i).size;
            }
            var two = space.place(near.x(), near.y(), Math.max(first,last), 31, 21);
            if (two != null) b = two;
            else split = keys.size();
        }
        space.rollback(mark);
        if (b == null) return;
        var font = Minecraft.getInstance().font;
        int x = b.x() + 4, y = b.y() + 4;
        g.fill(b.x()+1, b.y(), b.right()-1, b.bottom(), 0xdf0c1b21);
        g.fill(b.x(), b.y()+1, b.x()+1, b.bottom()-1, 0xaf0c1b21);
        g.fill(b.right()-1, b.y()+1, b.right(), b.bottom()-1, 0xaf0c1b21);
        for (int i = 0; i < keys.size(); i++) {
            if (i == split) {
                x = b.x() + 4;
                y += 14;
            }
            var key = keys.get(i);
            int cap = font.width(key.key) + 5;
            g.fill(x, y-2, x+cap, y+10, 0xff284149);
            g.fill(x+1, y+9, x+cap-1, y+10, withAlpha(key.color, 145));
            g.text(font, key.key, x+3, y, key.color, false);
            g.text(font, key.title, x+cap+3, y, 0xfff3eddc, false);
            x += key.size;
        }
        space.reserve(b);
    }
}
