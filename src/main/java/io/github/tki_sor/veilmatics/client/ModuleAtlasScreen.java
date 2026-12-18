package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.processscene.AssemblyDrawingBench;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ConduitBlock;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Both leaves use the same cell keys. Never sample surrounding blocks on
/// the client: a preview is the server's last quote, not a new survey or a
/// claim about the current site. Only "resurvey" sends a new request.
final class ModuleAtlasScreen extends Screen implements WorkshopSurface {
    private static final int W = 308, H = 228, MAP = 170, LEFT = 8, TOP = 26;
    private static final int SOURCE = 1, SITE = 2, EXIT = 3, DOWN = 4, UP = 5, MARK = 6;
    private static final int BASE = 7, CAP = 8, SINGLE = 9, ALL = 10, APPLY = 11;
    private static final int ISSUE = 12, OPEN = 13, JOIN = 14, FACE = 15, PIVOT = 21, CELL = 22, ASSEMBLY = -1;
    private static final int ROW = CELL + ModuleSpan.CELLS;
    private static final int RAIL = 21, HEADING = 16;
    private static final Rotation[] TURNS = Rotation.values();
    private static final Direction[] SIDES = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN
    };
    private static final int INK = 0xff101c22, PAPER = 0xff18272e, RIM = 0xff395565, FOCUS = 0xff264250;
    private static final int WHITE = 0xffe6eee9, PALE = 0xffa2bbc4, DIM = 0xff6a858c;
    private static final int MINT = 0xff69e0bc, BLUE = 0xff8ecff2, GOLD = 0xffffc079, RED = 0xffff9872;
    private final ModuleLedgerScreen parent;
    private final ModulePlanner planner;
    private final Report survey, quote;
    private final boolean comparison, editable, assembly;
    private final int[] addresses, quantities, counts = new int[3];
    private final ItemStack[] icons;
    private final int[] faults;
    private final int levelStep, levelY;
    private Report sheet;
    private ModulePlot plot;
    private int floor, bottom, top, pitch, left, north, pressed;
    private int selected = -1, sweep = -1;
    private boolean pending, failed;

    ModuleAtlasScreen(ModuleLedgerScreen parent, ModulePlanner planner, Report survey, Report quote) {
        super(word("tab"));
        this.parent = parent;
        this.planner = planner;
        this.survey = survey;
        this.quote = quote;
        assembly = AssemblyDrawingBench.supports(survey);
        editable = planner.mayNarrow(survey);
        comparison = quote.action() == Action.REVIEW && quote.ticket() == survey.ticket()
                && quote.cells().size() == survey.cells().size() && quote.span().equals(survey.span());
        var span = survey.span();
        addresses = new int[1 + span.pack(span.x(),span.y(),span.z())];
        quantities = new int[span.height()];
        faults = new int[span.height()];
        levelStep = Math.min(23, (MAP-HEADING-4)/span.height());
        levelY = TOP+HEADING+(MAP-HEADING-levelStep*span.height())/2;
        top = span.height()-1;
        icons = new ItemStack[survey.cells().size()];
        var plan = new ModulePlot(span,0);
        for (int index = 0; index < icons.length; index++) {
            var cell = survey.cells().get(index);
            addresses[cell.key()] = index+1;
            quantities[plan.floor(cell.key())]++;
            icons[index] = cell.shape().getBlock().asItem().getDefaultInstance();
            if (icons[index].isEmpty() && !cell.runs().isEmpty())
                icons[index] = cell.runs().getFirst().kind().item().getDefaultInstance();
        }
        leaf(comparison && !planner.sourcePeg());
        int old = planner.peg() >= 0 ? planner.peg() : counts[0] == 0 ? planner.pivot() : -1;
        if (old >= 0 && old < icons.length) select(old);
        else if (counts[0] > 0) next(ISSUE);
        else layer(0);
    }

    private static Component word(String id, Object... values) {
        return text("atlas." + id,values);
    }

    private static boolean matches(Ink ink, int kind) {
        return switch (kind) {
            case ISSUE -> ink.issue() != ModuleIssue.CLEAR || ink.conflict() != 0;
            case OPEN -> ink.pending() != 0;
            case JOIN -> ink.joined() != 0;
            default -> false;
        };
    }

    private static int shade(int kind) {
        return switch (kind) {
            case ISSUE -> RED;
            case OPEN -> GOLD;
            case JOIN -> MINT;
            default -> DIM;
        };
    }

    private static int seal(Ink cell, Direction side) {
        int bit = 1 << side.ordinal();
        return (cell.conflict() & bit) != 0 ? ISSUE : (cell.joined() & bit) != 0 ? JOIN
                : (cell.pending() & bit) != 0 ? OPEN : 0;
    }

    private static String label(int kind) {
        return switch (kind) {
            case ISSUE -> "issue";
            case OPEN -> "open";
            case JOIN -> "joined";
            default -> "none";
        };
    }

    private void leaf(boolean preview) {
        sheet = preview && comparison ? quote : survey;
        plot = new ModulePlot(sheet.span(),sheet == survey ? 0 : sheet.turns());
        int inset = plot.floors() == 1 ? 0 : RAIL+3;
        pitch = Math.min(24,Math.min((MAP-inset-6)/plot.width(),(MAP-HEADING-6)/plot.depth()));
        left = LEFT+inset+(MAP-inset-pitch*plot.width())/2;
        north = TOP+HEADING+(MAP-HEADING-pitch*plot.depth())/2;
        java.util.Arrays.fill(counts,0);
        java.util.Arrays.fill(faults,0);
        for (var cell : sheet.cells()) {
            if (matches(cell,ISSUE)) {
                counts[0]++;
                faults[plot.floor(cell.key())]++;
            }
            counts[1] += Integer.bitCount(cell.pending());
            counts[2] += Integer.bitCount(cell.joined());
        }
    }

    private void select(int index) {
        selected = index;
        floor = plot.floor(sheet.cells().get(index).key());
    }

    private void next(int kind) {
        for (int i = 1; i <= icons.length; i++) {
            int probe = (selected+i)%icons.length;
            if (matches(sheet.cells().get(probe),kind)) { select(probe); return; }
        }
    }

    /// Keep the pointer in the same shaft, if possible. Do not jump to
    /// a different building just because the player moved up a floor.
    private void layer(int index) {
        floor = Math.clamp(index,0,plot.floors()-1);
        if (selected >= 0) {
            int key = sheet.cells().get(selected).key();
            int stored = addresses[plot.key(plot.column(key),floor,plot.row(key))];
            if (stored > 0) { select(stored-1); return; }
        }
        selected = -1;
        for (int i = 0; i < icons.length; i++) {
            var ink = sheet.cells().get(i);
            if (plot.floor(ink.key()) == floor) { select(i); return; }
        }
    }

    private boolean dragging() { return editable && pressed >= ROW && sweep >= 0 && sweep != pressed-ROW; }
    private int low() { return dragging() ? Math.min(pressed-ROW,sweep) : bottom; }
    private int high() { return dragging() ? Math.max(pressed-ROW,sweep) : top; }
    private boolean cropped() { return low() > 0 || high()+1 < plot.floors(); }
    private boolean excluded(int layer) { return layer < low() || layer > high(); }

    private int kept() {
        int n = 0;
        for (int i = low(); i <= high(); i++) n += quantities[i];
        return n;
    }

    private boolean canMark() {
        return selected >= 0 && (sheet != survey || planner.origin != null || planner.anchor() != null);
    }

    private boolean allowed(int button) {
        if (button == EXIT) return !pending;
        if (pending) return false;
        return switch (button) {
            case SITE -> comparison;
            case ASSEMBLY -> assembly && !cropped();
            case DOWN -> floor > 0;
            case UP -> floor+1 < plot.floors();
            case MARK -> canMark();
            case PIVOT -> selected >= 0 && !cropped() && !planner.busy();
            case BASE, CAP, SINGLE, ALL -> editable;
            case APPLY -> editable && planner.mayNarrow(survey) && kept() > 0
                    && (bottom > 0 || top < plot.floors()-1);
            case ISSUE, OPEN, JOIN -> !cropped() && counts[button-ISSUE] > 0;
            default -> button == SOURCE || button >= CELL;
        };
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX-(width-W)/2, y = mouseY-(height-H)/2;
        if (y >= 4 && y < 23) {
            if (assembly && x >= 140 && x < 179) return ASSEMBLY;
            if (x >= 182 && x < 226) return SOURCE;
            if (x >= 228 && x < 272) return SITE;
            if (x >= 275 && x < 300) return EXIT;
        }
        if (plot.floors() > 1 && x >= LEFT+1 && x < LEFT+RAIL && y >= levelY
                && y < levelY+levelStep*plot.floors())
            return ROW+plot.floors()-1-(int)(y-levelY)/levelStep;
        if (x >= left && y >= north && x < left+pitch*plot.width() && y < north+pitch*plot.depth()) {
            int slot = addresses[plot.key((int)(x-left)/pitch,floor,(int)(y-north)/pitch)];
            return slot == 0 ? 0 : CELL+slot-1;
        }
        if (x >= 183 && x < 300) {
            if (selected >= 0 && y >= 67 && y < 85) return FACE+(int)(x-183)*6/117;
            if (!cropped() && y >= 88 && y < 118 && (x-183)%39 < 38) return ISSUE+(int)(x-183)/39;
            if (editable && x != 241) {
                if (y >= 139 && y < 157) return x < 241 ? BASE : CAP;
                if (y >= 159 && y < 177) return x < 241 ? SINGLE : ALL;
            }
        }
        if (y >= 200 && y < 220) {
            if (x >= 8 && x < 29) return DOWN;
            if (x >= 59 && x < 80) return UP;
            if (x >= 82 && x < 129) return PIVOT;
            if (x >= 131 && x < 178) return MARK;
            if (x >= 183 && x < 300) return editable ? APPLY : EXIT;
        }
        return 0;
    }

    private void activate(int which) {
        if (!allowed(which)) return;
        if (which >= ROW) { layer(which-ROW); return; }
        if (which >= CELL) { select(which-CELL); return; }
        switch (which) {
            case SOURCE, SITE -> leaf(which == SITE);
            case ASSEMBLY -> AssemblyDrawingBench.open(this,survey,sheet,selected,
                    ()->planner==ModulePlanner.current()&&planner.source==survey);
            case DOWN -> layer(floor-1);
            case UP -> layer(floor+1);
            case PIVOT -> {
                if (planner.pivot(survey,selected)) Minecraft.getInstance().gui.setScreen(null);
            }
            case MARK -> {
                planner.peg(survey,selected,sheet==survey,sheet.pin());
                Minecraft.getInstance().gui.setScreen(null);
            }
            case BASE -> { bottom = floor; top = Math.max(top,bottom); failed = false; }
            case CAP -> { top = floor; bottom = Math.min(bottom,top); failed = false; }
            case SINGLE -> { bottom = top = floor; failed = false; }
            case ALL -> { bottom = 0; top = plot.floors()-1; failed = false; }
            case APPLY -> {
                planner.narrow(survey,bottom,top);
                pending = planner.busy();
            }
            case ISSUE, OPEN, JOIN -> next(which);
            case EXIT -> onClose();
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (planner != ModulePlanner.current() || planner.source != survey) {
            Minecraft.getInstance().gui.setScreen(null);
        } else if (pending && !planner.busy()) {
            pending = false;
            failed = true;
        }
    }

    @Override public void onClose() {
        if (!pending) Minecraft.getInstance().gui.setScreen(
                planner == ModulePlanner.current() && planner.source == survey ? parent : null);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event,twice);
        int button = hit(event.x(),event.y());
        sweep = -1;
        pressed = allowed(button) ? button : 0;
        return true;
    }

    /// Layer drags are tentative until release inside the rail. Leaving
    /// the rail cancels the sweep without changing a single world block.
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (pressed < ROW || !editable) return super.mouseDragged(event,dx,dy);
        int over = hit(event.x(),event.y());
        sweep = over >= ROW ? over-ROW : -1;
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse()) return super.mouseReleased(event);
        int button = pressed, over = hit(event.x(),event.y());
        pressed = 0;
        sweep = -1;
        if (button >= ROW && over >= ROW && editable && button != over && !pending) {
            bottom = Math.min(button,over)-ROW;
            top = Math.max(button,over)-ROW;
            failed = false;
            layer(over-ROW);
        } else if (button != 0 && button == over) activate(button);
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return super.mouseScrolled(x,y,dx,dy);
        pressed = 0;
        activate(dy > 0 ? UP : DOWN);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (Minecraft.getInstance().options.keyInventory.matches(e)) { onClose(); return true; }
        int button = switch (e.key()) {
            case InputConstants.KEY_LEFT -> SOURCE;
            case InputConstants.KEY_RIGHT -> SITE;
            case InputConstants.KEY_UP -> UP;
            case InputConstants.KEY_DOWN -> DOWN;
            case InputConstants.KEY_SPACE -> SINGLE;
            case InputConstants.KEY_TAB -> counts[0] > 0 ? ISSUE : counts[1] > 0 ? OPEN : JOIN;
            default -> 0;
        };
        if (button == 0) return super.keyPressed(e);
        pressed = 0;
        if (!e.repeat() || button == UP || button == DOWN) activate(button);
        return true;
    }

    private void button(GuiGraphicsExtractor g, int action, int hover, Component name, int x, int y, int w, int h) {
        boolean enabled = allowed(action);
        boolean current = action == SOURCE && sheet == survey || action == SITE && sheet != survey
                || action == PIVOT && selected >= 0 && selected == planner.pivot();
        boolean active = enabled && action == hover;
        int ink = !enabled ? DIM : current || action == APPLY ? MINT : active ? GOLD : WHITE;
        g.fill(x,y,x+w,y+h,active ? FOCUS : current ? 0xff1b3b40 : PAPER);
        g.fill(x,y+h-2,x+w,y+h,active || current || action==APPLY && enabled ? ink : RIM);
        int offset = Math.max(2,(w-font.width(name))/2);
        WorkshopHud.text(g,name,x+offset,y+(h-10)/2+(pressed == action && active ? 1 : 0),w-4,ink);
    }

    private static void stroke(GuiGraphicsExtractor g, int x, int y, int w, int color) {
        g.fill(x,y,x+w,y+1,color);
        g.fill(x,y+w-1,x+w,y+w,color);
        g.fill(x,y+1,x+1,y+w-1,color);
        g.fill(x+w-1,y+1,x+w,y+w-1,color);
    }

    /// The tabs are the actual masks, already rotated by the server.
    /// Internal facing marks are separate and never imply an open port.
    private void markPort(GuiGraphicsExtractor g, int x, int y, Direction side, int color) {
        int m = pitch/2, d = pitch < 10 ? 1 : 2;
        switch (side) {
            case NORTH -> g.fill(x+m-d,y,x+m+d,y+d,color);
            case SOUTH -> g.fill(x+m-d,y+pitch-d,x+m+d,y+pitch,color);
            case WEST -> g.fill(x,y+m-d,x+d,y+m+d,color);
            case EAST -> g.fill(x+pitch-d,y+m-d,x+pitch,y+m+d,color);
            case UP -> g.fill(x+1,y+1,x+1+d,y+1+d,color);
            case DOWN -> g.fill(x+pitch-d-1,y+pitch-d-1,x+pitch-1,y+pitch-1,color);
        }
    }

    private void tile(GuiGraphicsExtractor g, int x, int y, int i, boolean hover) {
        var ink = sheet.cells().get(i);
        boolean issue = !cropped() && matches(ink,ISSUE);
        int inkColor = cropped() ? excluded(floor) ? DIM : BLUE
                : issue ? RED : ink.pending() != 0 ? GOLD : ink.joined() != 0 ? MINT : BLUE;
        boolean picked = selected == i;
        g.fill(x+1,y+1,x+pitch,y+pitch,issue ? 0xff71382d : picked || hover ? 0xff355363 : 0xff213542);
        if (!HydroTile.draw(g,ink.shape(),x,y,pitch,inkColor)) {
            if (pitch >= 19 && !icons[i].isEmpty()) g.item(icons[i],x+(pitch-16)/2,y+(pitch-16)/2);
            else {
                int pad = pitch >= 10 ? 3 : 2;
                g.fill(x+pad,y+pad,x+pitch+1-pad,y+pitch+1-pad,inkColor);
            }
        }
        var face = ink.shape().getValueOrElse(BlockStateProperties.HORIZONTAL_FACING,HydroTile.mount(ink.shape()));
        if (face != null && pitch >= 9) markPort(g,x,y,face,PALE);
        if (issue) {
            stroke(g,x,y,pitch,RED);
            if (pitch >= 13) {
                g.fill(x+2,y+2,x+8,y+8,0xff4c1d19);
                for (int j=0;j<4;j++) {
                    g.fill(x+3+j,y+3+j,x+4+j,y+4+j,RED);
                    g.fill(x+6-j,y+3+j,x+7-j,y+4+j,RED);
                }
            }
        }
        if (planner.pivot() == i && pitch >= 4) {
            int size = Math.max(2, Math.min(5, pitch/3));
            int dx = x+pitch-size-1, dy = y+1;
            g.fill(dx-1,dy-1,dx+size+1,dy+size+1,INK);
            g.fill(dx,dy,dx+size,dy+size,GOLD);
            if (size >= 4) g.fill(dx+1,dy+1,dx+size-1,dy+size-1,INK);
        }
        if (picked || hover) {
            int color = hover ? WHITE : BLUE;
            if (!issue) stroke(g,x,y,pitch,color);
            int cap = Math.min(5,Math.max(2,pitch/3));
            for (int a=0;a<2;a++) for (int b=0;b<2;b++) {
                int i0 = x+a*(pitch-cap), j0 = y+b*(pitch-cap);
                g.fill(i0,y+b*(pitch-1),i0+cap,y+b*(pitch-1)+1,color);
                g.fill(x+a*(pitch-1),j0,x+a*(pitch-1)+1,j0+cap,color);
            }
        }
        if (!cropped() && (ink.pending() | ink.joined() | ink.conflict()) != 0)
            for (var side : SIDES) {
                int kind = seal(ink,side);
                if (kind != 0) markPort(g,x,y,side,shade(kind));
            }
    }

    private void paper(GuiGraphicsExtractor g, int x, int y, int hover) {
        int baseX = x+left, baseY = y+north;
        var tint = excluded(floor) ? 0xff241d21 : 0xff0a151e;
        g.fill(x+LEFT,y+TOP,x+LEFT+MAP,y+TOP+MAP,tint);
        int endX = baseX+pitch*plot.width(), endY = baseY+pitch*plot.depth();
        for (int i = 0; i <= plot.width(); i++)
            g.fill(baseX+i*pitch,baseY,baseX+i*pitch+1,endY+1,(i&3)==0 ? RIM : PAPER);
        for (int i = 0; i <= plot.depth(); i++)
            g.fill(baseX,baseY+i*pitch,endX+1,baseY+i*pitch+1,(i&3)==0 ? RIM : PAPER);
        for (int i = 0; i < icons.length; i++) {
            int key = sheet.cells().get(i).key();
            if (plot.floor(key) != floor) continue;
            tile(g,baseX+plot.column(key)*pitch,baseY+plot.row(key)*pitch,i,hover == CELL+i);
        }
        if (excluded(floor)) g.fill(baseX,baseY,endX+1,endY+1,0x72161019);
        g.text(font,word("north"),x+13,y+TOP+4,PALE,false);
        var pin = sheet == survey ? planner.origin : sheet.pin();
        int yLevel = plot.y(floor)+(pin == null ? 0 : pin.getY());
        var level = Component.literal((pin == null ? "ΔY " : "Y ")+yLevel);
        WorkshopHud.text(g,level,x+54,y+TOP+4,33,excluded(floor) ? RED : BLUE);
        var count = excluded(floor) ? word("excluded") : word("cells",quantities[floor]);
        int size = Math.min(85,font.width(count));
        WorkshopHud.text(g,count,x+LEFT+MAP-5-size,y+TOP+4,size,excluded(floor) ? RED : PALE);
        g.fill(x+11,y+TOP+HEADING-2,x+LEFT+MAP-3,y+TOP+HEADING-1,PAPER);
        if (plot.floors() > 1) drawRail(g,x+LEFT+1,y+levelY,hover);
        if (endY+16 <= y+TOP+MAP && selected >= 0 && !excluded(floor))
            WorkshopHud.text(g,word("choose"),x+LEFT+RAIL+6,y+TOP+MAP-14,MAP-RAIL-10,DIM);
    }

    private void drawRail(GuiGraphicsExtractor g, int x, int y, int hover) {
        for (int i = 0; i < plot.floors(); i++) {
            int at = y+(plot.floors()-i-1)*levelStep, h = levelStep-1;
            boolean active = hover == i+ROW && !pending;
            int bar = excluded(i) ? 0xff665354 : !cropped() && faults[i] > 0 ? RED
                    : quantities[i] > 0 ? MINT : RIM;
            int num = active ? WHITE : i == floor ? BLUE : excluded(i) ? DIM : PALE;
            g.fill(x,at,x+RAIL-1,at+h,active ? FOCUS : i == floor ? 0xff284557 : excluded(i) ? INK : PAPER);
            g.fill(x,at,x+3,at+h,bar);
            if (i == floor) g.fill(x+RAIL-3,at,x+RAIL-1,at+h,BLUE);
            var digit = Integer.toString(i+1);
            g.text(font,digit,x+3+(RAIL-6-font.width(digit))/2,at+Math.max(0,(h-8)/2),num,false);
        }
    }

    private Component name(int index) {
        var stamp = survey.cells().get(index);
        if (stamp.shape().getBlock() instanceof ConduitBlock && !stamp.runs().isEmpty())
            return word("loom",stamp.runs().size());
        return icons[index].isEmpty() ? sheet.cells().get(index).shape().getBlock().getName()
                : icons[index].getHoverName();
    }

    private Component coordinates(int index) {
        var offset = sheet.cells().get(index).offset(sheet.span(),TURNS[plot.turns()]);
        BlockPos pin = sheet == survey ? planner.origin : sheet.pin();
        var pos = pin == null ? offset : pin.offset(offset);
        return Component.literal((pin == null ? "Δ " : "") + pos.getX()+" / "+pos.getY()+" / "+pos.getZ());
    }

    private int roles(int index, Direction side) {
        return survey.cells().get(index).rolesOn(side,TURNS[plot.turns()]);
    }

    private Component status(Ink ink) {
        if (cropped()) return word(excluded(floor) ? "excluded" : "stale");
        if (ink.issue() != ModuleIssue.CLEAR) return Component.translatable(ink.issue().title());
        if (ink.conflict() != 0) return word("issue");
        if (ink.pending() != 0) return word("ports",Integer.bitCount(ink.pending()));
        if (ink.joined() != 0) return word("joined");
        return word("internal");
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int hover) {
        int i = hover >= CELL && hover < ROW ? hover-CELL : selected;
        g.fill(x+183,y+26,x+300,y+85,PAPER);
        if (i >= 0) {
            var ink = sheet.cells().get(i);
            if (!icons[i].isEmpty()) g.item(icons[i],x+186,y+30);
            WorkshopHud.text(g,name(i),x+206,y+29,91,WHITE);
            WorkshopHud.text(g,coordinates(i),x+206,y+42,91,PALE);
            WorkshopHud.text(g,status(ink),x+187,y+55,109,cropped() ? DIM : matches(ink,ISSUE) ? RED
                    : ink.pending()!=0 ? GOLD : ink.joined()!=0 ? MINT : PALE);
            for (int k=0; k<SIDES.length; k++) {
                int start = x+183+Math.ceilDiv(117*k,6);
                int end = x+183+Math.ceilDiv(117*(k+1),6)-1;
                var side = SIDES[k];
                var letter = Component.translatable("factory.veilmatics.side." + side.getSerializedName());
                int kind = cropped() ? 0 : seal(ink,side);
                boolean configured = roles(i,side) != 0 || hasLine(i,side);
                int color = kind!=0 ? shade(kind) : configured ? BLUE : DIM;
                g.fill(start,y+67,end,y+85,hover == FACE+k ? FOCUS : INK);
                g.fill(start,y+83,end,y+85,kind == 0 && !configured ? RIM : color);
                g.text(font,letter,(start+end-font.width(letter))/2,y+71,color,false);
            }
        } else {
            WorkshopHud.text(g,word("empty"),x+188,y+42,108,PALE);
            WorkshopHud.text(g,word("switch"),x+188,y+59,108,BLUE);
        }
        if (cropped()) {
            boolean empty = kept() == 0;
            g.fill(x+183,y+88,x+300,y+118,PAPER);
            WorkshopHud.text(g,word(empty ? "nothing" : "recap"),x+187,y+92,109,empty ? RED : GOLD);
            WorkshopHud.text(g,word(empty ? "wider" : "refresh"),x+187,y+105,109,PALE);
            return;
        }
        for (int k=0; k<3; k++) {
            int at = x+183+k*39, action = ISSUE+k;
            int ink = counts[k] > 0 ? shade(action) : DIM;
            g.fill(at,y+88,at+38,y+118,hover == action && allowed(action) ? FOCUS : PAPER);
            g.fill(at,y+88,at+38,y+90,ink);
            var title = word("all."+label(action));
            String total = String.valueOf(counts[k]);
            WorkshopHud.text(g,title,at+Math.max(2,(38-font.width(title))/2),y+93,34,ink);
            g.text(font,total,at+(38-font.width(total))/2,y+105,ink,false);
        }
    }

    private void trim(GuiGraphicsExtractor g, int x, int y, int hover) {
        if (!editable) {
            WorkshopHud.text(g,word("cells",quantities[floor]),x+187,y+127,110,BLUE);
            WorkshopHud.text(g,word("north"),x+187,y+144,110,PALE);
            WorkshopHud.text(g,word("seek"),x+187,y+161,110,PALE);
            WorkshopHud.text(g,word(plot.floors() == 1 ? "flat" : "fixed"),x+187,y+181,110,DIM);
            button(g,EXIT,hover,word("back"),x+183,y+200,117,20);
            return;
        }
        var title = low() == high() ? word("only",low()+1) : word("range",low()+1,high()+1);
        WorkshopHud.text(g,title,x+186,y+125,112,excluded(floor) ? RED : PALE);
        button(g,BASE,hover,word("base"),x+183,y+139,58,18);
        button(g,CAP,hover,word("cap"),x+242,y+139,58,18);
        button(g,SINGLE,hover,word("single"),x+183,y+159,58,18);
        button(g,ALL,hover,word("all"),x+242,y+159,58,18);
        Component count = failed && planner.notice != null ? Component.translatable(planner.notice.title())
                : word("kept",kept(),icons.length);
        WorkshopHud.text(g,count,x+186,y+183,111,failed || kept()==0 ? RED : BLUE);
        button(g,APPLY,hover,word(pending ? "waiting" : "apply"),x+183,y+200,117,20);
    }

    private boolean hasLine(int index, Direction face) {
        for (var p : survey.cells().get(index).runs())
            if ((p.rotate(TURNS[plot.turns()]).sides() & LoomPart.bit(face)) != 0) return true;
        return false;
    }

    private void lines(List<Component> tips, int index, Direction side) {
        int[] counts = new int[4];
        for (var kind : LoomPart.Kind.values()) {
            java.util.Arrays.fill(counts,0);
            for (var part : survey.cells().get(index).runs()) {
                if (part.kind() != kind) continue;
                if (side == null) counts[0]++;
                else {
                    var p = part.rotate(TURNS[plot.turns()]);
                    if (((p.sides() | p.blocked()) & LoomPart.bit(side)) != 0)
                        counts[(p.accepts(side) ? 1 : 0) + (p.sends(side) ? 2 : 0)]++;
                }
            }
            for (int m=0; m<4; m++) if (counts[m] != 0)
                tips.add(word("line"+(side == null ? "" : "."+m),
                        kind.item().getDefaultInstance().getHoverName(),counts[m]));
        }
    }

    private void hints(GuiGraphicsExtractor g, int hover) {
        List<Component> tips;
        if (hover >= ROW) {
            int row = hover-ROW;
            var lines = new ArrayList<Component>(3);
            lines.add(word("level",row+1,quantities[row]));
            if (!cropped() && faults[row] > 0) lines.add(word("faults",faults[row]));
            lines.add(word(editable ? "drag" : "jump"));
            tips = lines;
        } else if (hover >= CELL) {
            int i = hover-CELL;
            var cell = sheet.cells().get(i);
            var water = cropped() ? null : HydroTile.tip(cell.shape());
            var lines = new ArrayList<Component>();
            lines.add(name(i));
            lines.add(coordinates(i));
            if (water != null) lines.add(water);
            if (!survey.cells().get(i).runs().isEmpty()) lines(lines,i,null);
            lines.add(status(cell));
            tips = lines;
        } else if (hover == PIVOT) {
            if (cropped()) tips = List.of(word("pivot.recut"));
            else if (selected < 0) tips = List.of(word("pivot.choose"));
            else if (selected == planner.pivot()) tips = List.of(word("pivot.corner"));
            else tips = List.of(word("pivot.set",name(selected)),
                    word(planner.repeating() ? "pivot.next" : planner.pinned != null ? "pivot.fixed" : "pivot.free"));
        } else if (hover >= FACE && selected >= 0) {
            Direction side = SIDES[hover-FACE];
            int kind = seal(sheet.cells().get(selected),side);
            int bits = roles(selected,side);
            var lines = new ArrayList<Component>();
            var type = PortStencil.of(survey.cells().get(selected).shape());
            if (type != null && bits != 0) {
                var direction = Component.translatable("factory.veilmatics.side."+side.getSerializedName());
                for (var role : type.roles()) if ((bits & 1 << role.ordinal()) != 0)
                    lines.add(word("roles",direction,MachineRoleLabels.name(type,role)));
            }
            if (!survey.cells().get(selected).runs().isEmpty()) lines(lines,selected,side);
            lines.add(word(cropped() ? "stale" : "face."+label(kind)));
            tips = lines;
        } else if (hover >= ISSUE && hover <= JOIN)
            tips = List.of(word("number."+label(hover),counts[hover-ISSUE]),word("next"));
        else if (hover == MARK) tips = List.of(word(sheet == survey && planner.origin != null ? "at_source" : "at_site"));
        else if (hover == SITE) tips = List.of(word(comparison ? "preview" : "no_preview"));
        else if (hover == SOURCE) tips = List.of(word(planner.origin == null ? "archive" : "survey"));
        else if (hover == UP || hover == DOWN) tips = List.of(word("wheel"));
        else if (hover == APPLY && failed && planner.notice != null)
            tips = List.of(Component.translatable(planner.notice.title()),word("retained"));
        else if (hover == APPLY) tips = List.of(word("recut"),word("safety"));
        else if (hover >= BASE && hover <= ALL) tips = List.of(word("cut"));
        else return;
        g.setComponentTooltipForNextFrame(font,tips,g.mouseX(),g.mouseY());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2;
        int hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x88040c13);
        g.fill(x+4,y,x+W-4,y+H,INK);
        g.fill(x,y+4,x+4,y+H-4,INK);
        g.fill(x+W-4,y+4,x+W,y+H-4,INK);
        g.fill(x+5,y,x+58,y+2,BLUE);
        g.fill(x+59,y,x+W-5,y+1,RIM);
        WorkshopHud.text(g,word("title",plot.width(),plot.depth(),plot.floors()),x+10,y+9,assembly?127:166,WHITE);
        if(assembly)button(g,ASSEMBLY,hover,word("assembly"),x+140,y+4,39,19);
        button(g,SOURCE,hover,word("source"),x+182,y+4,44,19);
        button(g,SITE,hover,word("site"),x+228,y+4,44,19);
        button(g,EXIT,hover,Component.literal("×"),x+275,y+4,25,19);
        paper(g,x,y,hover);
        card(g,x,y,hover);
        trim(g,x,y,hover);
        button(g,DOWN,hover,Component.literal("−"),x+8,y+200,21,20);
        button(g,UP,hover,Component.literal("+"),x+59,y+200,21,20);
        button(g,PIVOT,hover,word(selected >= 0 && planner.pivot() == selected ? "pivot.undo" : "pivot"),
                x+82,y+200,47,20);
        button(g,MARK,hover,word("mark"),x+131,y+200,47,20);
        String layer = (floor+1)+"/"+plot.floors();
        WorkshopHud.text(g,Component.literal(layer),x+30+Math.max(0,(28-font.width(layer))/2),y+205,28,
                excluded(floor) ? RED : BLUE);
        hints(g,hover);
    }
}
