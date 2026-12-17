package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LoomDraft.word;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.ConduitHost;
import io.github.tki_sor.veilmatics.server.LoomContents;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomGeometry.Form;
import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.RackGauge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;

/// Only the selected conduit is outlined. The translucent placement shell is
/// the server's shape, even for a branch underneath a conveyor.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class LoomGhost {
    private static final int MINT = 0xff88e4d4, GOLD = 0xffefb275, WARN = 0xfff08660, SOFT = 0xffb9cec9;
    private static final GizmoStyle SELECT = GizmoStyle.strokeAndFill(MINT,1.6f,0x2688e4d4);
    private static final GizmoStyle CLASH = GizmoStyle.strokeAndFill(WARN,1.4f,0x6fc95b36);
    private static final GizmoStyle NEED = GizmoStyle.strokeAndFill(GOLD,1.4f,0x5fdc9653);
    private static final GizmoStyle OK = GizmoStyle.strokeAndFill(0xe980e8d7,1.15f,0x5949ae9d);
    private static final GizmoStyle HOLD = GizmoStyle.strokeAndFill(0x737ab7bb,1f,0x10346e77);
    private static final GizmoStyle LIVE_WIRE = GizmoStyle.strokeAndFill(0xf1ffbb86,1.15f,0x64bb7a45);
    private static final GizmoStyle LIVE_GLASS = GizmoStyle.strokeAndFill(0xf18adcf6,1.15f,0x64559acf);
    private static final GizmoStyle LIVE_STEAM = GizmoStyle.strokeAndFill(0xf1fff4d3,1.15f,0x64cabf95);
    private static final GizmoStyle LIVE_SIGNAL = GizmoStyle.strokeAndFill(0xf1a0dfcf,1.15f,0x64568c80);
    private static LoomSketch cached;
    private record Ribbon(AABB box, GizmoStyle style, Direction.Axis axis) {}
    private static List<Ribbon> routes = List.of();

    private static Vec3 world(BlockPos pos, Vec3 local) {
        return Vec3.atLowerCornerOf(pos).add(local.scale(1 / 16d));
    }

    private static AABB pipe(BlockPos pos, AABB local) {
        return new AABB(local.minX/16,local.minY/16,local.minZ/16,
                local.maxX/16,local.maxY/16,local.maxZ/16).move(pos);
    }

    /// Straight stock is rendered as one length between actual changes.
    /// Outlining the voxel decomposition would draw a row of false clamps.
    private static void add(List<Ribbon> path, BlockPos pos, LoomPart member,
                            Form form, GizmoStyle style) {
        var legs = form.legs();
        double radius = member.kind().radius();
        if (legs.size()==2 && legs.getFirst().socket().getOpposite()==legs.getLast().socket()) {
            var a=legs.getFirst();
            var b=legs.getLast();
            var body=pipe(pos,a.tube(radius).minmax(b.tube(radius)));
            if (!path.isEmpty()) {
                var line = path.getLast();
                var axis = a.axis();
                if (line.style()==style && axis==line.axis()
                        && line.box().inflate(.00001).intersects(body)) {
                    var offset = body.getCenter().subtract(line.box().getCenter());
                    double dist = offset.get(axis);
                    if (Math.abs(offset.lengthSqr()-dist*dist) < .000001) {
                        path.set(path.size()-1,new Ribbon(body.minmax(line.box()),style,axis));
                        return;
                    }
                }
            }
            path.add(new Ribbon(body,style,a.axis()));
        } else {
            for (var leg:legs) path.add(new Ribbon(pipe(pos,leg.tube(radius)),style,null));
        }
    }

    private static GizmoStyle style(WorkshopPlan.Cell cell) {
        return switch (cell.status()) {
            case BLOCKED, FAR -> CLASH;
            case MISSING -> NEED;
            case BUILT -> HOLD;
            default -> OK;
        };
    }

    static void reset() {
        cached = null;
        routes = List.of();
    }

    static int color(LoomPart part) {
        return switch (part.kind()) {
            case CABLE -> 0xffc97943;
            case SIGNAL -> 0xff80c3b5;
            case WATER -> 0xff3a94b4;
            case STEAM -> 0xffb5c2b3;
        };
    }

    @SubscribeEvent static void template(ItemTooltipEvent event) {
        if (event.getEntity() == null) return;
        var pattern = RackGauge.read(event.getItemStack());
        if (pattern == null) return;
        var row = Component.empty();
        for (var k : LoomPart.Kind.values()) {
            int index = k.ordinal();
            long total = pattern.marks().stream().filter(v -> (v>>>6 & 3)==index).count();
            if (total == 0) continue;
            if (!row.getSiblings().isEmpty()) row.append("   ");
            row.append(word("batch."+index,total));
        }
        event.getToolTip().add(word("memorized",row).copy().withColor(MINT));
        event.getToolTip().add(word("wear").copy().withColor(SOFT));
    }

    @SubscribeEvent static void outline(ExtractBlockOutlineRenderStateEvent event) {
        if (LoomDraft.selected(event.getBlockPos()) >= 0 && LoomDraft.enabled(Minecraft.getInstance()))
            event.setCanceled(true);
    }

    @SubscribeEvent static void frame(RenderFrameEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (CameraController.active() || !LoomDraft.enabled(mc) || mc.gui.hud.isHidden()
                || !mc.gameRenderer.gameRenderState().shouldRenderLevel) return;
        draw(mc);
    }

    static boolean draw(Minecraft mc) {
        var sketch = LoomDraft.sketch();
        if (sketch == null || sketch.world() != mc.level) {
            reset();
            var focus = LoomDraft.focus();
            if (focus == null) return false;
            var pos = focus.pos();
            var part = focus.part();
            if (!(mc.level.getBlockEntity(pos) instanceof ConduitHost host)) return false;
            var contents = host.conduits();
            int index = contents.parts().indexOf(part);
            if (index < 0) return false;
            var geometry = contents.geometry();
            var form = geometry.forms().get(index);
            var picked = new ArrayList<Ribbon>(3);
            add(picked,pos,part,form,SELECT);
            for (var visual:picked)
                Gizmos.cuboid(visual.box().inflate(.003),SELECT).setAlwaysOnTop();
            if (LoomDraft.probe(mc)) {
                // Reuse the exact mating result used by the model. A nearby line
                // on another peg is not a continuation, even at the same face.
                int openEnds = geometry.joints().get(index);
                for (var leg : form.legs()) {
                    if (!leg.last()) continue;
                    var side=leg.socket();
                    var center=world(pos,leg.from());
                    var port=world(pos,leg.to());
                    if (part.open(side) && (openEnds & LoomPart.bit(side)) == 0) {
                        var next = port.add(side.getStepX()*.125, side.getStepY()*.125, side.getStepZ()*.125);
                        Gizmos.line(port,next,0xc38dc7bb,1.6f).setAlwaysOnTop();
                        Gizmos.point(next,SOFT,3).setAlwaysOnTop();
                    }
                    if (!part.open(side)) Gizmos.point(port, WARN, 5).setAlwaysOnTop();
                    else if (part.sends(side) == part.accepts(side)) Gizmos.point(port,MINT,4).setAlwaysOnTop();
                    else if (part.sends(side)) Gizmos.arrow(center,port,GOLD,2).setAlwaysOnTop();
                    else Gizmos.arrow(port,center,0xff8fcff4,2).setAlwaysOnTop();
                }
            }
            return true;
        }
        var frustum = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.cullFrustum;
        if (cached != sketch) {
            var drawn = new ArrayList<Ribbon>();
            if (sketch.bundle() == null) {
                var forms = sketch.clear() ? Conduits.forms(mc.level,sketch.path(),sketch.parts())
                        : sketch.parts().stream().map(LoomGeometry::form).toList();
                for (int i=0; i<sketch.path().size(); ++i)
                    add(drawn,sketch.path().get(i),sketch.parts().get(i),forms.get(i),style(sketch.cells().get(i)));
            } else {
                var rows = sketch.bundle().rows();
                for (int lane=0; lane<rows.getFirst().size(); ++lane)
                    for (int i=0; i<rows.size(); ++i) {
                        var part = rows.get(i).get(lane);
                        var brush = style(sketch.cells().get(i));
                        if (brush == OK) brush = part.id()>0 ? HOLD : switch (part.kind()) {
                            case CABLE -> LIVE_WIRE;
                            case WATER -> LIVE_GLASS;
                            case STEAM -> LIVE_STEAM;
                            case SIGNAL -> LIVE_SIGNAL;
                        };
                        add(drawn,sketch.path().get(i),part,LoomGeometry.form(part),brush);
                    }
            }
            routes = drawn;
            cached = sketch;
        }
        boolean seen = false;
        for (var visual:routes) if (frustum.isVisible(visual.box())) {
            Gizmos.cuboid(visual.box(),visual.style()).setAlwaysOnTop();
            seen = true;
        }
        if (!seen) return false;
        for (int i = 0; i < sketch.cells().size(); i++) {
            var cell = sketch.cells().get(i);
            var pos = cell.pos();
            var style = style(cell);
            boolean tip = i == 0 || i + 1 == sketch.path().size();
            var p = sketch.parts().get(i);
            if (tip || style == CLASH) {
                var center = LoomSketch.center(pos,p);
                if (style == CLASH) {
                    Gizmos.line(center.add(-.12,0,-.12), center.add(.12,0,.12), WARN, 2.6f).setAlwaysOnTop();
                    Gizmos.line(center.add(.12,0,-.12), center.add(-.12,0,.12), WARN, 2.6f).setAlwaysOnTop();
                } else if (sketch.bundle() != null) {
                    for (var edge : sketch.bundle().rows().get(i))
                        Gizmos.point(LoomSketch.center(pos,edge),color(edge),6).setAlwaysOnTop();
                } else Gizmos.point(center,color(p),6).setAlwaysOnTop();
            }
        }
        if (sketch.snap() >= 0) {
            var p = sketch.path().getLast();
            for (int i = 0; i < 9; ++i) {
                var point = LoomSketch.guide(sketch.kind(), sketch.along(), i, LoomSketch.axisMask(sketch.along()));
                int color = (sketch.choices() & 1 << i) != 0 ? MINT : WARN;
                Gizmos.point(LoomSketch.center(p,point),color,i == sketch.snap() ? 7 : 3).setAlwaysOnTop();
            }
        }
        return true;
    }

    /// Pulse receipts are deliberately coalesced by the renderer. They tell us
    /// the material and direction of recent transfer, never a fabricated rate.
    static LoomContents.Receipt transfer(Minecraft mc, LoomDraft.Focus focus) {
        if (mc.level == null || !(mc.level.getBlockEntity(focus.pos()) instanceof ConduitHost host)) return null;
        var lines = host.conduits();
        int index = lines.parts().indexOf(focus.part());
        if (index < 0) return null;
        var r = lines.receipt(index);
        long age = mc.level.getGameTime() - r.time();
        return age >= 0 && age <= 12 ? r : null;
    }

    private static Component flow(LoomDraft.Focus focus, LoomContents.Receipt r) {
        return switch (focus.part().kind()) {
            case CABLE -> word("flow.power");
            case SIGNAL -> word("flow.signal");
            case WATER -> word(r.value() < 0 ? "flow.lava" : "flow.water");
            case STEAM -> word("flow.steam");
        };
    }

    private static void line(GuiGraphicsExtractor g, Component text, int x, int y, int room, int color) {
        var f = Minecraft.getInstance().font;
        if (f.width(text) <= room) g.text(f,text,x,y,color,false);
        else g.text(f,f.plainSubstrByWidth(text.getString(),room),x,y,color,false);
    }

    @SubscribeEvent static void hud(RenderHudEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!LoomDraft.enabled(mc) || mc.gui.hud.isHidden() || CameraController.active() && !CameraController.worldPointer()) return;
        var focus = LoomDraft.focus();
        var sketch = LoomDraft.sketch();
        boolean sketching = sketch != null && sketch.world() == mc.level;
        if (!sketching && focus == null) return;
        var g = event.getGuiGraphics();
        var part = sketching ? sketch.parts().getLast() : focus.part();
        int gx = g.guiWidth(), gy = g.guiHeight();
        int px = CameraController.active() ? (int)CameraController.cursorX() : gx / 2;
        int py = CameraController.active() ? (int)CameraController.cursorY() : gy / 2;
        var receipt = sketching ? null : transfer(mc, focus);
        var live = receipt == null ? null : flow(focus, receipt);
        if (!sketching && part.kind() == LoomPart.Kind.SIGNAL
                && mc.level.getBlockEntity(focus.pos()) instanceof ConduitHost host) {
            var contents = host.conduits();
            live = contents.signal(contents.parts().indexOf(part)) > 0 ? word("flow.signal")
                    : Component.translatable("meter.veilmatics.signal.off");
        }
        int height = live == null ? 31 : 43;
        boolean pegs = sketching && sketch.snap() >= 0;
        boolean probe = !sketching && LoomDraft.probe(mc);
        var first = sketching ? !sketch.clear() ? word("clash") : !sketch.inReach() ? word("far")
                : sketch.need() > sketch.available()
                ? word("missing",sketch.available(),sketch.need()) : sketch.need()==0
                ? (sketch.adjustments()>0 ? word("refit",sketch.adjustments()) : word("occupied")) : word("pay",sketch.need(),sketch.path().size()-sketch.need())
                : word("part",part.kind().item().getDefaultInstance().getHoverName(),
                        focus.rack().indexOf(part)+1,focus.rack().size());
        var key = ClientEntry.PRECISION.getTranslatedKeyMessage();
        var second = !sketching ? probe ? word("inspect",ClientEntry.REVERSE.getTranslatedKeyMessage()) : word("choose",key)
                : pegs ? word(LoomDraft.locked()?"unlock":"lock", sketch.along().getAxis().getName().toUpperCase(java.util.Locale.ROOT),
                        ClientEntry.REVERSE.getTranslatedKeyMessage()) : word("precise",key);
        if (sketching && sketch.bundle() != null) {
            if (sketch.clear() && sketch.inReach()) first = sketch.need() == 0 ? word("occupied")
                    : word(sketch.bundle().fromGauge() ? "replay" : "bundle",sketch.bundle().rows().getFirst().size(),sketch.need());
            var bill = Component.empty();
            for (var type : LoomPart.Kind.values()) {
                int k = type.ordinal();
                int need = sketch.demand().get(k), available = sketch.stock().get(k);
                if (need == 0) continue;
                if (!bill.getSiblings().isEmpty()) bill.append("   ");
                bill.append(word("batch."+k,available < need ? available + "/" + need : String.valueOf(need))
                        .copy().withColor(available < need ? WARN : SOFT));
            }
            if (sketch.need() > 0) second = bill;
        } else if (sketching && !pegs && sketch.path().size() == 1
                && Conduits.preview(mc.level,sketch.path().getFirst()).size() >= 2) {
            second = word(io.github.tki_sor.veilmatics.server.LoomHarness.equipped(mc.player)
                    ? "bundle.drag" : "bundle.hint");
        }
        int gutter = pegs ? 34 : 7;
        int width = Math.min(gx-8,gutter+9+Math.max(live == null ? 0 : mc.font.width(live),Math.max(mc.font.width(first),mc.font.width(second))));
        int x = px+width+17 < gx ? px+14 : Math.max(4,px-width-14);
        int y = py+height+39 < gy ? py+10 : Math.max(4,py-height-9);
        int ink = sketching && (!sketch.clear() || !sketch.inReach() || sketch.need()>sketch.available()) ? WARN : MINT;
        g.nextStratum();
        g.fill(x,y,x+width,y+height,0xea10222b);
        g.fill(x,y,x+2,y+height,color(part));
        g.fill(x+2,y+height-1,x+width,y+height,0xff44606a);
        if (pegs) for (int i=0;i<9;++i) {
            int u=x+6+i%3*8, v=y+4+(2-i/3)*8;
            boolean open = (sketch.choices() & 1<<i) != 0;
            int tint = open ? MINT : WARN;
            if (i == sketch.snap()) g.fill(u-1,v-1,u+7,v+7,0xfff7e4c2);
            g.fill(u,v,u+6,v+6,i==sketch.snap() ? tint : 0xff203d49);
            g.fill(u+2,v+2,u+4,v+4,tint);
        }
        line(g,first,x+gutter,y+5,width-gutter-3,ink);
        if (live != null) line(g,live,x+gutter,y+17,width-gutter-3,
                receipt != null && receipt.value() < 0 ? WARN : GOLD);
        line(g,second,x+gutter,y+height-14,width-gutter-3,SOFT);
    }
}
