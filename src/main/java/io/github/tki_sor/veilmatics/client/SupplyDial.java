package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SupplyAudit;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.WorkshopTrim.*;

/// A short-lived instrument face, opened by an explicit tap with the probe.
/// It never polls the server. The top rule belongs to this wire; the two
/// offset rules below it compare upstream generation with accepted bids.
final class SupplyDial {
    private static final String KEY = "meter.veilmatics.audit.";
    private static @Nullable SupplyDial dial;

    private record Row(Component label, Component reading, int ink) {}
    private final WeakReference<ClientLevel> world;
    private final SupplyAudit audit;
    private final long opened;
    private final ArrayList<Row> rows = new ArrayList<>(6);
    private final Component title, wire;
    private final int delivered;
    private final int accent;

    private SupplyDial(ClientLevel level, SupplyAudit audit) {
        world = new WeakReference<>(level);
        opened = level.getGameTime();
        this.audit = audit;
        title = Component.translatable(KEY + (audit.partial() ? "partial" : "title"));
        wire = Component.translatable(KEY + "cable", EngineeringUnits.power(audit.throughW()));
        delivered = audit.generatedW() + audit.supportW();
        int shortage = audit.loadW() - delivered;
        boolean constraint = audit.signal() != SupplyAudit.Signal.NONE;
        accent = shortage > 0 || audit.missingW() > 0 ? ALERT : constraint ? COPPER : delivered > 0 ? CYAN : MUTED;
        if (audit.capacityW() > 0 || audit.generatedW() > 0) {
            add("output", EngineeringUnits.power(audit.generatedW()) + " / "
                    + EngineeringUnits.power(audit.capacityW()), CYAN);
            if (!constraint) add("spare", EngineeringUnits.power(Math.max(0, audit.capacityW() - audit.generatedW())), PAPER);
        }
        if (audit.supportW() > 0 || audit.reserveJ() >= 0)
            add("imported", EngineeringUnits.power(audit.supportW()), COPPER);
        add("load", EngineeringUnits.power(audit.loadW()), PAPER);
        if (shortage > 0) add("short", EngineeringUnits.power(shortage), ALERT);
        if (audit.missingW() > shortage) add("branch", EngineeringUnits.power(audit.missingW()), ALERT);
        if (constraint) {
            String condition = audit.signal().name().toLowerCase(java.util.Locale.ROOT);
            rows.add(new Row(Component.translatable(KEY + (audit.remote() ? "far" : "check")),
                    Component.translatable(KEY + condition), accent));
        }
        if (audit.reserveJ() >= 0) add("storage", EngineeringUnits.energy(audit.reserveJ()), COPPER);
        if (audit.lunarJ() >= 0) {
            add("bank", EngineeringUnits.energy(audit.lunarJ()), audit.lunarJ() > 0 ? CYAN : MUTED);
            /// A conversion at the observed load, not a forecast: a player may
            /// switch in another consumer, unlock a rack or resume charging.
            if (audit.lunarW() > 0 && audit.lunarJ() > 0) {
                var rate = Component.translatable(KEY + "at", EngineeringUnits.power(audit.lunarW()));
                double seconds = (double) audit.lunarJ() / audit.lunarW();
                rows.add(new Row(rate, Component.literal(EngineeringUnits.duration(seconds)), CYAN));
            }
        }
    }

    private void add(String name, String reading, int ink) {
        rows.add(new Row(Component.translatable(KEY + name), Component.literal(reading), ink));
    }

    static void open(ClientLevel level, SupplyAudit audit) {
        dial = new SupplyDial(level, audit);
    }

    static void tick(Minecraft mc) {
        var face = dial;
        if (face == null) return;
        var level = mc.level;
        if (level == null || mc.player == null || level != face.world.get() || mc.gui.screen() != null
                || level.getGameTime() - face.opened >= 80 || level.getGameTime() < face.opened
                || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())
                || !mc.player.isWithinBlockInteractionRange(face.audit.tap(), 2.0)) dial = null;
    }

    static boolean active() { return dial != null; }

    static void draw(GuiGraphicsExtractor g, FactorySpace space) {
        var face = dial;
        var level = Minecraft.getInstance().level;
        if (face == null || level == null || level != face.world.get()) return;
        var tap = face.audit.tap();
        if (tap.getY() > WorkshopCutaway.ceiling()) return;
        var state = PowerCableBlock.loaded(level, tap);
        if (state == null || !(state.getBlock() instanceof PowerCableBlock)) {
            dial = null;
            return;
        }
        var view = PlantProjection.current(g);
        if (view == null) return;
        var point = view.project(tap.getX() + .5, tap.getY() + .62, tap.getZ() + .5);
        if (point == null || !PowerLineOverlay.sight(level, view.eye(), tap)) return;
        face.paint(g, space, point.x(), point.y());
    }

    private void paint(GuiGraphicsExtractor g, FactorySpace space, int tx, int ty) {
        var font = Minecraft.getInstance().font;
        int width = Math.max(125, font.width(title) + font.width(wire) + 28);
        for (var row : rows) width = Math.max(width, font.width(row.label) + font.width(row.reading) + 24);
        int height = 31 + 12 * rows.size();
        var panel = space.place(tx, ty, width, height, 14);
        if (panel == null) return;
        FactoryLabels.leader(g, space, panel, tx, ty, accent);
        space.reserve(panel);
        int top = panel.y(), left = panel.x() + 6, right = panel.right() - 6;
        var box = new WorkshopDock.Button(WorkshopDock.Tool.PANEL, panel.x(), top, width, height, -1);
        WorkshopTrim.plate(g, box, PANEL, accent);
        g.fill(left, top + 5, left + 3, top + 12, accent);
        g.text(font, title, left + 7, top + 5, PAPER, false);
        g.text(font, wire, right - font.width(wire), top + 5, accent, false);
        int track = right - left;
        g.fill(left, top + 15, right, top + 17, LIFT);
        int current = unit(track, audit.throughW(), Electrical.CABLE_W);
        if (current > 0) g.fill(left, top + 15, left + current, top + 17, CYAN);
        int need = unit(track, audit.throughW() + audit.missingW(), Electrical.CABLE_W);
        if (need > current) g.fill(left + current, top + 15, left + need, top + 17, ALERT);
        int y = top + 21;
        for (var row : rows) {
            g.text(font, row.label, left, y, MUTED, false);
            g.text(font, row.reading, right - font.width(row.reading), y, row.ink, false);
            y += 12;
        }
        int max = Math.max(audit.capacityW(), Math.max(delivered, audit.loadW()));
        int local = left + unit(track, audit.generatedW(), max), supply = left + unit(track, delivered, max);
        int load = left + unit(track, audit.loadW(), max);
        g.fill(left, y, right, y + 5, FACE);
        if (left < local) g.fill(left, y, local, y + 2, CYAN);
        if (local < supply) g.fill(local, y, supply, y + 2, COPPER);
        if (left < load) g.fill(left, y + 3, load, y + 5, PAPER);
        if (supply < load) g.fill(supply, y + 3, load, y + 5, ALERT);
    }

    private static int unit(int width, int value, int limit) {
        if (limit <= 0 || value <= 0) return 0;
        return Math.clamp((long) width * value / limit, 1, width);
    }
}
