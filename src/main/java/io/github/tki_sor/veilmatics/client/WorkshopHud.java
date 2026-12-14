package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.event.RenderHudLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

@EventBusSubscriber(value = Dist.CLIENT, modid = Veilmatics.MOD_ID)
public final class WorkshopHud {
    private static final int MINT = 0xFF74F7CF, TEXT = 0xFFE1F0F5, AMBER = 0xFFFFCA76, LILAC = 0xFFD6B6FF;
    private static final int PANEL = 0xEA0D1920, LINE = 0xFF3D5962, DIM = 0xFF82969D;

    private WorkshopHud() {}

    @SubscribeEvent
    public static void hideCrosshair(RenderHudLayerEvent.Pre event) {
        if (VanillaHudLayers.CROSSHAIR.equals(event.getName()) && CameraController.controlsActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void render(RenderHudEvent.Post event) {
        if (!visible()) return;
        var g = event.getGuiGraphics();
        var layout = new Layout(g.guiWidth(), g.guiHeight(), CameraController.planning());
        var hover = layout.pick(CameraController.cursorX(), CameraController.cursorY());
        g.nextStratum();
        int right = 6+layout.topWidth();
        g.fill(6, 5, right, 64, PANEL);
        g.fill(6, 5, 8, 21, MINT);
        var title = hud(layout.plan() ? "planning" : "follow", CameraController.layer()).copy()
                .append("   ").append(hud(switch ((int) CameraController.yaw()) {
                    case 90 -> "west";
                    case 180 -> "north";
                    case 270 -> "east";
                    default -> "south";
                })).append("   ").append(label("distance", (int) CameraController.distance()));
        text(g, title, 12, 9, right-16, MINT);
        if (layout.plan()) {
            var hint = label("pan");
            int left = right-6-Minecraft.getInstance().font.width(hint);
            if (left > 18+Minecraft.getInstance().font.width(title)) text(g, hint, left, 9, right-left, TEXT);
        }
        for (int i = 0; i < (layout.plan() ? 8 : 6); i++) button(g, layout.view(i), hover);
        target(g, layout);
        if (layout.plan()) {
            int x = layout.start(), y = layout.base(), w = layout.step()*7;
            g.fill(x, y-14, x+w, y, PANEL);
            var stack = Minecraft.getInstance().player.getMainHandItem();
            if (!stack.isEmpty()) g.item(stack, x+2, y-15);
            text(g, stack.isEmpty() ? label("choose") : stack.getHoverName(), x+21, y-11, w/2-23, TEXT);
            var stats = label("spacing", WorkshopPlan.spacing(), WorkshopPlan.anchorCount());
            text(g, pinning() ? label("pinning", WorkshopPlan.anchorCount()) : stats, x+w/2, y-11, w/2-3, MINT);
            for (int i = 0; i < BUILDERS.length; i++) button(g, layout.build(i), hover);
        }
        if (hover != null && hover.tool() != Tool.PANEL) tooltip(g, hover);
    }

    private static void target(GuiGraphicsExtractor g, Layout layout) {
        var mc = Minecraft.getInstance();
        var pos = WorkshopPicking.target();
        boolean reachable = WorkshopPicking.reachable();
        boolean support = layout.plan() && reachable && pos != null && mc.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(pos.below());
        boolean needs = pos != null && WorkshopPlan.preview().stream()
                .anyMatch(cell -> cell.status() == Status.SUPPORT_NEEDED && pos.equals(cell.pos()));
        String status = needs ? "target_needs_support" : support ? "support" : reachable ? "reachable" : "blocked";
        var target = pos == null ? hud("empty") : hud(status, pos.getX(), pos.getY(), pos.getZ());
        int color = needs ? LILAC : pos == null ? DIM : reachable ? MINT : AMBER;
        if (pos == null || !device(g, layout, pos, target, color)) {
            text(g, target, 11, 52, layout.topWidth()-10, color);
        }
        var stats = stats(layout);
        if (stats == null) return;
        var panel = stats.panel();
        g.fill(panel.x(), panel.y(), panel.x()+panel.w(), panel.y()+panel.h(), PANEL);
        text(g, stats.total(), 11, 66, panel.w()-10, TEXT);
        text(g, stats.detail(), 11, 78, panel.w()-10, AMBER);
    }

    // Use only the existing target row. Never label the supporting block as the selected cell.
    private static boolean device(GuiGraphicsExtractor g, Layout layout, BlockPos pos, Component target, int color) {
        var mc = Minecraft.getInstance();
        if (!mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()))) return false;
        var state = mc.level.getBlockState(pos);
        var block = state.getBlock();
        Component facing;
        if (block == ContentRegistry.BELT.get() || block == ContentRegistry.MECHANICAL_PRESS.get()) {
            facing = hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName());
        } else if (block == ContentRegistry.CHUTE.get()) {
            facing = label("downward");
        } else if (block == ContentRegistry.SHAFT.get() || block == ContentRegistry.WATER_WHEEL.get()) {
            facing = Component.literal(state.getValue(BlockStateProperties.AXIS).name());
        } else return false;

        var item = block.asItem().getDefaultInstance();
        g.item(item, 9, 48);
        var name = item.getHoverName().copy().append("  ").append(facing);
        int room = layout.topWidth()-32;
        if (mc.font.width(name)+mc.font.width(target)+6 > room) {
            target = Component.literal(pos.getX()+", "+pos.getY()+", "+pos.getZ());
        }
        int coords = Math.min(mc.font.width(target), Math.max(room/2, room-mc.font.width(name)-6));
        text(g, name, 28, 52, room-coords-6, TEXT);
        text(g, target, 28+room-coords, 52, coords, color);
        return true;
    }

    record Stats(Button panel, Component total, Component detail) {}

    static Stats stats(Layout layout) {
        if (!layout.plan() || WorkshopPlan.anchorCount() == 0) return null;
        var mc = Minecraft.getInstance();
        var total = hud("total", WorkshopPlan.preview().size(), WorkshopPlan.count(Status.READY)).copy();
        int built = WorkshopPlan.count(Status.BUILT);
        if (built > 0) total.append("   ").append(hud("built", built));
        var warnings = Component.empty();
        for (var s : new Status[]{Status.BLOCKED, Status.MISSING, Status.FAR, Status.SUPPORT_NEEDED}) {
            int n = WorkshopPlan.count(s);
            if (n == 0) continue;
            String id = switch (s) {
                case BLOCKED -> "obstructed";
                case MISSING -> "missing";
                case FAR -> "far";
                default -> "needs_support";
            };
            warnings.append(hud(id, n).copy().withColor((s == Status.SUPPORT_NEEDED ? LILAC : AMBER) & 0xffffff)).append("  ");
        }
        Component detail = warnings;
        var key = ClientEntry.CONFIRM.getTranslatedKeyMessage();
        if (WorkshopPlan.invalidBelt()) detail = label("belt");
        else if (WorkshopPlan.overflow()) detail = hud("limit", BuildRoute.MAX_CELLS);
        else if (WorkshopPlan.timedOut()) detail = hud("timeout", key);
        else if (WorkshopPlan.turned()) detail = hud("turned", key);
        else if (WorkshopPlan.waiting() || WorkshopPlan.running()) detail = hud(WorkshopPlan.waiting() ? "waiting" : "running");
        int w = Math.min(layout.topWidth(), Math.max(mc.font.width(total), mc.font.width(detail))+10);
        int h = detail.getString().isEmpty() ? 13 : 26;
        return new Stats(new Button(Tool.PANEL, 6, 64, w, h, -1), total, detail);
    }

    private static void button(GuiGraphicsExtractor g, Button b, Button hover) {
        var t = b.tool();
        int x = b.x(), y = b.y(), w = b.w(), h = b.h();
        boolean selected = switch (t) {
            case PIN -> pinning();
            case MODE -> CameraController.planning();
            case BUILD -> WorkshopPlan.running();
            default -> false;
        };
        boolean hot = b.equals(hover), enabled = t.enabled();
        int ink = !enabled ? DIM : hot || selected || t == Tool.BUILD ? MINT : TEXT;
        g.fill(x,y,x+w,y+h, hot ? MINT : LINE);
        g.fill(x+1,y+1,x+w-(hot ? 1 : 0),y+h-1, pressed(b) ? 0xFF377E79
                : selected ? 0xFF155048 : hot ? 0xFF25404A : enabled ? 0xFF192932 : 0xFF101C23);
        if (selected) g.fill(x+1,y+h-2,x+w,y+h,MINT);
        var font = Minecraft.getInstance().font;
        var key = t.binding == null ? "" : t.binding.getTranslatedKeyMessage().getString();
        boolean shortKey = !key.isEmpty() && font.width(key) <= 10;
        int left = x+w/2-(shortKey ? 8 : 3);
        for (int row=0; row<7; row++) {
            int bits = (int)(t.icon >> (8*(6-row)));
            for (int col=0; col<5; col++) {
                if ((bits & (16 >> col)) != 0) g.fill(left+col,y+5+row,left+col+1,y+6+row,ink);
            }
        }
        if (shortKey) g.text(font,key,left+9,y+4,enabled ? TEXT : DIM,false);
        var title = t.caption();
        text(g,title,x+Math.max(2,(w-font.width(title))/2),y+h-12,w-4,ink);
    }

    private static void tooltip(GuiGraphicsExtractor g, Button b) {
        var mc = Minecraft.getInstance();
        var t = b.tool();
        var key = t.binding == null ? null : t.binding.getTranslatedKeyMessage();
        Component name = t.caption();
        Component help = label("tip."+t.name().toLowerCase(java.util.Locale.ROOT));
        if (t == Tool.SLOT) {
            var stack = mc.player.getInventory().getItem(b.slot());
            name = stack.isEmpty() ? label("empty") : stack.getHoverName();
            key = mc.options.keyHotbarSlots[b.slot()].getTranslatedKeyMessage();
        } else if (t == Tool.PIN) {
            help = label("tip.pin", mc.options.keyUse.getTranslatedKeyMessage());
        } else if ((t == Tool.LESS || t == Tool.MORE) && WorkshopPlan.fixedSpacing()) {
            help = label("fixed");
        }
        if (b.h() == 30 && !t.enabled() && !(mc.player.getMainHandItem().getItem() instanceof BlockItem)) {
            help = label("choose");
        }
        if (key != null) name = name.copy().append("   [").append(key).append("]");
        int width = Math.min(g.guiWidth()-16, Math.min(212,Math.max(mc.font.width(name),mc.font.width(help))+12));
        var lines = mc.font.split(help,width-12);
        int height = 20+lines.size()*11;
        int x = Math.clamp(b.x()+b.w()/2-width/2, 6, g.guiWidth()-width-6);
        int y = b.y() == 21 ? 66 : b.y()-height-(b.slot() >= 0 ? 5 : 18);
        if (b.h() == 30 && mc.player.isCreative() && height <= 49) y = b.y()+b.h()+4;
        g.nextStratum();
        g.fill(x,y,x+width,y+height,0xFC08151B);
        g.fill(x,y,x+2,y+height,MINT);
        text(g,name,x+6,y+5,width-12,MINT);
        for (var line : lines) {
            g.text(mc.font,line,x+6,y+17,TEXT,false);
            y += 11;
        }
    }

    private static void text(GuiGraphicsExtractor g, Component c, int x, int y, int w, int color) {
        var font = Minecraft.getInstance().font;
        if (font.width(c) <= w) g.text(font,c,x,y,color,false);
        else g.text(font,font.plainSubstrByWidth(c.getString(),w-8)+"…",x,y,color,false);
    }

    private static Component hud(String id, Object... args) {
        return Component.translatable("hud.veilmatics."+id,args);
    }
}
