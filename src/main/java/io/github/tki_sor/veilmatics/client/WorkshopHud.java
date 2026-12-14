package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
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
        int color = pos == null ? MUTED : reachable ? MINT : AMBER;
        var title = label(planning ? "planning" : "follow", CameraController.layer())
                .copy().append("  ·  ").append(label(switch ((int) CameraController.yaw()) {
                    case 90 -> "west";
                    case 180 -> "north";
                    case 270 -> "east";
                    default -> "south";
                }));
        String status = support ? "support" : reachable ? "reachable" : "blocked";
        var target = pos == null ? label("empty") : label(status, pos.getX(), pos.getY(), pos.getZ());
        var lines = new ArrayList<>(List.of(title, target));
        long now = System.nanoTime();
        if (!showing || lastPlanning != planning) {
            showing = true;
            lastPlanning = planning;
            hintsStarted = now;
        }
        if (now - hintsStarted < 8_000_000_000L) {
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
