package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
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
        return !cells.isEmpty() && cells.getFirst().state().is(
                io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT.get());
    }

    private static Vec3 top(Cell tile) {
        return Vec3.atCenterOf(tile.pos()).add(0, ConveyorGeometry.slope(tile.state()) == Slope.FLAT ? .03 : .53, 0);
    }

    private static Vec3 lip(Cell tile, Direction side, boolean input) {
        var grade = ConveyorGeometry.slope(tile.state());
        return Vec3.atCenterOf(tile.pos()).relative(side, input ? -.5 : .5)
                .add(0, grade == (input ? Slope.DOWN : Slope.UP) ? 1.03 : .03, 0);
    }

    static void reversal(BlockPos pos, BlockState after) {
        var cell = new Cell(pos, after, Status.READY);
        var exit = TransportBlock.output(after);
        var back = lip(cell, exit, true);
        var front = lip(cell, exit, false);
        var tip = back.lerp(front, .93);
        var root = back.lerp(front, .53);
        stroke(back.lerp(front, .07), tip, IVORY, 3);
        stroke(root.relative(exit.getClockWise(), .23), tip, SEA, 4);
        stroke(root.relative(exit.getCounterClockWise(), .23), tip, SEA, 4);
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
            stroke(centre.add(-.27,0,-.27), centre.add(.27,0,.27), ERROR, 3);
            stroke(centre.add(.27,0,-.27), centre.add(-.27,0,.27), ERROR, 3);
            return;
        }
        if (first) stroke(start.relative(entry.getClockWise(), -.28), start.relative(entry.getClockWise(), .28), HONEY, 3.5f);
        if (turn) {
            var before = start.lerp(centre, .62);
            var after = centre.lerp(end, .38);
            stroke(start, before, IVORY, 2.1f);
            stroke(before, after, IVORY, 2.1f);
            stroke(after, end, IVORY, 2.1f);
        } else stroke(start, end, steel, 1.75f);
        if (last || first || turn || grade != Slope.FLAT || i % 4 == 0) {
            var tip = end.lerp(centre, last ? .02 : turn ? .1 : .48);
            var base = tip.lerp(centre, turn ? .69 : .97);
            if (last || first) base = tip.lerp(centre, .83);
            double wing = last || first ? .24 : .17;
            int arrow = last ? IVORY : grade != Slope.FLAT ? HONEY : SEA;
            stroke(base.relative(right, -wing), tip, arrow, 3);
            stroke(base.relative(right, wing), tip, arrow, 3);
        }
    }

    private static int withAlpha(int rgb, int alpha) { return rgb & 0xffffff | alpha << 24; }

    private static void stroke(Vec3 a, Vec3 b, int color, float width) {
        // Draw the core first: gizmos share a depth-writing line layer.
        // At equal depth the first sample wins, so the rim may not cover it.
        Gizmos.line(a, b, color, width).setAlwaysOnTop();
        Gizmos.line(a, b, SHADE, width + 2).setAlwaysOnTop();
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
        }
        if (!one) {
            if (issue.index() != 0) tag(g, space, in, word("entry"), HONEY, 9);
            if (issue.index() != path.size()-1) tag(g, space, out, word("exit"), SEA, 9);
        }
        if (pointer == null || WorkshopPlan.confirmed() || !CameraController.worldPointer()) return;
        var keys = new ArrayList<Cap>(4);
        if (!one) key(keys, ClientEntry.REVERSE, "reverse", HONEY);
        key(keys, ClientEntry.AXIS, one ? "turn" : "bend", SEA);
        if (one && CameraController.planning()) key(keys, ClientEntry.ANCHOR, "pin", IVORY);
        if (!WorkshopPlan.invalidBelt() && !WorkshopPlan.overflow()) {
            if (CameraController.planning()) key(keys, ClientEntry.CONFIRM, "confirm", IVORY);
            else key(keys, Minecraft.getInstance().options.keyUse, "place", IVORY);
        }
        key(keys, ClientEntry.CLEAR, "cancel", 0xffbed1cd);
        strip(g, space, pointer, keys);
    }

    private static void tag(GuiGraphicsExtractor g, FactorySpace space, PlantProjection.Point point,
                            Component title, int color, int gap) {
        if (point == null) return;
        var font = Minecraft.getInstance().font;
        int w = font.width(title) + 11;
        var b = space.place(point.x(), point.y(), w, 14, gap);
        if (b == null) return;
        int x = b.x(), y = b.y();
        FactoryLabels.leader(g, space, b, point.x(), point.y(), color);
        g.fill(x, y, x+w, y+14, 0xf00c1c23);
        g.fill(x, y+2, x+2, y+12, color);
        g.text(font, title, x+6, y+3, color, false);
        space.reserve(b);
    }

    private static void strip(GuiGraphicsExtractor g, FactorySpace space, PlantProjection.Point near, List<Cap> keys) {
        if (keys.isEmpty()) return;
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
        if (b == null) return;
        var font = Minecraft.getInstance().font;
        int x = b.x() + 4, y = b.y() + 4;
        g.fill(b.x(), b.y(), b.right(), b.bottom(), 0xec0c1b21);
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
