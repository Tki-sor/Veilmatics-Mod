package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FactorySpace.Legend;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortReadout;
import io.github.tki_sor.veilmatics.server.PortStencil;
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
    private static final int POLL = 12, MAX_AGE = 42;
    private static final int PANEL = 0xE00A171F, PAPER = 0xFFE3ECE7;
    private static final EnumMap<Direction, Component> SIDES = new EnumMap<>(Direction.class);
    static {
        for (Direction side : Direction.values()) {
            SIDES.put(side, Component.translatable("factory.veilmatics.side." + side.getName()));
        }
    }

    private static @Nullable Target selected;
    private static @Nullable Legend previous;
    private static @Nullable Choice choice;
    private static int ticket, requestAt = -100, previousWidth, previousHeight;
    private static final class Target {
        final ClientLevel level;
        final BlockPos pos;
        final PortStencil type;
        final Component[] labels;
        @Nullable MachinePorts wiring;
        int refreshed;
        int missed;

        Target(ClientLevel level, BlockPos pos, PortStencil type) {
            this.level = level;
            this.pos = pos.immutable();
            this.type = type;
            this.labels = type.roles().stream().map(role -> MachineRoleLabels.name(type, role)).toArray(Component[]::new);
        }

        boolean present(Minecraft mc) {
            return mc.level == level && mc.player != null && level.hasChunkAt(pos)
                    && PortStencil.of(level.getBlockState(pos)) == type
                    && mc.player.isWithinBlockInteractionRange(pos, 0);
        }
    }
    private record Choice(PortStencil type, Role role, int until) {}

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
        });
    }

    @SubscribeEvent
    static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        selected = null;
        previous = null;
        choice = null;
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
        if (pos == null && selected != null && contains(CameraController.cursorX(), CameraController.cursorY())) pos = selected.pos;
        if (pos == null) pos = WorkshopPicking.target();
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
        int now = player.tickCount;
        if (now - requestAt < (selected.wiring == null ? 4 : POLL) && now >= requestAt) return;
        requestAt = now;
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(pos, ticket, type.ordinal(), false));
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

    static boolean click(double x, double y) {
        int index = row(x, y);
        if (index < 0 || selected == null) return false;
        var target = selected;
        choice = new Choice(target.type, target.type.roles().get(index), Minecraft.getInstance().player.tickCount + 40);
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(target.pos, ++ticket, target.type.ordinal(), true));
        return true;
    }

    static Role start(PortStencil type) {
        var picked = choice;
        choice = null;
        return picked != null && type == picked.type && Minecraft.getInstance().player.tickCount <= picked.until
                ? picked.role : type.roles().getFirst();
    }

    static boolean active() { return selected != null && selected.wiring != null; }

    static void draw(GuiGraphicsExtractor g, FactorySpace space) {
        var target = selected;
        var old = previous;
        previous = null;
        var mc = Minecraft.getInstance();
        if (target == null || target.wiring == null || !target.present(mc)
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
        var legend = old != null && old.at(mx, my) >= 0 && g.guiWidth() == previousWidth
                && g.guiHeight() == previousHeight && space.free(old.rect())
                ? old : space.legend(anchor.x(), anchor.y(), width, target.labels.length);
        if (legend == null) return;
        int hovered = legend.at(mx, my);
        if (hovered >= 0) {
            var side = target.wiring.side(target.type.roles().get(hovered));
            var face = projection.project(center.relative(side, .53));
            if (face != null) anchor = face;
        }
        int ink = hovered < 0 ? 0xFFADBFC1 : MachineRoleLabels.color(target.type.roles().get(hovered));
        FactoryLabels.leader(g, space, legend.rect(), anchor.x(), anchor.y(), ink);
        int w = legend.columnWidth(), h = legend.rowHeight();
        for (int i = 0; i < target.labels.length; i++) {
            int x = legend.x(i), y = legend.y(i);
            var role = target.type.roles().get(i);
            int color = MachineRoleLabels.color(role);
            var side = SIDES.get(target.wiring.side(role));
            int compass = font.width(side);
            g.fill(x, y, x+w-1, y+h, i == hovered ? 0xFC315056 : PANEL);
            if (i == hovered) g.fill(x, y, x+2, y+h, color);
            glyph(g, x+4, y+(h-7)/2, role, color);
            int line = y + (h-8)/2;
            WorkshopHud.text(g, target.labels[i], x+14, line, w-20-compass, i == hovered ? color : PAPER);
            g.text(font, side, x+w-compass-4, line, color, false);
        }
        previousWidth = g.guiWidth();
        previousHeight = g.guiHeight();
        previous = legend;
        space.reserve(legend.rect());
    }

    /// Shape carries the same information as colour, even without a hue cue.
    private static void glyph(GuiGraphicsExtractor g, int x, int y, Role role, int color) {
        switch (role) {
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
