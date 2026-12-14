package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.item.BlockItem;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.BlockHitResult;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.event.RenderHudLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

@EventBusSubscriber(value = Dist.CLIENT, modid = Veilmatics.MOD_ID)
public final class WorkshopHud {
    private static final int MINT = 0xFF84EBCB;
    private static final int AMBER = 0xFFFFCA76;
    private static final int LILAC = 0xFFD6B6FF;
    private static final int MUTED = 0xFFCDD9E3;

    private static boolean showing;
    private static boolean lastPlanning;
    private static long hintsStarted;

    private record Row(FormattedCharSequence text, int color) {}

    private WorkshopHud() {}

    @SubscribeEvent
    public static void hideCrosshair(RenderHudLayerEvent.Pre event) {
        if (VanillaHudLayers.CROSSHAIR.equals(event.getName()) && CameraController.controlsActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        showing = false;
    }

    @SubscribeEvent
    public static void render(RenderHudEvent.Post event) {
        if (!CameraController.active()) {
            showing = false;
            return;
        }
        if (!CameraController.controlsActive()) return;
        var mc = Minecraft.getInstance();
        if (mc.gui.hud.isHidden() || mc.gui.screen() != null || mc.player == null) return;

        var graphics = event.getGuiGraphics();
        var pos = WorkshopPicking.target();
        boolean planning = CameraController.planning();
        boolean reachable = WorkshopPicking.reachable();
        boolean support = planning && reachable && mc.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(pos.below());
        boolean drawing = planning && (WorkshopPlan.anchorCount() > 0 || WorkshopPlan.confirmed());
        boolean needsSupport = drawing && pos != null && WorkshopPlan.preview().stream()
                .anyMatch(cell -> cell.status() == Status.SUPPORT_NEEDED && pos.equals(cell.pos()));
        int color = needsSupport ? LILAC : pos == null ? MUTED : reachable ? MINT : AMBER;
        var title = label(planning ? "planning" : "follow", CameraController.layer())
                .copy().append("  ·  ").append(label(switch ((int) CameraController.yaw()) {
                    case 90 -> "west";
                    case 180 -> "north";
                    case 270 -> "east";
                    default -> "south";
                }));
        String status = needsSupport ? "target_needs_support" : support ? "support" : reachable ? "reachable" : "blocked";
        var target = pos == null ? label("empty") : label(status, pos.getX(), pos.getY(), pos.getZ());
        var lines = new ArrayList<>(List.of(title, target));
        if (drawing) {
            addPlan(lines);
        } else if (planning && mc.player.getMainHandItem().getItem() instanceof BlockItem) {
            lines.add(label("start", key(ClientEntry.ANCHOR)));
        }
        long now = System.nanoTime();
        if (!showing || lastPlanning != planning) {
            showing = true;
            lastPlanning = planning;
            hintsStarted = now;
        }
        if (!drawing && now - hintsStarted < 8_000_000_000L) {
            var modes = label("modes", ClientEntry.TOGGLE.getTranslatedKeyMessage(),
                    ClientEntry.PLAN.getTranslatedKeyMessage());
            var view = label("view", ClientEntry.LEFT.getTranslatedKeyMessage(),
                    ClientEntry.RIGHT.getTranslatedKeyMessage());
            lines.add(modes);
            lines.add(view);
            if (planning) {
                var keys = mc.options;
                lines.add(label("pan", keys.keyUp.getTranslatedKeyMessage(), keys.keyLeft.getTranslatedKeyMessage(),
                        keys.keyDown.getTranslatedKeyMessage(), keys.keyRight.getTranslatedKeyMessage()));
            }
            lines.add(label("hotbar"));
        }

        int step = mc.font.lineHeight + 3;
        int wrapWidth = Math.max(1, Math.min(176, graphics.guiWidth() - 24));
        int maxRows = Math.max(0, (graphics.guiHeight() - 19) / step);
        var rows = new ArrayList<Row>();
        int width = 0;
        for (int i = 0; i < lines.size(); i++) {
            for (var row : mc.font.split(lines.get(i), wrapWidth)) {
                if (rows.size() >= maxRows) break;
                rows.add(new Row(row, i == 0 ? MINT : i == 1 ? color : MUTED));
                width = Math.max(width, mc.font.width(row));
            }
        }
        int bottom = 13 + step * rows.size();
        graphics.fill(6, 6, 18 + width, bottom, 0xD0111D26);
        graphics.fill(6, 6, 8, bottom, MINT);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            graphics.text(mc.font, row.text(), 13, 11 + i * step, row.color());
        }
        drawCursor(graphics, (int) CameraController.cursorX(), (int) CameraController.cursorY(), color);
    }

    private static Component key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().copy().withColor(MINT & 0xFFFFFF);
    }

    private static void addPlan(List<Component> lines) {
        var total = label("total", WorkshopPlan.preview().size(), WorkshopPlan.count(Status.READY)).copy();
        int built = WorkshopPlan.count(Status.BUILT);
        if (built > 0) total.append("   ").append(label("built", built));
        lines.add(total);
        var warnings = Component.empty();
        addWarning(warnings, Status.BLOCKED, "obstructed");
        addWarning(warnings, Status.MISSING, "missing");
        addWarning(warnings, Status.FAR, "far");
        if (!warnings.getSiblings().isEmpty()) lines.add(warnings.withColor(AMBER & 0xFFFFFF));
        int needsSupport = WorkshopPlan.count(Status.SUPPORT_NEEDED);
        if (needsSupport > 0) {
            lines.add(label("needs_support", needsSupport).copy().withColor(LILAC & 0xFFFFFF));
        }
        if (WorkshopPlan.overflow()) {
            lines.add(label("limit", BuildRoute.MAX_CELLS).copy().withColor(AMBER & 0xFFFFFF));
        }
        if (WorkshopPlan.confirmed()) {
            lines.add(label("locked", WorkshopPlan.xFirst() ? "X→Z" : "Z→X", WorkshopPlan.spacing()));
        }
        if (WorkshopPlan.timedOut()) {
            lines.add(label("timeout", key(ClientEntry.CONFIRM)).copy().withColor(AMBER & 0xFFFFFF));
            lines.add(label("cancel", key(ClientEntry.CLEAR)));
            return;
        }
        if (WorkshopPlan.waiting() || WorkshopPlan.running()) {
            var progress = label(WorkshopPlan.waiting() ? "waiting" : "running");
            lines.add(progress.copy().append("   ").append(label("cancel", key(ClientEntry.CLEAR))));
            return;
        }
        if (WorkshopPlan.confirmed()) {
            if (WorkshopPlan.turned()) {
                lines.add(label("turned", key(ClientEntry.CONFIRM)).copy().withColor(AMBER & 0xFFFFFF));
            } else {
                lines.add(label("retry", key(ClientEntry.CONFIRM)));
            }
            lines.add(label("unlock", key(ClientEntry.UNDO)).copy().append("   ")
                    .append(label("clear", key(ClientEntry.CLEAR))));
            return;
        }
        lines.add(label("route", key(ClientEntry.AXIS), WorkshopPlan.xFirst() ? "X→Z" : "Z→X",
                key(ClientEntry.DECREASE), key(ClientEntry.INCREASE), WorkshopPlan.spacing()));
        var action = label("add", key(ClientEntry.ANCHOR)).copy();
        if (!WorkshopPlan.overflow()) action.append("   ").append(label("build", key(ClientEntry.CONFIRM)));
        lines.add(action);
        lines.add(label("edit", key(ClientEntry.UNDO), key(ClientEntry.CLEAR)));
    }

    private static void addWarning(MutableComponent warnings, Status status, String name) {
        int count = WorkshopPlan.count(status);
        if (count == 0) return;
        if (!warnings.getSiblings().isEmpty()) warnings.append("   ");
        warnings.append(label(name, count));
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("hud.veilmatics." + key, args);
    }

    private static void drawCursor(GuiGraphicsExtractor graphics, int x, int y, int color) {
        graphics.nextStratum();
        graphics.fill(x - 5, y - 1, x + 6, y + 2, 0xDF081219);
        graphics.fill(x - 1, y - 5, x + 2, y + 6, 0xDF081219);
        graphics.fill(x - 4, y, x + 5, y + 1, color);
        graphics.fill(x, y - 4, x + 1, y + 5, color);
    }
}
