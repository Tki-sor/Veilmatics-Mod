package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import io.github.tki_sor.veilmatics.client.PlantProjection.Point;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// One dimension tag attached to a visible corner. Once a drawing exists
/// only the first local fault can claim this slot; stock is a global issue.
final class ModuleCaption {
    private ModuleCaption() {}

    static void draw(GuiGraphicsExtractor g, FactorySpace space) {
        var m = ModulePlanner.current();
        if (m == null || m.source != null || m.origin == null || !CameraController.projectionReady()
                || Minecraft.getInstance().isPaused()) return;
        var end = m.anchor();
        if (end == null) return;
        var view = PlantProjection.current(g);
        if (view == null) return;
        var frame = frame(view, space, m.origin, end);
        if (frame == null) return;
        var text = Component.literal(dimensions(m.origin, end));
        var panel = place(g, space, frame.corner(), text, frame.bounds(), true);
        if (panel != null) paint(g, space, frame.corner(), panel, text, WorkshopTrim.CYAN);
    }

    /// Reserve a readable tag before allocating the receipt. A projected
    /// point alone proves nothing: it could be under a button, an effect or
    /// the hotbar, or only a remote slot across the workshop might be free.
    /// In those cases the dock must keep the reason instead.
    static boolean showFault(GuiGraphicsExtractor g, WorkshopDock.Layout layout, ModulePlanner m, ModuleIssue issue) {
        var key = reason(issue);
        if (key == null || m.notice != null || m.review == null || m.source == null || m.problem == null
                || m.review.cells().isEmpty() || m.anchor() == null || !CameraController.projectionReady()
                || Minecraft.getInstance().isPaused()) return false;
        var view = PlantProjection.current(g);
        if (view == null) return false;
        var p = m.problem;
        var at = view.project(p.getX()+.5, p.getY()+1.035, p.getZ()+.5);
        if (at == null) return false;
        var space = FactoryLabels.space(layout, FactoryLabels.jade());
        if (!space.clear(at.x()-2, at.y()-2, at.x()+3, at.y()+3)) return false;
        var text = ModulePlanner.text("mark." + key);
        var lane = lane(view, at, p, m.faultFlow);
        var panel = place(g, space, at, text, lane, false);
        if (panel == null || !panel.touches(lane, 19)) return false;
        paint(g, space, at, panel, text, issue == ModuleIssue.RANGE ? WorkshopTrim.COPPER : WorkshopTrim.ALERT);
        WorkshopDock.annotation(panel);
        return true;
    }

    static Component fallback(ModuleIssue issue, int width) {
        var title = Component.translatable(issue.title());
        var key = reason(issue);
        return key == null || Minecraft.getInstance().font.width(title) <= width
                ? title : ModulePlanner.text("mark." + key);
    }

    private static @Nullable Rect place(GuiGraphicsExtractor g, FactorySpace space, Point at, Component text,
                                        Rect avoid, boolean measuring) {
        int width = Math.min(g.guiWidth()/2, Minecraft.getInstance().font.width(text) + 12);
        return panel(space, at, width, (int)CameraController.cursorX(), (int)CameraController.cursorY(),
                avoid, measuring);
    }

    private static void paint(GuiGraphicsExtractor g, FactorySpace space, Point anchor, Rect panel,
                              Component text, int ink) {
        FactoryLabels.leader(g, space, panel, anchor.x(), anchor.y(), ink);
        int x = panel.x(), y = panel.y();
        WorkshopTrim.plate(g, new WorkshopDock.Button(WorkshopDock.Tool.PANEL, x,y,panel.w(),16,-1),
                WorkshopTrim.PANEL, 0);
        g.fill(x+1, y+3, x+3, y+13, ink);
        WorkshopHud.text(g, text, x+7, y+4, panel.w()-11, ink);
        space.reserve(panel);
    }

    /// Keep the warning beside the faulty tile, clear of the two adjacent
    /// arrows. Estimate its silhouette with four projections, not a second
    /// drawing traversal, and rotate the reserve with the view.
    static Rect lane(PlantProjection view, Point anchor, BlockPos p, @Nullable Direction flow) {
        int dx = 11, dy = 11;
        for (int i = 0; i < 4; i++) {
            var corner = view.project(p.getX()+(i&1), p.getY()+1.03, p.getZ()+(i>>1));
            if (corner == null) continue;
            dx = Math.max(dx, Math.abs(corner.x()-anchor.x()));
            dy = Math.max(dy, Math.abs(corner.y()-anchor.y()));
        }
        if (flow != null) {
            var along = view.project(p.getX()+.5+flow.getStepX(), p.getY()+1.03, p.getZ()+.5+flow.getStepZ());
            if (along != null) {
                if (Math.abs(along.x()-anchor.x()) > Math.abs(along.y()-anchor.y()))
                    dx += dy;
                else dy += dx;
            }
        }
        return new Rect(anchor.x()-dx-1,anchor.y()-dy-1,2*dx+3,2*dy+3);
    }

    static @Nullable Rect panel(FactorySpace space, Point anchor, int width, int x, int y, Rect avoid,
                                boolean measuring) {
        // Protect the endpoint without pushing the tag to another corner
        // as the pointer passes near it on a distant or very small drawing.
        int mark = space.mark();
        space.reserve(x-6, y-6, 13, 13);
        int pointer = space.mark();
        space.reserve(avoid);
        int gap = measuring ? 7 : Math.clamp(Math.min(avoid.w(),avoid.h()) * 3 / 10, 13, 38);
        var panel = space.place(anchor.x(), anchor.y(), width, 16, gap);
        // Prefer the outside of the projected box, not a long leader
        // reaching across it when a zoomed-in drawing fills the viewport.
        if (panel == null || measuring && !panel.touches(anchor.x()-20, anchor.y()-20, 41, 41, 0)) {
            space.rollback(pointer);
            panel = space.place(anchor.x(), anchor.y(), width, 16, gap);
        }
        space.rollback(mark);
        return panel;
    }

    static String dimensions(BlockPos a, BlockPos b) {
        return (Math.abs(a.getX()-b.getX())+1) + " × " + (Math.abs(a.getZ()-b.getZ())+1)
                + " × " + (Math.abs(a.getY()-b.getY())+1);
    }

    record Frame(Point corner, Rect bounds) {}

    /// Prefer a completely visible bracket over a corner reduced to a
    /// sliver next to the HUD or window edge. The eye distance breaks ties
    /// on each plane. Never invent a screen-clamped corner.
    static @Nullable Frame frame(PlantProjection view, FactorySpace space, BlockPos a, BlockPos b) {
        Point near = null;
        int rank = 4;
        int l = Integer.MAX_VALUE, r = Integer.MIN_VALUE, t = Integer.MAX_VALUE, d = Integer.MIN_VALUE;
        for (int i = 0; i < 8; i++) {
            var p = view.project((i&1) == 0 ? Math.min(a.getX(),b.getX()) : Math.max(a.getX(),b.getX())+1,
                    i < 4 ? Math.max(a.getY(),b.getY())+1 : Math.min(a.getY(),b.getY()),
                    (i&2) == 0 ? Math.min(a.getZ(),b.getZ()) : Math.max(a.getZ(),b.getZ())+1);
            if (p == null) continue;
            int x = p.x(), y = p.y();
            l = Math.min(l, x);
            r = Math.max(r, x);
            t = Math.min(t, y);
            d = Math.max(d, y);
            if (!space.visible(x,y)) continue;
            int candidate = (i < 4 ? 0 : 1) + (space.clear(x-5, y-5, x+6, y+6) ? 0 : 2);
            if (near == null || candidate < rank || candidate == rank && p.distance() < near.distance()) {
                near = p;
                rank = candidate;
            }
        }
        return near == null ? null : new Frame(near, new Rect(l,t,r-l+1,d-t+1));
    }

    private static @Nullable String reason(ModuleIssue issue) {
        return switch (issue) {
            case OBSTRUCTED -> "occupied";
            case CROSSED -> "crossed";
            case SUPPORT -> "support";
            case OPTICAL -> "light";
            case ROLL_CUT -> "roll_cut";
            case ROLL_LIMIT -> "roll_limit";
            case ROLL_PATH -> "roll_path";
            case RAIL_ROOM -> "rail_room";
            case RANGE -> "reach";
            case UNLOADED -> "chunk";
            case PROTECTED -> "protected";
            default -> null;
        };
    }
}
