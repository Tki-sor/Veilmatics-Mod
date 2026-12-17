package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LoomDraft.word;
import static io.github.tki_sor.veilmatics.server.LoomPart.ALL;
import static io.github.tki_sor.veilmatics.server.LoomPart.bit;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ConduitHost;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.LoomLinks;
import io.github.tki_sor.veilmatics.server.LoomPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.server.RackGauge;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/// A small switchboard, not a block inventory. The view and all controls act
/// on one stable member. Nothing is written to the world until Apply.
final class LoomEditor extends Screen {
    private static final int W = 272, H = 181;
    private static final int PAPER = 0xfff2e2bf, SOFT = 0xffafd0cc, GOLD = 0xffedaf73,
            BLUE = 0xff81bfe2, MINT = 0xff8ae5d0, RED = 0xffe68159, INK = 0xff0e1d26,
            BASE = 0xff152c36, EDGE = 0xff33535b, HI = 0xff244752;
    private static final Direction[] DIR = {Direction.WEST, Direction.UP, Direction.EAST,
            Direction.NORTH, Direction.DOWN, Direction.SOUTH};
    private static final int PREV = 1, NEXT = 2, ROTATE = 3, LOCK = 4, TRACE = 5,
            DROP = 6, EMPTY = 7, COMMIT = 8, BACK = 9, AUTO = 10,
            FACE = 16, PEG = 24, ZOOM = 36;
    private LoomDraft.Focus base;
    private LoomPart piece;
    private int pending, expires;
    private int hiddenAxis, hovered = -1;
    private Survey proposal, potential;
    private int inlet, outlet;
    private int[] sockets = {};
    private java.util.List<java.util.List<AABB>> sections = java.util.List.of();

    LoomEditor(LoomDraft.Focus focus) {
        super(word("edit"));
        select(focus);
    }

    private void select(LoomDraft.Focus select) {
        base = select;
        piece = base.part();
        hiddenAxis = (piece.sides() & LoomSketch.axisMask(Direction.EAST)) == LoomSketch.axisMask(Direction.EAST) ? 0 :
                (piece.sides() & LoomSketch.axisMask(Direction.SOUTH)) == LoomSketch.axisMask(Direction.SOUTH) ? 2 : 1;
        pending = 0;
        review();
    }

    private boolean fresh() {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null && LoomDraft.probe(mc) && ChunkView.loaded(mc.level, base.pos())
                && mc.player.isWithinBlockInteractionRange(base.pos(), 0)
                && Conduits.at(mc.level, base.pos()).equals(base.rack());
    }

    /// A survey describes the proposed geometry, not just its pin. The same
    /// shape includes offset elbows entering another line's clearance.
    private record Survey(boolean fits, int connected, int diverted, int detached, int stalled, int exchanged,
                          java.util.List<AABB> shape) {}

    private Survey survey(LoomPart candidate) {
        var level = Minecraft.getInstance().level;
        var was = base.rack();
        var members = new java.util.ArrayList<>(was);
        members.set(was.indexOf(base.part()), candidate);
        boolean original = candidate.equals(base.part());
        boolean valid = original || Conduits.valid(level, base.pos(), candidate.id(), candidate);
        int connected = 0, diverted = 0, detached = 0, stalled = 0, exchanged = 0;
        for (var side : DIR) {
            var other = Conduits.preview(level,base.pos().relative(side));
            if (other.isEmpty()) {
                if (!original && reassigned(members, candidate.kind(), side)) exchanged |= bit(side);
                int seat = socket(side);
                if (seat == 0) continue;
                if (!candidate.open(side)) detached |= bit(side);
                else {
                    connected |= bit(side);
                    if (seat == 1 && base.part().sends(side) && !candidate.sends(side)
                            || seat == 2 && base.part().accepts(side) && !candidate.accepts(side))
                        stalled |= bit(side);
                }
                continue;
            }
            int mate = LoomLinks.mate(members,other,candidate,side);
            for (var peer : other) if (peer.id() == mate) {
                connected |= bit(side);
                if (!original && LoomLinks.mate(was,other,base.part(),side) == peer.id()
                        && passes(base.part(),peer,side) && !passes(candidate,peer,side)) stalled |= bit(side);
                break;
            }
            if (original) continue;
            for (int i = 0; i < was.size(); i++) {
                var old = was.get(i);
                if (!old.open(side)) continue;
                var next = members.get(i);
                int prior = LoomLinks.mate(was,other,old,side);
                if (prior <= 0 || prior == LoomLinks.mate(members,other,next,side)) continue;
                if (next.open(side)) diverted |= bit(side);
                else detached |= bit(side);
            }
        }
        var shape = Conduits.form(members,candidate,d -> Conduits.preview(level,base.pos().relative(d)));
        return new Survey(valid,connected,diverted,detached,stalled,exchanged,shape.outline().toAabbs());
    }

    private static boolean passes(LoomPart part, LoomPart peer, Direction side) {
        var back = side.getOpposite();
        return part.sends(side) && peer.accepts(back) || part.accepts(side) && peer.sends(back);
    }

    private int socket(int index, Direction side) {
        return index >= 0 && index < sockets.length ? sockets[index] >> (2 * side.ordinal()) & 3 : 0;
    }

    private int socket(Direction side) { return socket(base.rack().indexOf(base.part()), side); }

    private boolean reassigned(java.util.List<LoomPart> now, LoomPart.Kind kind, Direction side) {
        var before = base.rack();
        int occupied = 0;
        for (int i = 0; i < before.size(); i++)
            if (before.get(i).kind() == kind && socket(i,side) != 0) occupied++;
        if (occupied == 0) return false;
        int first = LoomLinks.entry(before,kind,side), next = LoomLinks.entry(now,kind,side);
        if (first > 0 && next > 0 && first != next) return true;
        if (occupied < 2) return false;
        if (kind == LoomPart.Kind.CABLE) {
            for (int i = 0; i < before.size(); i++) {
                var lane = before.get(i);
                int role = socket(i,side);
                if (lane.kind() != kind || role == 0) continue;
                int seat = LoomLinks.terminal(now,side,true,role == 1);
                if (seat > 0 && seat != lane.id()) return true;
            }
        }
        int second = LoomLinks.entry(before,kind,side,first), after = LoomLinks.entry(now,kind,side,next);
        return second > 0 && after > 0 && second != after;
    }

    private Component faceTip(Direction side) {
        int seat = socket(side);
        if (seat == 0) return word("face");
        var level = Minecraft.getInstance().level;
        var at = base.pos().relative(side);
        return level != null && ChunkView.loaded(level,at)
                ? word("socket." + seat, level.getBlockState(at).getBlock().getName()) : word("face");
    }

    private LoomPart moved(int slot) {
        int u = 3 + 5 * (slot % 3), v = 3 + 5 * (slot / 3);
        var moved = switch (hiddenAxis) {
            case 0 -> piece.move(piece.x(), v, u);
            case 1 -> piece.move(u, piece.y(), v);
            default -> piece.move(u, v, piece.z());
        };
        return new LoomPart(moved.id(),moved.kind(),moved.x(),moved.y(),moved.z(),
                moved.sides(),moved.blocked(),moved.input(),moved.output(),true);
    }

    private Survey glimpse(int over) {
        if (pending != 0 || over < PEG || over >= PEG + 9) return proposal;
        if (hovered != over) {
            hovered = over;
            potential = survey(moved(over - PEG));
        }
        return potential;
    }

    private void review() {
        var level = Minecraft.getInstance().level;
        sockets = new int[base.rack().size()];
        if (level.getBlockEntity(base.pos()) instanceof ConduitHost host) {
            var live = host.conduits();
            for (int i = 0; i < sockets.length; i++) {
                int index = live.parts().indexOf(base.rack().get(i));
                for (var side : DIR) sockets[i] |= live.socket(index,side) << (2 * side.ordinal());
            }
        }
        proposal = survey(piece);
        hovered = -1;
        var receipt = LoomGhost.transfer(Minecraft.getInstance(),base);
        inlet = receipt == null ? 0 : receipt.in();
        outlet = receipt == null ? 0 : receipt.out();
        sections = base.rack().stream().map(p -> Conduits.shape(level,base.pos(),p).toAabbs()).toList();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (!fresh()) { onClose(); return; }
        if (expires > 0 && --expires == 0) pending = 0;
        if (Minecraft.getInstance().player.tickCount % 5 == 0) review();
    }

    private static boolean inside(int x, int y, int l, int t, int w, int h) {
        return x >= l && x < l + w && y >= t && y < t + h;
    }

    private int hit(double px, double py) {
        int x = (int) px - (width - W) / 2, y = (int) py - (height - H) / 2;
        if (inside(x,y,195,6,17,14)) return PREV;
        if (inside(x,y,237,6,17,14)) return NEXT;
        if (inside(x,y,254,5,15,15)) return BACK;
        if (inside(x,y,8,25,82,82)) return PEG + (x - 8) / 28 + 3 * (2 - (y - 25) / 28);
        if (inside(x,y,9,110,80,14)) return ZOOM;
        for (int i = 0; i < 6; ++i)
            if (inside(x,y,99 + (i % 3) * 55,26 + (i / 3) * 30,52,27)) return FACE + i;
        if (inside(x,y,99,90,79,16)) return ROTATE;
        if (inside(x,y,182,90,79,16)) return LOCK;
        if (inside(x,y,99,109,162,15)) return AUTO;
        if (inside(x,y,8,154,53,18)) return TRACE;
        if (inside(x,y,64,154,58,18)) return DROP;
        if (inside(x,y,125,154,62,18)) return EMPTY;
        if (inside(x,y,194,154,69,18)) return COMMIT;
        return 0;
    }

    /// Off removes the physical arm. A cap keeps its sleeve and forbids
    /// reconnection; an open end may then be made directional.
    private static int gate(LoomPart member, Direction side) {
        int bit = bit(side);
        if ((member.sides() & bit) == 0) return 0;
        if ((member.blocked() & bit) != 0) return 4;
        if ((member.output() & bit) == 0) return 2;
        if ((member.input() & bit) == 0) return 3;
        return 1;
    }

    private void port(Direction side, int step) {
        int flag = bit(side), mode = Math.floorMod(gate(piece, side) + step, 5);
        int exits = piece.sides() & ~flag | (mode == 0 ? 0 : flag);
        if (exits == 0) mode = 4;
        piece = new LoomPart(piece.id(), piece.kind(), piece.x(), piece.y(), piece.z(),
                exits == 0 ? flag : exits, piece.blocked() & ~flag | (mode == 0 || mode == 4 ? flag : 0),
                piece.input() & ~flag | (mode == 3 ? 0 : flag),
                piece.output() & ~flag | (mode == 2 ? 0 : flag), true);
    }

    private void config(int shut, boolean lock) {
        piece = new LoomPart(piece.id(), piece.kind(), piece.x(), piece.y(), piece.z(), piece.sides(),
                shut & ALL, piece.input(), piece.output(), lock);
    }

    private boolean frozen() { return (piece.blocked() | piece.sides()) == ALL; }

    private void act(int op, int step) {
        if (!fresh()) { onClose(); return; }
        int previous = pending;
        pending = 0;
        if (op == PREV || op == NEXT) {
            var list = base.rack();
            int i = Math.floorMod(list.indexOf(base.part()) + (op == NEXT ? 1 : -1), list.size());
            select(new LoomDraft.Focus(base.pos(), list.get(i), list));
        } else if (op >= FACE && op < FACE + 6) port(DIR[op - FACE], step);
        else if (op >= PEG && op < PEG + 9) {
            piece = moved(op - PEG);
        } else if (op == ZOOM) hiddenAxis = Math.floorMod(hiddenAxis + step, 3);
        else if (op == ROTATE) piece = piece.rotate(step > 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90);
        else if (op == LOCK) config(piece.blocked(), !piece.fixed());
        else if (op == AUTO) config(frozen() ? piece.blocked() & piece.sides() : piece.blocked() | ~piece.sides(), piece.fixed());
        else if (op == BACK) { onClose(); return; }
        else if (op == DROP || op == EMPTY) {
            if (previous != op) {
                pending = op;
                expires = 60;
            } else if (LoomDraft.edit(base, op == EMPTY ? -1 : piece.id(), null)) onClose();
            return;
        } else if (op == TRACE) {
            if (LoomDraft.read(base)) onClose();
            return;
        } else if (op == COMMIT) {
            if (piece.equals(base.part())) onClose();
            else if (proposal.fits() && LoomDraft.edit(base, piece.id(), piece)) onClose();
            return;
        }
        review();
    }

    @Override public boolean mouseClicked(MouseButtonEvent evt, boolean twice) {
        int op = hit(evt.x(), evt.y());
        if (op == 0 || !(evt.isLeftMouse() || evt.isRightMouse())) return super.mouseClicked(evt, twice);
        if (op >= FACE && op < FACE+6 && evt.hasShiftDown()) {
            if (!fresh()) { onClose(); return true; }
            var side = DIR[op-FACE];
            if (piece.equals(base.part()) && !twice && (evt.isRightMouse() || RackGauge.copy(Minecraft.getInstance().level,base.pos(),base.rack(),side) != null)
                    && LoomDraft.imprint(base,evt.isRightMouse() ? null : side)) onClose();
            return true;
        }
        if (!twice || op != EMPTY && op != DROP) act(op, evt.isLeftMouse() ? 1 : -1);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent evt) {
        if (Minecraft.getInstance().options.keyInventory.matches(evt)) { onClose(); return true; }
        int op = switch (evt.key()) {
            case InputConstants.KEY_TAB, InputConstants.KEY_RIGHT -> NEXT;
            case InputConstants.KEY_LEFT -> PREV;
            case InputConstants.KEY_RETURN -> COMMIT;
            default -> 0;
        };
        if (op == 0) return super.keyPressed(evt);
        act(op, 1);
        return true;
    }

    private void label(GuiGraphicsExtractor g, Component label, int cx, int y, int width, int ink) {
        var font = Minecraft.getInstance().font;
        int w = font.width(label);
        if (w <= width) g.text(font, label, cx - w / 2, y, ink, false);
        else {
            var cut = font.plainSubstrByWidth(label.getString(), width);
            g.text(font, cut, cx - font.width(cut) / 2, y, ink, false);
        }
    }

    private void button(GuiGraphicsExtractor g, int op, int over, int x, int y, int w, int h, Component label, int ink) {
        g.fill(x,y,x+w,y+h,op == over ? HI : BASE);
        if (op == pending) g.fill(x,y+h-2,x+(w*expires+59)/60,y+h,ink);
        else if (op == over || op == COMMIT) g.fill(x,y+h-1,x+w,y+h,ink);
        label(g,label,x+w/2,y+(h-8)/2,w-3,ink);
    }

    private int across() { return hiddenAxis == 0 ? 2 : 0; }
    private int upright() { return hiddenAxis == 1 ? 2 : 1; }
    private static int pixel(AABB b, int axis, boolean high) {
        double d = axis == 0 ? high ? b.maxX : b.minX : axis == 1 ? high ? b.maxY : b.minY : high ? b.maxZ : b.minZ;
        return (int) Math.round(d * 82);
    }

    private static Component face(Direction side) {
        return Component.translatable("machine_ports.veilmatics.world."+side.getName());
    }

    private static Component firstFace(int sides) {
        for (var d : DIR) if ((sides & bit(d)) != 0) return face(d);
        return Component.empty();
    }

    private void section(GuiGraphicsExtractor g, int x, int y, int over, Survey shown) {
        boolean fits = shown.fits();
        g.fill(x,y,x+82,y+82,0xff07151d);
        for (int i = 0; i < 9; i++) {
            int cx = x + 15 + i % 3 * 26, cy = y + 67 - i / 3 * 26;
            int tint = over == i + PEG ? MINT : EDGE;
            g.fill(cx-4,cy,cx+5,cy+1,tint);
            g.fill(cx,cy-4,cx+1,cy+5,tint);
        }
        for (int i = 0; i <= base.rack().size(); i++) {
            boolean active = i == base.rack().size();
            var member = active ? piece : base.rack().get(i);
            if (!active && member.id() == piece.id() && shown == proposal && piece.equals(base.part())) continue;
            int color = active ? fits ? MINT : RED : EDGE;
            int fill = !active ? BASE : !fits ? 0xff693727 : LoomGhost.color(piece);
            for (var box : active ? shown.shape() : sections.get(i)) {
                int l = x + pixel(box,across(),false), t = y + 82 - pixel(box,upright(),true);
                int r = x + pixel(box,across(),true), b = y + 82 - pixel(box,upright(),false);
                g.fill(l,t,r,b,color);
                if (r>l+2 && b>t+2) g.fill(l+1,t+1,r-1,b-1,fill);
                if (active && fits && r-l >= 9 && b-t >= 9) {
                    // Retain a dark bore. Inlet flashes, not a painted blue
                    // interior, indicate whether a glass pipe is in use.
                    int core = member.kind() == LoomPart.Kind.CABLE ? 0xff533420 : INK;
                    g.fill(l+3,t+3,r-3,b-3,core);
                    g.fill(l+1,t+1,r-1,t+2,PAPER);
                    if (member.kind() == LoomPart.Kind.CABLE) g.fill(l+4,t+4,r-4,b-4,GOLD);
                }
            }
        }
    }

    /// The rack is a work overlay, not a pause menu. Leave the exposed
    /// section in focus so a player can follow its neighbors while editing.
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2, over = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x58061117);
        g.fill(x,y,x+W,y+H,INK);
        g.fill(x,y,x+49,y+2,GOLD);
        g.fill(x+50,y,x+W,y+1,EDGE);
        g.item(piece.kind().item().getDefaultInstance(),x+6,y+4);
        label(g,piece.kind().item().getDefaultInstance().getHoverName(),x+95,y+9,137,PAPER);
        button(g,PREV,over,x+195,y+6,17,14,Component.literal("<"),MINT);
        button(g,NEXT,over,x+237,y+6,17,14,Component.literal(">"),MINT);
        label(g,Component.literal((base.rack().indexOf(base.part())+1)+"/"+base.rack().size()),x+224,y+9,24,SOFT);
        button(g,BACK,over,x+254,y+5,15,15,Component.literal("×"),PAPER);
        var shown = glimpse(over);
        section(g,x+8,y+25,over,shown);
        button(g,ZOOM,over,x+9,y+110,80,14,word("section",switch (hiddenAxis) {
            case 0 -> "ZY"; case 1 -> "XZ"; default -> "XY";
        }),SOFT);
        for (int i=0; i<6; i++) {
            int l=x+99+(i%3)*55, t=y+26+(i/3)*30;
            var direction = DIR[i];
            int gate=gate(piece,direction);
            int ink=switch(gate){case 1->MINT; case 2->BLUE; case 3->GOLD; case 4->RED; default->SOFT;};
            g.fill(l,t,l+52,t+27,over==FACE+i?HI:BASE);
            label(g,face(direction),l+26,t+3,47,PAPER);
            label(g,word("gate."+gate),l+26,t+15,48,ink);
            if (piece.equals(base.part()) && RackGauge.copy(Minecraft.getInstance().level,base.pos(),base.rack(),direction) != null) {
                int strips = 0;
                for (var p : base.rack()) if (p.open(direction)) {
                    int px = l+48-strips++*3;
                    g.fill(px,t+2,px+2,t+5,LoomGhost.color(p));
                }
            }
            int side = bit(direction);
            if ((shown.diverted() & side) != 0) {
                g.fill(l,t,l+2,t+27,RED);
                g.fill(l+50,t,l+52,t+27,RED);
            } else if (((shown.detached() | shown.stalled() | shown.exchanged()) & side) != 0) g.fill(l,t,l+52,t+2,GOLD);
            else if ((shown.connected() & side) != 0) g.fill(l+2,t+2,l+5,t+5,MINT);
            if (shown == proposal && piece.equals(base.part())) {
                if ((inlet & bit(direction)) != 0) g.fill(l,t+26,l+26,t+27,BLUE);
                if ((outlet & bit(direction)) != 0) g.fill(l+26,t+26,l+52,t+27,GOLD);
            }
        }
        button(g,ROTATE,over,x+99,y+90,79,16,word("rotate"),GOLD);
        button(g,LOCK,over,x+182,y+90,79,16,word(piece.fixed()?"pinned":"unpinned"),MINT);
        button(g,AUTO,over,x+99,y+109,162,15,word(frozen()?"manual":"auto"),SOFT);
        Component tip = pending != 0 ? word(pending == EMPTY ? "sure_all" : "sure")
                : shown.diverted() != 0 ? word("reroute",firstFace(shown.diverted()))
                : !shown.fits() ? word("unsafe")
                : shown.exchanged() != 0 ? word("machine_priority",firstFace(shown.exchanged()))
                : shown.detached() != 0 ? word("unlink",firstFace(shown.detached()))
                : shown.stalled() != 0 ? word("flow_blocked",firstFace(shown.stalled()))
                : shown != proposal ? word("move_hint")
                : over >= FACE && over < FACE+6 ? faceTip(DIR[over-FACE])
                : word(over == ZOOM ? "section_hint"
                    : over == AUTO ? "auto_hint" : over == TRACE ? "trace_hint" : "peg");
        if (over >= FACE && over < FACE+6 && piece.equals(base.part()) && pending==0) {
            var pattern = RackGauge.copy(Minecraft.getInstance().level,base.pos(),base.rack(),DIR[over-FACE]);
            if (pattern != null && (socket(DIR[over-FACE]) == 0
                    || InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)))
                tip = word("imprint",pattern.marks().size());
        }
        label(g,tip,x+W/2,y+134,W-12,pending != 0 || !shown.fits() ? RED : (shown.detached()|shown.stalled()|shown.exchanged())!=0 ? GOLD : SOFT);
        button(g,TRACE,over,x+8,y+154,53,18,word("trace"),BLUE);
        button(g,DROP,over,x+64,y+154,58,18,word(pending==DROP?"yes":"drop"),RED);
        button(g,EMPTY,over,x+125,y+154,62,18,word(pending==EMPTY?"yes":"empty"),RED);
        button(g,COMMIT,over,x+194,y+154,69,18,word("apply"),proposal.fits()?MINT:EDGE);
    }
}
