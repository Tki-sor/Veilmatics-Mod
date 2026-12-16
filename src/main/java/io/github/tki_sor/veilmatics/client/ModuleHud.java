package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;
import static io.github.tki_sor.veilmatics.client.WorkshopDock.protect;

import io.github.tki_sor.veilmatics.client.WorkshopDock.Button;
import io.github.tki_sor.veilmatics.client.WorkshopDock.Layout;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// The module rail replaces the route rail while editing. Picking and drawing
/// use the same coordinates, even if the native armour / mount HUD changes.
final class ModuleHud {
    private static final int DARK = 0xe6101e26, FACE = 0xf3243946, TEAL = 0xff73ebcd, QUIET = 0xff8299a3;
    private static final int GOLD = 0xffffc073, WHITE = 0xffe9f2ee, RED = 0xffff8b72;
    private static final int BUTTON = 24;
    private static Report pressed;
    private static Layout pressedLayout;

    private ModuleHud() {}

    static void firstPage() { pressed = null; }

    enum Tool {
        MODULE, TURN, SIDE, LESS, MORE, BILL, BUILD, BACK, END;

        private boolean enabled(ModulePlanner m) {
            if (this == MODULE) return m == null || !m.busy();
            if (this == END) return true;
            if (m == null || m.busy()) return false;
            if (this == BACK || this == BILL) return true;
            if (m.source == null) return false;
            return switch (this) {
                case LESS -> m.gap > 0;
                case MORE -> m.gap < 32;
                case BUILD -> m.canBuild();
                default -> true;
            };
        }

        /// Leave the main floor clear when the preview strides down the
        /// screen. The trigger never chases the cursor or the moving ghost.
        Button button(Layout l) {
            boolean compact = compact(l);
            int slot = switch (this) {
                case MODULE -> 0;
                case TURN -> 1;
                case BILL -> compact ? 2 : 3;
                case SIDE -> compact ? 3 : 2;
                case LESS -> 4;
                case MORE -> 5;
                case END -> 6;
                case BACK -> 7;
                case BUILD -> 8;
            };
            int columns = compact ? 3 : 2;
            return l.panel(4 + slot % columns * 25, 55 + slot / columns * 25,
                    this == BUILD && !compact ? 49 : BUTTON, BUTTON);
        }

        private Component label(ModulePlanner m) {
            KeyMapping key = switch (this) {
                case MODULE -> ClientEntry.MODULE;
                case TURN -> ClientEntry.AXIS;
                case LESS -> ClientEntry.DECREASE;
                case MORE -> ClientEntry.INCREASE;
                case SIDE, BILL -> null;
                case BUILD -> ClientEntry.CONFIRM;
                case BACK -> ClientEntry.UNDO;
                case END -> ClientEntry.CLEAR;
            };
            if (this == MODULE && m != null) return text("tool.shelf");
            if (this == BILL && m != null && m.source == null) return text("trial.last");
            Component title = text("tool." + name().toLowerCase(Locale.ROOT));
            if (this == TURN && m != null && m.pivot() >= 0)
                title = text(m.repeating() ? "atlas.pivot.row" : "atlas.pivot.turn",
                        m.source.cells().get(m.pivot()).shape().getBlock().getName());
            if (this == SIDE && m != null) title = title.copy().append(" · ").append(direction(m));
            return key != null && !key.isUnbound() ? title.copy().append("   [").append(key.getTranslatedKeyMessage()).append("]") : title;
        }
    }

    private static final Tool[] TOOLS = Tool.values();

    private static boolean compact(Layout l) {
        return l.height() - Math.max(59, l.statusHeight()) < 218;
    }

    private static Button launcher(Layout l) {
        return l.panel(l.start()-27, l.base(), BUTTON, BUTTON);
    }

    static Button annotation(Layout l) {
        int width = Math.clamp(l.width()/2 - 10, 148, 218);
        return l.panel(4, compact(l) ? 132 : 182, width, 31);
    }

    private static Tool over(Layout l, double x, double y) {
        if (!l.plan() || ModulePlanner.measuring()) return null;
        if (!ModulePlanner.active()) return launcher(l).hit(x,y) ? Tool.MODULE : null;
        for (var tool : TOOLS) if (tool.button(l).hit(x,y)) return tool;
        return null;
    }

    static boolean click(Layout l, double x, double y) {
        var t = over(l, x, y);
        if (t == null) return false;
        var m = ModulePlanner.current();
        pressed = null;
        if (t == Tool.MODULE && m == null) ModulePlanner.toggle();
        else if (t.enabled(m)) {
            switch (t) {
                case MODULE -> ModuleShelfScreen.open(m);
                case TURN -> m.rotate();
                case SIDE -> m.side();
                case LESS, MORE -> m.pitch(t == Tool.LESS ? -1 : 1);
                case BILL -> ModuleLedgerScreen.open(m);
                case BUILD -> { pressed = m.review; pressedLayout = l; }
                case BACK -> m.back();
                case END -> ModulePlanner.close();
            }
        }
        return true;
    }

    static void release() {
        var before = pressed;
        pressed = null;
        var m = ModulePlanner.current();
        if (before == null || m == null || before != m.review || !WorkshopDock.visible()) return;
        var window = Minecraft.getInstance().getWindow();
        var l = WorkshopDock.current(window.getGuiScaledWidth(), window.getGuiScaledHeight());
        if (l.equals(pressedLayout) && over(l, CameraController.cursorX(), CameraController.cursorY()) == Tool.BUILD)
            m.build();
    }

    /// Ignore *only* the folding rail from the last drawn frame. View
    /// controls, the hotbar and other visible panels stay protected.
    static boolean withdrawn(Layout l, Button b) {
        if (!l.plan() || !ModulePlanner.measuring()) return false;
        if (annotation(l).equals(b)) return true;
        for (var tool : TOOLS) if (tool.button(l).equals(b)) return true;
        return false;
    }

    static Button ruler(Layout l, int mouseX, int mouseY, int textWidth) {
        int width = Math.clamp(textWidth + 12, 44, l.width() - 8);
        int top = Math.min(55, l.height() - 70);
        int bottom = Math.max(top, l.height() - Math.max(59, l.statusHeight()) - 20);
        int y = mouseY - 29;
        if (y < top) y = mouseY + 13;
        int x = Math.clamp(mouseX - width / 2, 4, l.width() - width - 4);
        if (y > bottom && mouseY < bottom + 25)
            x = mouseX >= l.width() / 2 ? Math.max(4, mouseX - width - 14)
                    : Math.min(mouseX + 14, l.width() - width - 4);
        return l.panel(x, Math.clamp(y, top, bottom), width, 17);
    }

    private static void tape(GuiGraphicsExtractor g, Layout l, ModulePlanner m) {
        BlockPos a = m.origin, b = m.pointer;
        if (a == null || b == null || !CameraController.worldPointer()) return;
        var label = area(a,b);
        int color = ModuleSpan.allowed((long)b.getX() - a.getX(), (long)b.getY() - a.getY(),
                (long)b.getZ() - a.getZ()) ? TEAL : RED;
        var tag = ruler(l, (int)CameraController.cursorX(), (int)CameraController.cursorY(),
                Minecraft.getInstance().font.width(label));
        block(g,tag,DARK,color);
        write(g,label,tag.x()+6,tag.y()+4,tag.w()-12,color);
    }

    static boolean draw(GuiGraphicsExtractor g, Layout l) {
        if (!l.plan()) return false;
        var m = ModulePlanner.current();
        if (m != null && ModulePlanner.measuring()) {
            tape(g,l,m);
            return true;
        }
        var hover = over(l, CameraController.cursorX(), CameraController.cursorY());
        for (var t : TOOLS) {
            if (t != Tool.MODULE && m == null) break;
            Button b = m == null ? launcher(l) : t.button(l);
            protect(b);
            int hue = t == Tool.MODULE && m != null ? TEAL : !t.enabled(m) ? QUIET
                    : t == Tool.BUILD ? TEAL : t == Tool.END ? RED : t == Tool.SIDE || t == Tool.TURN ? GOLD : WHITE;
            boolean ready = t == Tool.BUILD && m != null && m.canBuild();
            int face = pressed != null && ready ? 0xff34675e : t == hover ? FACE
                    : ready ? 0xed174539 : t == Tool.MODULE && m != null ? 0xf41a4147 : DARK;
            block(g, b, face, t == hover || ready || t == Tool.MODULE ? hue : 0);
            icon(g, t, b.x()+(b.w()-16)/2, b.y()+4, hue, m);
        }
        if (m != null) {
            summary(g, l, m, hover);
        } else if (hover == Tool.MODULE) {
            var label = hover.label(null);
            int width = Math.clamp(Minecraft.getInstance().font.width(label)+12, 80, Math.min(192,l.width()-8));
            var tip = l.panel(launcher(l).x(), l.base()-20, width, 18);
            protect(tip);
            block(g, tip, DARK, TEAL);
            write(g,label,tip.x()+6,tip.y()+5,tip.w()-12,TEAL);
        }
        return m != null;
    }

    private static Component direction(ModulePlanner m) {
        return text("side." + m.repeat.getSerializedName());
    }

    private static Component area(BlockPos a, BlockPos b) {
        return Component.literal((Math.abs(a.getX() - b.getX()) + 1) + "×"
                + (Math.abs(a.getZ() - b.getZ()) + 1) + "   Y" + Math.min(a.getY(),b.getY())
                + (a.getY() == b.getY() ? "" : "–" + Math.max(a.getY(),b.getY())));
    }

    private static void summary(GuiGraphicsExtractor g, Layout l, ModulePlanner m, Tool hover) {
        var zone = annotation(l);
        int x = zone.x(), y = zone.y(), width = zone.w();
        protect(zone);
        var receipt = m.receipt();
        if (receipt != null) {
            block(g,zone,DARK,TEAL);
            write(g,text("accepted",m.built,receipt.cells().size()),x+6,y+5,width-12,WHITE);
            var detail = hover == null || hover == Tool.BUILD
                    ? text("coupled",count(receipt,true),count(receipt,false)) : hover.label(m);
            write(g,detail,x+6,y+17,width-12,TEAL);
            return;
        }
        BlockPos p = m.anchor();
        var r = m.review != null && !m.review.cells().isEmpty() ? m.review : m.source;
        ModuleIssue issue = m.notice != null ? m.notice : m.review != null ? m.review.issue() : ModuleIssue.CLEAR;
        int hue = switch (issue) {
            case CLEAR -> m.busy() ? QUIET : TEAL;
            case RANGE, STOCK -> GOLD;
            default -> RED;
        };
        block(g,zone,DARK,hue);
        Component line = text("select", CameraController.layer());
        Component note = text("first");
        if (m.origin != null && p != null) {
            line = area(m.origin, p);
            note = text("second");
        }
        if (r != null) {
            var span = r.span().turn(m.turns);
            line = Component.literal(span.width()+"×"+span.depth()+" · Y"+(p == null ? "?" : p.getY())
                    +" · "+m.turns*90+"°   ").append(direction(m)).append(" +"+m.gap);
            note = m.pinned == null ? text("pin") : m.review == null ? text("assess")
                    : text("fits", m.built, count(r,false), count(r,true));
        }
        if (m.busy()) note = text("working");
        else if (issue != ModuleIssue.CLEAR) {
            note = Component.translatable(issue.title());
            if (issue == ModuleIssue.STOCK && r != null) {
                for (var part : r.parts()) {
                    int deficit = part.count() - part.held();
                    if (deficit > 0) {
                        note = note.copy().append(" · ").append(Item.byId(part.item()).getDefaultInstance().getHoverName()).append(" ×"+deficit);
                        break;
                    }
                }
            } else if (m.problem != null) note = note.copy().append("  " + m.problem.toShortString());
            if (m.repeating()) note = text("next_site",note);
        }
        var bottleneck = m.highlight();
        if (bottleneck != null && !m.busy() && m.review != null && issue == ModuleIssue.CLEAR) {
            hue = GOLD;
            String lane = bottleneck.shared() ? "feed.pool_overlay" : bottleneck.outlet() ? "feed.out_overlay" : "feed.overlay";
            note = text(lane, EngineeringUnits.perMinute(bottleneck.ceilingMilli()/1000d));
        }
        Component tag = r == null || r.watts() == 0 ? Component.empty()
                : text("rated", EngineeringUnits.power(r.watts()));
        var pegged = m.pegged();
        if (m.pivot() >= 0 && pegged == null && p != null) {
            var part = m.source.cells().get(m.pivot()).shape().getBlock();
            var hit = p.offset(m.pivotOffset());
            line = text("atlas.pivot.name",part.getName(),hit.getY(),m.turns*90);
            if (m.pinned == null && !m.busy() && issue == ModuleIssue.CLEAR)
                note = text("atlas.pivot.free");
        }
        if (pegged != null) {
            var part = m.source.cells().get(m.peg()).shape().getBlock();
            line = text("atlas.peg",part.getName(),pegged.toShortString());
            tag = text(m.sourcePeg() ? "atlas.source" : "atlas.site");
        }
        var font = Minecraft.getInstance().font;
        int right = font.width(tag);
        if (pegged == null && right + font.width(line) > width-14 && !tag.getString().isEmpty()) {
            tag = Component.literal(EngineeringUnits.power(r.watts()));
            right = font.width(tag);
        }
        right = Math.min(width/3, right);
        write(g, line, x+6, y+5, width-14-right, WHITE);
        write(g, tag, x+width-6-right, y+5, right, GOLD);
        if (hover != null && (hover != Tool.BUILD || m.canBuild())) {
            note = hover.label(m);
            hue = hover.enabled(m) ? TEAL : QUIET;
        }
        int left = x+6;
        if (m.kits()) {
            int sealed = m.review == null ? 0 : m.review.boxed();
            var use = sealed > 0 ? text("cases.ready",sealed) : text("cases.none");
            int n = Math.min(width/3, font.width(use) + 8);
            block(g,l.panel(left-1,y+15,n,13),0xff2b4849,0xff547575);
            write(g,use,left+2,y+17,n-4,TEAL);
            left += n+4;
        }
        write(g,note,left,y+17,x+width-6-left,hue);
    }

    static int count(Report r, boolean connected) {
        int count = 0;
        for (var cell : r.cells()) count += Integer.bitCount(connected ? cell.joined() : cell.pending());
        return count;
    }

    private static void block(GuiGraphicsExtractor g, Button b, int face, int hue) {
        int x = b.x(), y = b.y(), w = b.w(), h = b.h();
        g.fill(x+1,y,x+w-1,y+h,face);
        g.fill(x,y+2,x+1,y+h-2,face);
        g.fill(x+w-1,y+2,x+w,y+h-2,face);
        g.fill(x+2,y,x+w-2,y+1,0x84546972);
        if (hue != 0) g.fill(x+2,y+h-2,x+(w > 24 ? 16 : 8),y+h-1,hue);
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
            case MODULE -> {
                if (m != null) {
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
            case LESS, MORE -> {
                g.fill(x+3,y+7,x+13,y+9,ink);
                if (t == Tool.MORE) g.fill(x+7,y+3,x+9,y+13,ink);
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
