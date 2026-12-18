package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;
import static io.github.tki_sor.veilmatics.client.WorkshopDock.protect;

import io.github.tki_sor.veilmatics.client.WorkshopDock.Button;
import io.github.tki_sor.veilmatics.client.WorkshopDock.Layout;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// The module rail replaces the route rail while editing. Picking and drawing
/// use the same coordinates, even if the native armour / mount HUD changes.
final class ModuleHud {
    private static final int DARK = WorkshopTrim.PANEL, FACE = WorkshopTrim.FACE;
    private static final int TEAL = WorkshopTrim.CYAN, QUIET = WorkshopTrim.MUTED;
    private static final int GOLD = WorkshopTrim.COPPER, WHITE = WorkshopTrim.PAPER, RED = WorkshopTrim.ALERT;
    private ModuleHud() {}

    static void firstPage() { WorkshopDock.interrupt(); }

    enum Tool {
        MODULE, TURN, SIDE, LESS, MORE, FEWER, EXTRA, BILL, BUILD, BACK, END, SHELF;

        boolean enabled(ModulePlanner m) {
            if (ModulePlanner.measuring()) return false;
            if (this == MODULE) return m != null ? !m.busy() : WorkshopPlan.anchorCount() == 0
                    && !WorkshopPlan.confirmed() && !WorkshopPlan.running() && !PlacementAck.pending();
            if (m == null) return false;
            if (this == END) return true;
            if (m.busy()) return false;
            if (this == BACK) return m.origin != null || m.source != null;
            if (this == SHELF || this == BILL) return true;
            if (m.source == null) return false;
            return switch (this) {
                case LESS -> m.gap > (m.copies > 1 && !m.spool() ? 1 : 0);
                case FEWER -> m.copies > 1;
                case EXTRA -> m.copies < m.limit();
                case MORE -> m.gap < 32;
                case BUILD -> m.canBuild();
                default -> true;
            };
        }

        Button button(Layout l) {
            return switch (this) {
                case MODULE -> l.panel(29,4,24,24);
                case SHELF, BILL -> bay(l, 1, this == BILL ? 1 : -1);
                case TURN, SIDE -> bay(l, 2, this == SIDE ? 1 : -1);
                case LESS, MORE -> bay(l, 3, this == MORE ? 1 : -1);
                case FEWER, EXTRA -> bay(l, 4, this == EXTRA ? 1 : -1);
                case BUILD -> l.commit(WorkshopDock.Tool.PANEL,0);
                case BACK -> l.commit(WorkshopDock.Tool.PANEL,1);
                case END -> l.commit(WorkshopDock.Tool.PANEL,2);
            };
        }

        void execute(ModulePlanner m) {
            switch (this) {
                case MODULE -> ModulePlanner.toggle();
                case SHELF -> ModuleShelfScreen.open(m);
                case TURN -> m.rotate();
                case SIDE -> m.side();
                case LESS, MORE -> m.pitch(this == LESS ? -1 : 1);
                case FEWER, EXTRA -> m.batch(this == FEWER ? -1 : 1);
                case BILL -> ModuleLedgerScreen.open(m);
                case BUILD -> m.build();
                case BACK -> m.back();
                case END -> ModulePlanner.close();
            }
        }

        Component label(ModulePlanner m) {
            KeyMapping key = switch (this) {
                case MODULE -> ClientEntry.MODULE;
                case TURN -> ClientEntry.AXIS;
                case LESS -> ClientEntry.DECREASE;
                case MORE -> ClientEntry.INCREASE;
                case SIDE, BILL, SHELF, FEWER, EXTRA -> null;
                case BUILD -> ClientEntry.CONFIRM;
                case BACK -> ClientEntry.UNDO;
                case END -> ClientEntry.CLEAR;
            };
            if (this == BILL && m != null && m.source == null) return text("trial.last");
            Component title = this == MODULE && m != null ? text("tool.end")
                    : text("tool." + name().toLowerCase(Locale.ROOT));
            if (this == TURN && m.pivot() >= 0)
                title = text(m.repeating() ? "atlas.pivot.row" : "atlas.pivot.turn",
                        m.source.cells().get(m.pivot()).shape().getBlock().getName());
            if (this == TURN && m.canMirror()) title = title.copy().append("   ").append(text("tool.mirror"));
            if (this == LESS && m.gap == 1 && m.spool() || this == EXTRA && m.gap == 0 && m.spool())
                title = text("tool.splice");
            if (this == SIDE) title = title.copy().append(" · ").append(direction(m));
            if (this == BUILD && m.copies > 1) title = text("row.build", m.copies);
            return key != null && !key.isUnbound() ? title.copy().append("   [").append(key.getTranslatedKeyMessage()).append("]") : title;
        }
    }

    private static final Tool[] TOOLS = Tool.values();

    /// Four compact rows between the work plane and the fixed confirm keys.
    /// The pointer uses these same bounds, including at minimum GUI size.
    static Button bay(Layout l, int row, int side) {
        int y = l.row(1), room = l.row(4) - y;
        int top = y + (row - 1) * room / 4;
        int height = y + row * room / 4 - top - 1;
        int edge = l.edge();
        int x = side < 0 ? 4 : side == 0 ? 4 + edge : 4 + l.rail() - edge;
        return l.panel(x, top, side == 0 ? l.rail() - 2 * edge : edge, height);
    }

    /// A world drag can reach the old rail before it folds on the next frame.
    static boolean withdrawn(Layout l, Button b) {
        return l.plan() && b.tool() == WorkshopDock.Tool.PANEL && ModulePlanner.measuring();
    }

    static boolean draw(GuiGraphicsExtractor g, Layout l) {
        if (!l.plan()) return false;
        var m = ModulePlanner.current();
        boolean measuring = m != null && ModulePlanner.measuring();

        for (var t : TOOLS) {
            // Keep the mode visible during a held survey or server round
            // trip, but don't let it capture a world drag on release.
            boolean enabled = t.enabled(m);
            if (!enabled && (t != Tool.MODULE || m == null)) continue;
            Button b = t.button(l).forModule(t);
            if (enabled) WorkshopDock.register(b);
            boolean hot = enabled && b.hit(CameraController.cursorX(), CameraController.cursorY());
            boolean active = t == Tool.MODULE && m != null || t == Tool.BUILD;
            boolean down = hot && WorkshopDock.pressed(b);
            int hue = t == Tool.END ? RED : hot ? GOLD : active ? TEAL : WHITE;
            int face = down ? WorkshopTrim.DEPRESSED : hot ? WorkshopTrim.LIFT
                    : active ? WorkshopTrim.ACTIVE : DARK;
            block(g,b,face,hot || active ? hue : 0);
            int lift = down && !WorkshopMotion.reduced() ? 1 : 0;
            String badge = t == Tool.MODULE ? WorkshopHud.badge(ClientEntry.MODULE,b) : "";
            icon(g,t,b.x()+(b.w()-16)/2-(badge.isEmpty() ? 0 : 2),b.y()+(b.h()-16)/2+lift,hue,m);
            if (!badge.isEmpty()) WorkshopHud.drawBadge(g,b,badge);
        }
        if (m == null) return false;
        if (measuring) return true;
        WorkshopHud.divider(g,l,l.row(4)-1);
        if (m.source != null) {
            WorkshopHud.value(g,bay(l,1,0),WorkshopDock.label("groups"),Integer.toString(m.built),TEAL);
            WorkshopHud.value(g,bay(l,2,0),Component.empty(),m.turns*90+"°",GOLD);
            WorkshopHud.value(g,bay(l,3,0),WorkshopDock.label("gap"),Integer.toString(m.gap),WHITE);
            WorkshopHud.value(g,bay(l,4,0),Component.empty(),"× " + m.copies,m.validRow() ? TEAL : RED);
        }
        summary(g,l,m);
        return true;
    }

    private static Component direction(ModulePlanner m) {
        return text("side." + m.repeat.getSerializedName());
    }

    /// One replaceable receipt, independent of the next quote. The exact
    /// span and failing tile are drawn by the world caption, never repeated.
    private static void summary(GuiGraphicsExtractor g, Layout l, ModulePlanner m) {
        if (!m.validRow()) {
            WorkshopHud.notice(g, l, text("row.limit", m.limit()), RED, null, RED);
            return;
        }
        var receipt = m.signed();
        var r = m.review == null || m.review.cells().isEmpty() ? m.source : m.review;
        ModuleIssue issue = m.notice != null ? m.notice : m.review != null ? m.review.issue() : ModuleIssue.CLEAR;
        int hue = switch (issue) {
            case CLEAR -> m.busy() ? QUIET : TEAL;
            case RANGE, STOCK -> GOLD;
            default -> RED;
        };
        Component fault = null;
        if (issue != ModuleIssue.CLEAR && !ModuleCaption.showFault(g,l,m,issue)) {
            fault = ModuleCaption.fallback(issue, Math.max(80, l.width()/2 - (m.repeating() ? 62 : 16)));
            if (issue == ModuleIssue.STOCK && r != null) {
                for (var part : r.parts()) {
                    int deficit = part.count() - part.held();
                    if (deficit > 0) {
                        var item = Item.byId(part.item()).getDefaultInstance().getHoverName();
                        fault = text("needs", Component.literal(deficit+" × ").append(item));
                        break;
                    }
                }
            }
            if (m.repeating()) fault = text("next_site",fault);
        }
        if (receipt != null) {
            int kept=receipt.kept(), placed=receipt.cells().size()-kept, linked=count(receipt,true);
            var line = kept==0?WorkshopDock.label("placed",placed,linked):text("extended",placed,kept);
            var compact = kept==0?WorkshopDock.label("placed_short",placed,linked):text("extended_short",placed,kept);
            int reserved = count(receipt,false);
            Component extra = reserved > 0 ? WorkshopDock.label("open",reserved) : null;
            if (fault != null) extra = extra == null ? fault : extra.copy().append(" · ").append(fault);
            WorkshopHud.notice(g,l,line,TEAL,extra,fault == null ? GOLD : hue,compact);
            return;
        }
        if (fault != null) {
            WorkshopHud.notice(g,l,fault,hue,null,hue);
            return;
        }
        Component line = null;
        if (m.busy()) line = text("working");
        else if (m.source == null) line = m.plantUnderPointer() ? text("pick_plant")
                : WorkshopDock.label(m.origin == null ? "corner" : "opposite");
        else if (m.pegged() != null) {
            var part = m.source.cells().get(m.peg()).shape().getBlock();
            line = text("atlas.peg",part.getName(),m.pegged().toShortString());
        } else if (m.pivot() >= 0 && m.anchor() != null) {
            var part = m.source.cells().get(m.pivot()).shape().getBlock();
            var hit = m.anchor().offset(m.pivotOffset());
            line = text("atlas.pivot.name",part.getName(),hit.getY(),m.turns*90);
        } else if (m.pinned == null) line = WorkshopDock.label("lock_site");
        else if (m.review == null) line = text("assess");
        else if (issue == ModuleIssue.CLEAR) {
            var bottleneck = m.highlight();
            if (bottleneck != null) {
                hue = GOLD;
                String lane = bottleneck.shared() ? "feed.pool_overlay" : bottleneck.outlet() ? "feed.out_overlay" : "feed.overlay";
                line = text(lane, EngineeringUnits.perMinute(bottleneck.ceilingMilli()/1000d));
            } else {
                int kept=r.kept();
                line = kept>0?text("extend_quote",r.cells().size()-kept,kept)
                        :m.copies>1?text("row.ready",m.copies,direction(m),r.cells().size())
                        :text("coupled",count(r,true),count(r,false));
                if (r.watts() > 0 && l.width() >= 480)
                    line = line.copy().append(" · ").append(EngineeringUnits.power(r.watts()));
            }
        }
        if (line != null) {
            if (m.kits() && m.source != null) {
                int sealed = m.review == null ? 0 : m.review.boxed();
                line = (sealed > 0 ? text("cases.ready",sealed) : text("cases.none")).copy().append(" · ").append(line);
            }
            WorkshopHud.notice(g,l,line,hue,null,hue);
        }
    }

    static int count(Report r, boolean connected) {
        int count = 0;
        for (var cell : r.cells()) count += Integer.bitCount(connected ? cell.joined() : cell.pending());
        return count;
    }

    private static void block(GuiGraphicsExtractor g, Button b, int face, int hue) {
        WorkshopTrim.plate(g,b,face,hue);
    }

    private static void write(GuiGraphicsExtractor g, Component c, int x, int y, int width, int color) {
        WorkshopHud.text(g, c, x, y, width, color);
    }

    private static void ring(GuiGraphicsExtractor g, int x, int y, int n, int ink) {
        g.fill(x+1,y,x+n-1,y+1,ink); g.fill(x+1,y+n-1,x+n-1,y+n,ink);
        g.fill(x,y+1,x+1,y+n-1,ink); g.fill(x+n-1,y+1,x+n,y+n-1,ink);
    }

    /// Compact cut marks, quarter turn and pitch. Use pixels, not arrows
    /// from a font: some language packs substitute very different glyphs.
    private static void icon(GuiGraphicsExtractor g, Tool t, int x, int y, int ink, ModulePlanner m) {
        switch (t) {
            case MODULE, SHELF -> {
                if (t == Tool.SHELF) {
                    g.fill(x+1,y+2,x+7,y+4,GOLD);
                    g.fill(x+1,y+4,x+14,y+13,GOLD);
                    g.fill(x+2,y+5,x+13,y+12,DARK);
                    g.fill(x+4,y+4,x+12,y+8,WHITE);
                    g.fill(x+2,y+7,x+15,y+14,ink);
                    g.fill(x+3,y+8,x+14,y+13,FACE);
                    return;
                }
                ring(g,x+1,y+1,10,GOLD); g.fill(x+5,y+5,x+15,y+15,FACE); ring(g,x+5,y+5,10,ink);
                g.fill(x+8,y+8,x+10,y+12,ink); g.fill(x+11,y+10,x+12,y+12,ink);
            }
            case TURN -> {
                g.fill(x+3,y+3,x+12,y+5,ink); g.fill(x+2,y+4,x+4,y+12,ink);
                g.fill(x+3,y+11,x+8,y+13,ink); g.fill(x+11,y+4,x+13,y+10,ink);
                for (int i=0; i<4; i++) g.fill(x+9+i,y+8+i,x+16-i,y+9+i,ink);
            }
            case SIDE -> {
                ring(g,x+1,y+1,14,ink);
                write(g,direction(m),x+5,y+4,10,ink);
            }
            case LESS, MORE, FEWER, EXTRA -> {
                g.fill(x+3,y+7,x+13,y+9,ink);
                if (t == Tool.MORE || t == Tool.EXTRA) g.fill(x+7,y+3,x+9,y+13,ink);
            }
            case BILL -> {
                ring(g,x+1,y+2,13,ink); g.fill(x+5,y+1,x+10,y+4,GOLD);
                for (int i=5; i<13; i+=3) {
                    g.fill(x+4,y+i,x+5,y+i+1,ink); g.fill(x+7,y+i,x+12,y+i+1,ink);
                }
            }
            case BUILD -> {
                for (int i=0; i<5; i++) g.fill(x+1+i,y+7+i,x+3+i,y+9+i,ink);
                for (int i=0; i<9; i++) g.fill(x+5+i,y+11-i,x+7+i,y+13-i,ink);
            }
            case BACK -> {
                for (int i=0; i<5; i++) g.fill(x+2+i,y+6-i,x+3+i,y+7+i,ink);
                g.fill(x+7,y+5,x+13,y+7,ink); g.fill(x+12,y+6,x+14,y+12,ink);
                g.fill(x+5,y+11,x+13,y+13,ink);
            }
            case END -> {
                for (int i=0;i<10;i++) {
                    g.fill(x+3+i,y+3+i,x+5+i,y+5+i,ink);
                    g.fill(x+3+i,y+12-i,x+5+i,y+14-i,ink);
                }
            }
        }
    }
}
