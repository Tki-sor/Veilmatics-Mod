package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LoomDraft.word;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.ConduitHost;
import io.github.tki_sor.veilmatics.server.LoomContents;
import io.github.tki_sor.veilmatics.server.LoomPart;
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
    private static final Direction[] FACES = Direction.values();
    private static final GizmoStyle SELECT = GizmoStyle.strokeAndFill(MINT,1.6f,0x2688e4d4);
    private static final GizmoStyle CLASH = GizmoStyle.strokeAndFill(WARN,1.4f,0x6fc95b36);
    private static final GizmoStyle NEED = GizmoStyle.strokeAndFill(GOLD,1.4f,0x5fdc9653);
    private static final GizmoStyle OK = GizmoStyle.strokeAndFill(0xe980e8d7,1.15f,0x5949ae9d);
    private static final GizmoStyle HOLD = GizmoStyle.strokeAndFill(0x737ab7bb,1f,0x10346e77);
    private static LoomSketch cached;
    private static List<List<AABB>> hulls = List.of();

    static void reset() {
        cached = null;
        hulls = List.of();
    }

    static int color(LoomPart part) {
        return switch (part.kind()) {
            case CABLE -> 0xffc97943;
            case WATER -> 0xff3a94b4;
            case STEAM -> 0xffb5c2b3;
        };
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
            for (var box : Conduits.shape(mc.level,pos,part).toAabbs())
                Gizmos.cuboid(box.inflate(.003).move(pos),SELECT).setAlwaysOnTop();
            if (LoomDraft.probe(mc)) {
                var center = LoomSketch.center(pos, part);
                for (var side : FACES) {
                    if ((part.sides() & LoomPart.bit(side)) == 0) continue;
                    double reach = side.getAxisDirection() == Direction.AxisDirection.POSITIVE
                            ? 1 - part.offset(side.getAxis()) / 16d : part.offset(side.getAxis()) / 16d;
                    var port = center.relative(side, reach);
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
            var shapes = sketch.clear() ? Conduits.shapes(mc.level,sketch.path(),sketch.parts())
                    : sketch.parts().stream().map(Conduits::shape).toList();
            hulls = shapes.stream().map(s -> s.toAabbs()).toList();
            cached = sketch;
        }
        boolean seen = false;
        for (int i = 0; i < sketch.cells().size(); i++) {
            var cell = sketch.cells().get(i);
            var pos = cell.pos();
            if (!frustum.isVisible(new AABB(pos))) continue;
            seen = true;
            var style = switch (cell.status()) {
                case BLOCKED -> CLASH;
                case MISSING -> NEED;
                case BUILT -> HOLD;
                default -> OK;
            };
            for (var box : hulls.get(i))
                Gizmos.cuboid(box.move(pos),style).setAlwaysOnTop();
            boolean tip = i == 0 || i + 1 == sketch.path().size();
            var p = sketch.parts().get(i);
            if (tip || style == CLASH) {
                var center = LoomSketch.center(pos,p);
                if (style == CLASH) {
                    Gizmos.line(center.add(-.12,0,-.12), center.add(.12,0,.12), WARN, 2.6f).setAlwaysOnTop();
                    Gizmos.line(center.add(.12,0,-.12), center.add(-.12,0,.12), WARN, 2.6f).setAlwaysOnTop();
                } else Gizmos.point(center,color(p),6).setAlwaysOnTop();
            }
        }
        if (seen && sketch.snap() >= 0) {
            var p = sketch.path().getLast();
            for (int i = 0; i < 9; ++i) {
                var point = LoomSketch.guide(sketch.kind(), sketch.along(), i, LoomSketch.axisMask(sketch.along()));
                int color = (sketch.choices() & 1 << i) != 0 ? MINT : WARN;
                Gizmos.point(LoomSketch.center(p,point),color,i == sketch.snap() ? 7 : 3).setAlwaysOnTop();
            }
        }
        return seen;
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
            case WATER -> word(r.value() < 0 ? "flow.lava" : "flow.water");
            case STEAM -> word("flow.steam");
        };
    }

    private static void line(GuiGraphicsExtractor g, Component text, int x, int y, int room, int color) {
        var f = Minecraft.getInstance().font;
        g.text(f, f.plainSubstrByWidth(text.getString(),room),x,y,color,false);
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
        int height = live == null ? 31 : 43;
        boolean pegs = sketching && sketch.snap() >= 0;
        boolean probe = !sketching && LoomDraft.probe(mc);
        var first = sketching ? !sketch.clear() ? word("clash") : sketch.need() > sketch.available()
                ? word("missing",sketch.available(),sketch.need()) : word("pay",sketch.need(),sketch.path().size()-sketch.need())
                : word("part",part.kind().item().getDefaultInstance().getHoverName(),
                        focus.rack().indexOf(part)+1,focus.rack().size());
        var key = ClientEntry.PRECISION.getTranslatedKeyMessage();
        var second = !sketching ? probe ? word("inspect",ClientEntry.REVERSE.getTranslatedKeyMessage()) : word("choose",key)
                : pegs ? word(LoomDraft.locked()?"unlock":"lock", sketch.along().getAxis().getName().toUpperCase(java.util.Locale.ROOT),
                        ClientEntry.REVERSE.getTranslatedKeyMessage()) : word("precise",key);
        int gutter = pegs ? 34 : 7;
        int width = Math.min(gx-8,gutter+9+Math.max(live == null ? 0 : mc.font.width(live),Math.max(mc.font.width(first),mc.font.width(second))));
        int x = px+width+17 < gx ? px+14 : Math.max(4,px-width-14);
        int y = py+height+39 < gy ? py+10 : Math.max(4,py-height-9);
        int ink = sketching && !sketch.clear() ? WARN : MINT;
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
                receipt.value() < 0 ? WARN : GOLD);
        line(g,second,x+gutter,y+height-14,width-gutter-3,SOFT);
    }
}
