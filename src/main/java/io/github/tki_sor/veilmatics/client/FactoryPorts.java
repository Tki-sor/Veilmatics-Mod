package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FactorySpace.Focus;
import io.github.tki_sor.veilmatics.client.FactorySpace.Legend;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortReadout;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.WorkshopMeter.Reading;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The selection is local. Face bindings are server data and are never guessed
/// from a default diagram. Selecting a row opens the real menu on that role;
/// the normal serial check there still guards every edit.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class FactoryPorts {
    private static final int POLL = 12, MAX_AGE = 30;
    private static final int PANEL = 0xE00A171F, PAPER = 0xFFE3ECE7;
    private static final EnumMap<Direction, Component> SIDES = new EnumMap<>(Direction.class);
    static {
        for (Direction side : Direction.values()) {
            SIDES.put(side, Component.translatable("factory.veilmatics.side." + side.getName()));
        }
    }

    private static @Nullable Target selected;
    private static @Nullable Legend previous;
    private static int ticket, requestAt = -100, previousWidth, previousHeight;
    private static final class Target {
        final ClientLevel level;
        final BlockPos pos;
        final PortStencil type;
        final Component[] labels;
        @Nullable MachinePorts wiring;
        Reading reading = Reading.NONE;
        boolean pinned;
        int refreshed;
        int missed;
        int dwell;
        int program = -1;
        final FactorySpace.Approach approach = new FactorySpace.Approach();

        Target(ClientLevel level, BlockPos pos, PortStencil type) {
            this.level = level;
            this.pos = pos.immutable();
            this.type = type;
            labels = new Component[type.roles().size()];
            refreshLabels();
        }

        void refreshLabels() {
            int next = (type == PortStencil.ELECTROLYSIS || type == PortStencil.ASSEMBLER
                    || type == PortStencil.INFUSER)
                    && level.getBlockEntity(pos) instanceof ProcessBuffer machine ? machine.recipe() : 0;
            if (next == program) return;
            program = next;
            for (int i = 0; i < labels.length; i++)
                labels[i] = MachineRoleLabels.name(type, type.roles().get(i), program);
        }

        int mode() {
            if (type == PortStencil.PUMP && level.getBlockEntity(pos) instanceof HydraulicDrive pump) return pump.mode();
            if (type != PortStencil.ELECTROLYSIS && type != PortStencil.ASSEMBLER
                    && type != PortStencil.FURNACE && type != PortStencil.STEAM && type != PortStencil.INFUSER) return -1;
            if (!(level.getBlockEntity(pos) instanceof ProcessBuffer machine)) return -1;
            return machine.mode();
        }

        @Nullable Role faultPort(int mode) {
            if (mode != ProcessBuffer.NO_STOCK && mode != ProcessBuffer.JAMMED && mode != ProcessBuffer.DRY)
                return null;
            return level.getBlockEntity(pos) instanceof ProcessBuffer unit ? unit.faultPort() : null;
        }

        boolean present(Minecraft mc) {
            return mc.level == level && mc.player != null && level.hasChunkAt(pos)
                    && PortStencil.of(level.getBlockState(pos)) == type
                    && mc.player.isWithinBlockInteractionRange(pos, 0);
        }
    }

    private FactoryPorts() {}

    @SubscribeEvent
    static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(PortReadout.Wiring.TYPE, (msg, ctx) -> {
            var target = selected;
            if (target == null || msg.ticket() != ticket || !target.pos.equals(msg.pos())
                    || target.type.ordinal() != msg.machine()) return;
            var mc = Minecraft.getInstance();
            if (!target.present(mc)) return;
            var state = target.level.getBlockState(target.pos);
            var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            var wiring = new MachinePorts(target.type, front, msg.overrides());
            if (!wiring.valid()) return;
            target.refreshed = mc.player.tickCount;
            target.wiring = wiring;
            target.reading = msg.reading();
        });
    }

    @SubscribeEvent
    static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        selected = null;
        previous = null;
        requestAt = -100;
        ++ticket;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!WorkshopDock.visible() || mc.level == null || mc.player == null) {
            selected = null;
            previous = null;
            return;
        }
        var player = mc.player;
        var pos = WorkshopTarget.blockPosition(mc);
        boolean pinned = pos != null;
        if (selected != null) {
            double x = CameraController.cursorX(), y = CameraController.cursorY();
            var window = mc.getWindow();
            boolean live = !pinned && previous != null && selected.wiring != null && selected.present(mc)
                    && window.getGuiScaledWidth() == previousWidth && window.getGuiScaledHeight() == previousHeight;
            boolean approaching = selected.approach.heading(live ? previous : null, x, y);
            if (live && (approaching || previous.at(x, y) >= 0)) pos = selected.pos;
        }
        if (pos == null) pos = WorkshopPicking.target();
        if (pos != null && pos.getY() > WorkshopCutaway.ceiling()) {
            selected = null;
            previous = null;
            return;
        }
        var type = pos != null && mc.level.hasChunkAt(pos) ? PortStencil.of(mc.level.getBlockState(pos)) : null;
        if (pos == null || type == null || !player.isWithinBlockInteractionRange(pos, 0)) {
            // Allow a short crossing over bare terrain on the way to a displaced row.
            if (selected != null && (selected.missed++ >= 4 || !selected.present(mc))) {
                selected = null;
                previous = null;
            }
            return;
        }
        if (selected == null || selected.type != type || !selected.pos.equals(pos) || selected.level != mc.level) {
            selected = new Target(mc.level, pos, type);
            previous = null;
            ++ticket;
        }
        selected.missed = 0;
        selected.refreshLabels();
        if (selected.pinned != pinned) {
            selected.pinned = pinned;
            // Ignore a late hover-only answer after selection and vice versa.
            ++ticket;
            selected.reading = Reading.NONE;
            selected.dwell = 0;
            previous = null;
        }
        // A sweep over a factory full of adjacent machines is not an inspection.
        // Pinning with Ctrl+click is immediate, pointing waits a fifth of a second.
        if (!pinned && selected.dwell < 4 && ++selected.dwell < 4) return;
        int now = player.tickCount;
        if (selected.wiring != null && now - selected.refreshed > MAX_AGE) {
            selected.wiring = null;
            previous = null;
        }
        boolean first = selected.wiring == null || selected.dwell == 0;
        if (now - requestAt < (first ? 4 : POLL) && now >= requestAt) return;
        selected.dwell = 4;
        requestAt = now;
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(pos, ticket, type.ordinal(), 0, pinned));
    }

    private static int row(double x, double y) {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        if (previous == null || selected == null || selected.wiring == null
                || window.getGuiScaledWidth() != previousWidth || window.getGuiScaledHeight() != previousHeight
                || !selected.present(mc)) return -1;
        return previous.at(x, y);
    }

    static boolean contains(double x, double y) { return row(x, y) >= 0; }

    static @Nullable Component pointHint() {
        int i = row(CameraController.cursorX(), CameraController.cursorY());
        if (i < 0 || selected == null || selected.wiring == null) return null;
        // Long names can fill a whole row. The call to action must survive even
        // then. Translate the compass into the exact face used by the editor.
        var wiring = selected.wiring;
        var role = selected.type.roles().get(i);
        Direction local = PortPlan.local(wiring.front(), wiring.side(role));
        return Component.translatable("factory.veilmatics.inspect", MachineRoleLabels.relative(local));
    }

    static boolean click(double x, double y) {
        int index = row(x, y);
        if (index < 0 || selected == null) return false;
        var target = selected;
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(target.pos, ++ticket, target.type.ordinal(), index + 1));
        return true;
    }

    static boolean active() { return selected != null && selected.wiring != null; }

    static boolean targets(@Nullable BlockPos pos) {
        return selected != null && selected.wiring != null && selected.pos.equals(pos);
    }

    static @Nullable MachinePorts wiring(BlockPos pos) {
        var target = selected;
        var mc = Minecraft.getInstance();
        if (target == null || !target.pos.equals(pos) || !target.present(mc)
                || pos.getY() > WorkshopCutaway.ceiling() || mc.player.tickCount-target.refreshed > MAX_AGE) return null;
        return target.wiring;
    }

    static @Nullable Component state(@Nullable BlockPos pos) {
        if (!targets(pos) || selected == null || !selected.present(Minecraft.getInstance())) return null;
        int mode = selected.mode();
        return mode < 0 ? null : MachineRoleLabels.status(selected.type, mode, selected.faultPort(mode));
    }

    static int hue(@Nullable BlockPos pos, int fallback) {
        if (!targets(pos) || selected == null || !selected.present(Minecraft.getInstance())) return fallback;
        return switch (selected.mode()) {
            case ProcessBuffer.IDLE, ProcessBuffer.PAUSED -> 0xFFC1CDD0;
            case ProcessBuffer.NO_STOCK, ProcessBuffer.DRY, ProcessBuffer.UNPOWERED, ProcessBuffer.JAMMED -> 0xFFFFB475;
            default -> fallback;
        };
    }

    static @Nullable Focus focus(GuiGraphicsExtractor g) {
        var target = selected;
        if (target == null || target.wiring == null || !WorkshopDock.visible()
                || !target.present(Minecraft.getInstance()) || target.pos.getY() > WorkshopCutaway.ceiling()) return null;
        var projection = PlantProjection.current(g);
        if (projection == null) return null;
        var anchor = projection.project(Vec3.atCenterOf(target.pos));
        if (anchor == null) return null;
        return new Focus(anchor.x(), anchor.y(), clearance(g.guiHeight(), anchor.distance()), g.guiHeight());
    }

    private static int clearance(int height, double distance) {
        return Math.clamp((int)Math.round(1.2 * height / Math.max(1, distance)), 12, 42);
    }

    static void draw(GuiGraphicsExtractor g, FactorySpace space) {
        var target = selected;
        var old = previous;
        previous = null;
        var mc = Minecraft.getInstance();
        if (target == null || target.wiring == null || !target.present(mc)
                || target.pos.getY() > WorkshopCutaway.ceiling()
                || mc.player.tickCount - target.refreshed > MAX_AGE) return;
        var projection = PlantProjection.current(g);
        if (projection == null) return;
        var center = Vec3.atCenterOf(target.pos);
        var anchor = projection.project(center);
        if (anchor == null) return;
        var font = mc.font;
        int width = 0;
        for (int i = 0; i < target.labels.length; i++) {
            Direction side = target.wiring.side(target.type.roles().get(i));
            width = Math.max(width, 23 + font.width(target.labels[i]) + font.width(SIDES.get(side)));
        }
        double mx = CameraController.cursorX(), my = CameraController.cursorY();
        // Keep a hovered key still while the camera eases, but never when another
        // HUD element needs its space or when the GUI scale has changed.
        int clearance = clearance(g.guiHeight(), anchor.distance());
        int midX = anchor.x(), midY = anchor.y();
        var legend = old != null && old.at(mx, my) >= 0 && g.guiWidth() == previousWidth
                && g.guiHeight() == previousHeight && space.free(old.rect())
                ? old : space.legend(anchor.x(), anchor.y(), width, target.labels.length, clearance);
        if (legend == null) return;
        int hovered = legend.at(mx, my);
        if (hovered >= 0) {
            var side = target.wiring.side(target.type.roles().get(hovered));
            var face = projection.project(center.relative(side, .53));
            if (face != null) anchor = face;
        }
        // A corner of a projected housing may be visible even when its centre
        // is under the status band. Use the nearest exposed point on the lid.
        if (!space.visible(anchor.x(), anchor.y())) {
            int best = Integer.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                var top = projection.project(center.x + .43*dx, center.y + .48, center.z + .43*dz);
                if (top == null || !space.clear(top.x()-1, top.y()-1, top.x()+2, top.y()+2)) continue;
                int distance = dx*dx + dz*dz;
                if (distance < best) { best = distance; anchor = top; }
            }
        }
        int ink = hovered < 0 ? 0xFF96EDDF : MachineRoleLabels.color(target.type, target.type.roles().get(hovered));
        FactoryLabels.leader(g, space, legend.rect(), anchor.x(), anchor.y(), ink);
        int w = legend.columnWidth(), h = legend.rowHeight();
        int mode = target.mode();
        Role checked = target.faultPort(mode);
        Component detail = null;
        for (int i = 0; i < target.labels.length; i++) {
            int x = legend.x(i), y = legend.y(i);
            var role = target.type.roles().get(i);
            var symbol = MachineRoleLabels.symbol(target.type, role);
            int color = MachineRoleLabels.color(target.type, role);
            var side = SIDES.get(target.wiring.side(role));
            int compass = font.width(side);
            g.fill(x, y, x+w-1, y+h, i == hovered ? 0xFC315056 : PANEL);
            boolean stopped = MachineRoleLabels.fault(target.type, mode, role, checked);
            boolean slim = w < 50 && !stopped;
            if (i == hovered) g.fill(x, y, x+2, y+h, color);
            if (stopped) {
                int top = y + (h - 8) / 2;
                g.fill(x+6, top, x+8, top+5, 0xFFFFBC70);
                g.fill(x+6, top+6, x+8, top+8, PAPER);
            } else if (slim) {
                g.fill(x+2,y+2,x+3,y+h-2,color);
            } else glyph(g, x+4, y+(h-7)/2, symbol, color);
            int line = y + (h-8)/2, inset = slim ? 5 : 14;
            int room = w - inset - 6 - compass;
            if (i == hovered) {
                if (stopped) detail = MachineRoleLabels.status(target.type, mode, checked)
                        .copy().append(" · ").append(target.labels[i]);
                else if (font.width(target.labels[i]) > room) detail = target.labels[i];
            }
            WorkshopHud.text(g, target.labels[i], x+inset, line, room, i == hovered ? color : PAPER);
            g.text(font, side, x+w-compass-4, line, color, false);
        }
        previousWidth = g.guiWidth();
        previousHeight = g.guiHeight();
        previous = legend;
        space.reserve(legend.rect());
        if (detail != null) expanded(g, space, detail, ink, (int)mx, (int)my, midX, midY, clearance);
    }

    /// Hover, never a new permanent strip. This note has no hitbox and only
    /// appears in a vacant pocket next to the original, unchanged row.
    private static void expanded(GuiGraphicsExtractor g, FactorySpace space, Component detail,
                                 int ink, int mx, int my, int x, int y, int gap) {
        var font = Minecraft.getInstance().font;
        int pixels = font.width(detail);
        for (int measure = Math.min(160, pixels); measure >= Math.min(64, pixels); measure -= 24) {
            var lines = font.split(detail, measure);
            if (lines.size() > 5) return;
            int width = 0;
            for (var line : lines) width = Math.max(width, font.width(line));
            var box = space.detail(mx, my, width+11, 6 + 11*lines.size(), x, y, gap);
            if (box == null || !box.touches(mx, my, 1, 1, 78)) continue;
            g.fill(box.x(),box.y(),box.right(),box.bottom(),0xFA101E26);
            g.fill(box.x(),box.y()+2,box.x()+2,box.bottom()-2,ink);
            int top = box.y()+4;
            for (var line : lines) {
                g.text(font,line,box.x()+6,top,PAPER,false);
                top += 11;
            }
            space.reserve(box);
            return;
        }
    }

    /// Shape carries the same information as colour, even without a hue cue.
    private static void glyph(GuiGraphicsExtractor g, int x, int y, Role role, int color) {
        switch (role) {
            case CELL -> {
                g.fill(x+2, y, x+5, y+1, color);
                g.fill(x+1, y+1, x+6, y+7, color);
                g.fill(x+2, y+2, x+5, y+6, PANEL);
                g.fill(x+2, y+3, x+5, y+6, color);
            }
            case WATER, COOLING, MEDIUM -> {
                g.fill(x+3, y, x+4, y+7, color);
                g.fill(x+2, y+2, x+5, y+7, color);
                g.fill(x+1, y+4, x+6, y+6, color);
                g.fill(x+2, y+5, x+3, y+6, PAPER);
            }
            case POWER, POWER_OUT, HEAT_IN, HEAT_OUT, FUEL, SHAFT -> {
                for (int i = 0; i < 4; i++) {
                    g.fill(x+3-i, y+i, x+6-i, y+i+1, color);
                    g.fill(x+4-i, y+3+i, x+7-i, y+4+i, color);
                }
            }
            default -> {
                boolean output = role == Role.PRODUCT || role == Role.BYPRODUCT;
                int stem = output ? x : x + 6;
                g.fill(stem, y+1, stem+1, y+6, color);
                g.fill(x+1, y+3, x+6, y+4, color);
                for (int i = 0; i <= 2; i++) {
                    int px = output ? x+6-i : x+5-i;
                    g.fill(px, y+3-i, px+1, y+4-i, color);
                    g.fill(px, y+3+i, px+1, y+4+i, color);
                }
            }
        }
    }
}
