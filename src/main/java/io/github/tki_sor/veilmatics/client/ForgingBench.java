package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// The drawing and its hit targets use the same coordinates. A press only
/// selects a connection on the existing port sheet: no port edits or packets.
final class ForgingBench {
    private ForgingBench() {}

    static Component line(String key, Object... params) {
        return Component.translatable("machine_ports.veilmatics.gauge." + key, params);
    }

    static @Nullable Role target(@Nullable PortStencil type, double x, double y) {
        if (x < 4 || x >= 200 || y < 4 || y >= 118) return null;
        if (type == PortStencil.CONDENSER || type == PortStencil.THERMO) return TwinWells.target(type,x,y);
        if (type == PortStencil.COPPICE) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 40) return Role.WATER;
            if (x >= 135) return Role.PRODUCT;
            return null;
        }
        if (type == PortStencil.PAN) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 58) return Role.SHAFT;
            if (x >= 155) return Role.PRODUCT;
            return null;
        }
        if (type == PortStencil.BUCKET_DOCK) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 35 || x < 155 && y >= 76) return Role.WATER;
            return x < 77 ? Role.FEED : x >= 146 ? Role.PRODUCT : null;
        }
        if (type == PortStencil.CASTER) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 31) return y < 65 ? Role.FEED : Role.FUEL;
            if (x < 55) return Role.WATER;
            return x >= 166 ? Role.PRODUCT : null;
        }
        if (type == PortStencil.LATHE) {
            if (y >= 96) return Role.POWER;
            if (y < 20) return null;
            return x < 38 ? Role.FEED : x >= 166 ? Role.PRODUCT : null;
        }
        if (type == PortStencil.WIRE) {
            if (y >= 89) return x < 95 ? Role.SHAFT : Role.POWER;
            if (y < 20) return null;
            return x < 52 ? Role.FEED : x >= 151 ? Role.PRODUCT : null;
        }
        if (type == PortStencil.KILN) {
            if (y < 20 || y >= 97) return null;
            if (x < 57) return y < 57 ? Role.FEED : Role.FUEL;
            if (x >= 148) return Role.PRODUCT;
        } else if (type == PortStencil.HOIST) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 35) return Role.WATER;
            if (x < 73) return Role.SHAFT;
            if (x >= 140) return Role.PRODUCT;
        } else if (type == PortStencil.BLAST) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 35) return Role.WATER;
            if (x < 73) return y < 57 ? Role.FEED : Role.FUEL;
            if (x >= 133) return Role.PRODUCT;
        } else if ((type == PortStencil.CRUSHER || type == PortStencil.CRUSHER_ROLL) || type == PortStencil.SALVAGE) {
            if (y >= 98) return type==PortStencil.CRUSHER_ROLL ? null : Role.POWER;
            if (y < 20) return null;
            if (x < 56) return Role.FEED;
            if (x >= 135) return y < 58 ? Role.PRODUCT : Role.BYPRODUCT;
        } else if (type == PortStencil.RETORT || type == PortStencil.PLATING || type == PortStencil.POLISHER || type == PortStencil.GLASS) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 35) return Role.WATER;
            if (x < 74) return y < 61 ? Role.FEED : Role.REAGENT;
            if (x >= 140) return type == PortStencil.RETORT && y < 58 ? Role.COOLING : Role.PRODUCT;
        } else if (type == PortStencil.RIFFLE || type == PortStencil.MAGNET || type == PortStencil.SAWMILL) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 35) return Role.WATER;
            if (x < 67) return Role.FEED;
            if (x >= 140) return y < 58 ? Role.PRODUCT : Role.BYPRODUCT;
        } else if (type == PortStencil.SWAGE) {
            if (y >= 98) return Role.POWER;
            if (y < 20) return null;
            if (x < 93) return y < 58 ? Role.FEED : Role.REAGENT;
            if (x >= 140) return y < 58 ? Role.PRODUCT : Role.BYPRODUCT;
        }
        return null;
    }

    static Component face(MachinePortsMenu menu, Role role) {
        var ports = menu.ports();
        return ports == null ? Component.empty()
                : Component.translatable("machine_ports.veilmatics.world." + ports.side(role).getName());
    }

    static void header(GuiGraphicsExtractor g, Identifier sheet, MachinePortsMenu menu, Component mode) {
        background(g, sheet);
        header(g, menu, mode);
    }

    static void header(GuiGraphicsExtractor g, MachinePortsMenu menu, Component mode) {
        var status = MachineRoleLabels.status(menu.machine(), menu.mode(), menu.faultPort());
        int ink = switch (menu.mode()) {
            case ProcessBuffer.RUNNING -> MINT;
            case ProcessBuffer.IDLE, ProcessBuffer.PAUSED, ProcessBuffer.NO_STOCK -> SILVER;
            default -> RED;
        };
        g.fill(8, 7, 11, 14, ink);
        text(g, status, 54, 6, 77, ink);
        text(g, mode, 149, 6, 96, PAPER);
    }

    /// Watts are measured on the grid. This meter is the current paid share
    /// of one stroke, not a claim about the next one or recent production.
    static void meter(GuiGraphicsExtractor g, MachinePortsMenu menu, int cost) {
        int watts = menu.watts();
        int color = menu.mode() == ProcessBuffer.UNPOWERED ? RED : watts < menu.demandW() ? GOLD : MINT;
        text(g, Component.literal(power(watts)), 42, 104, 50, color);
        int span = Math.clamp(Math.round(69f * menu.storedJ() / cost), 0, 69);
        if (span > 0) {
            g.fill(74, 106, 74 + span, 111, 0xFFBC6E48);
            g.fill(74, 106, 74 + span, 108, GOLD);
        }
        for (int i = 1; i < 4; i++) g.fill(74 + 17 * i, 106, 75 + 17 * i, 109, INK);
        text(g, Component.literal(energy(menu.storedJ())), 171, 104, 49, GOLD);
    }

    static List<Component> explain(MachinePortsMenu menu, Role role, int cost, int ticks, Component... extra) {
        List<Component> result = new ArrayList<>(6);
        var name = MachineRoleLabels.name(menu.machine(), role, menu.programCode());
        result.add(line("circuit", name, face(menu, role)).copy().withColor(menu.faultPort() == role ? RED : MINT));
        if (menu.faultPort() == role)
            result.add(MachineRoleLabels.status(menu.machine(), menu.mode(), role).copy().withColor(RED));
        if (role == Role.POWER) {
            result.add(Component.translatable("machine_ports.veilmatics.actual", power(menu.watts())));
            result.add(Component.translatable("machine_ports.veilmatics.demand", power(menu.demandW())));
            result.add(line("debit", energy(menu.storedJ()), energy(cost)));
            if (ticks > 0) result.add(line("period", duration(ticks / 20d)));
        }
        for (Component detail : extra) result.add(detail);
        result.add(line("inspect").copy().withColor(SILVER));
        return result;
    }

    static void socket(GuiGraphicsExtractor g, MachinePortsMenu m, Role role, ItemStack item, int x, int y) {
        g.fill(x - 2, y - 2, x + 18, y + 18, INK);
        g.fill(x, y + 17, x + 16, y + 18, m.faultPort() == role ? RED : 0xff63848f);
        g.item(item, x, y);
        text(g, face(m, role), x + 8, y + 20, 32, m.faultPort() == role ? RED : SILVER);
    }

    static void glass(GuiGraphicsExtractor g, int wet, int cost) {
        int h = Math.clamp((48 * wet + ProcessWater.CAPACITY_MB - 1) / ProcessWater.CAPACITY_MB, 0, 48);
        if (h > 0) {
            g.fill(11, 79 - h, 27, 79, 0xff24768f);
            g.fill(13, 79 - h, 15, 79, 0xff529faf);
            g.fill(11, 79 - h, 27, 80 - h, WATER);
        }
        for (int i = 0; i < 16; i++)
            g.fill(i % 4 == 3 ? 21 : 24, 76 - 3 * i, 27, 77 - 3 * i, 0xff9dbec3);
        text(g, Component.literal(volume(wet)), 31, 85, 48, wet < cost ? RED : WATER);
    }

    static void gate(GuiGraphicsExtractor g, int x, int y, boolean jammed, boolean paid, double time) {
        int color = jammed ? RED : paid ? MINT : 0xff506772;
        if (jammed) {
            g.fill(x, y - 5, x + 2, y + 6, color);
            g.fill(x + 4, y - 5, x + 6, y + 6, color);
        } else {
            int u = x + (paid ? (int) (time % 10 * .6) - 2 : 0);
            for (int i = 0; i < 4; i++)
                g.fill(u + i, y - 3 + i, u + i + 2, y + 4 - i, color);
        }
    }
}
