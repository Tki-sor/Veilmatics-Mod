package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.server.CharcoalKilnBlock;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// The cutaway follows the physical doors, not the current recipe maximum.
/// Faded drums have room for the next firing. A lost drum remains in its
/// original slot, so a player can tell which side needs reconnecting.
public final class KilnGauge {
    private static final int DECK = 0xff172e38, LIP = 0xff476169, IRON = 0xff7798a2;
    private static final int BRONZE = 0xff8b5038, FIRE = 0xffde8047, SOOT = 0xff241f21;
    private static final ItemStack LOG = new ItemStack(Items.OAK_LOG);
    private static final ItemStack FUEL_ICON = new ItemStack(Items.COAL);
    private static final ItemStack CHAR = new ItemStack(Items.CHARCOAL);
    private static final Direction[] SIDES = Direction.values();

    private KilnGauge() {}

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu menu, int mx, int my) {
        int stage = menu.programCode();
        int installed = menu.kilnSockets(), paid = KilnCycle.sockets(stage);
        int losses = paid & ~installed;
        int count = menu.kilnOccupied() ? 1 + Integer.bitCount(paid) : 0;
        int capacity = 1 + Integer.bitCount(installed);
        int elapsed = KilnCycle.elapsed(stage);
        boolean running = menu.mode() == ProcessBuffer.RUNNING;
        boolean jam = menu.mode() == ProcessBuffer.JAMMED;
        g.fill(0, 0, 204, 122, INK);
        g.fill(1, 1, 203, 121, DECK);
        g.fill(1, 18, 203, 19, LIP);
        header(g, menu, line(menu.kilnRecoveryOnly() ? "kiln.reclaim" : "kiln.backup"));
        seat(g, LOG, 9, 29);
        seat(g, FUEL_ICON, 9, 72);
        seat(g, CHAR, 178, 49);
        text(g, face(menu, FEED), 41, 33, 25, SILVER);
        text(g, face(menu, FUEL), 41, 76, 25, menu.kilnRecoveryOnly() ? LIP : GOLD);
        text(g, face(menu, PRODUCT), 162, 53, 26, jam ? RED : MINT);
        if (menu.kilnRecoveryOnly()) g.fill(8, 79, 26, 81, RED);
        float fraction = (float)elapsed / KilnCycle.TICKS;
        section(g, installed, paid, count > 0, running, fraction, KilnCycle.recovered(stage), jam);
        text(g, Component.literal(count + " / " + capacity), 100, 24, 66, losses != 0 ? RED : PAPER);
        var time = EngineeringUnits.duration((KilnCycle.TICKS - elapsed) / 20d);
        text(g, Component.literal(time), 163, 83, 48, running ? GOLD : SILVER);
        g.fill(5, 97, 199, 98, LIP);
        text(g, line("kiln.heat"), 32, 106, 55, SILVER);
        for (int k = 0; k < KilnCycle.MAX_HEAT; ++k) {
            int x = 65 + k * 10;
            g.fill(x, 105, x + 9, 114, INK);
            if (k < menu.kilnHeat()) {
                g.fill(x + 1, 106, x + 8, 113, FIRE);
                g.fill(x + 1, 106, x + 8, 109, GOLD);
            }
        }
        text(g, Component.literal(menu.kilnHeat() + " / " + KilnCycle.MAX_HEAT), 164, 106, 54, GOLD);
        var role = target(PortStencil.KILN, mx, my);
        if (role != null) {
            String note = role == FEED ? "rate" : role == PRODUCT ? "purpose" : "fuel";
            if (role == PRODUCT && jam) return explain(menu, role, 0, 0, Component.translatable(CharcoalKilnBlock.KEY + "jam"));
            return explain(menu, role, 0, 0, Component.translatable("tooltip.veilmatics.item.charcoal_kiln." + note));
        }
        if (mx < 1 || mx >= 203 || my < 1 || my >= 121) return null;
        if (my >= 97) return List.of(line("kiln.store", menu.kilnHeat()),
                Component.translatable("tooltip.veilmatics.item.charcoal_kiln.fuel"));
        if (my < 20) return List.of(Component.translatable("tooltip.veilmatics.item.charcoal_kiln.hold"));
        if (losses != 0 && elapsed < KilnCycle.TICKS) {
            Direction missing = SIDES[Integer.numberOfTrailingZeros(losses)];
            return List.of(line("kiln.return", Component.translatable("machine_ports.veilmatics.world." + missing.getName())));
        }
        return List.of(line("kiln.rate", capacity, KilnCycle.fullRate(capacity - 1)),
                Component.translatable("tooltip.veilmatics.item.kiln_chamber.mount"));
    }

    private static void seat(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        g.fill(x - 2, y - 2, x + 18, y + 18, INK);
        g.fill(x, y + 17, x + 16, y + 18, LIP);
        g.item(stack, x, y);
    }

    /// A battery of enclosed steel drums. Only occupied retorts share the fire.
    public static void section(GuiGraphicsExtractor g, int installed, int paid, boolean charged,
                               boolean running, float fraction, boolean reclaimed, boolean jammed) {
        g.fill(58, 40, 145, 77, INK);
        g.fill(59, 41, 144, 76, 0xff543e36);
        g.fill(61, 45, 142, 72, SOOT);
        g.fill(55, 58, 148, 62, 0xff51312b);
        g.fill(55, 59, 148, 60, running ? FIRE : LIP);
        g.fill(54, 35, 85, 39, LIP);
        g.fill(54, 36, 85, 37, SILVER);
        g.fill(54, 78, 85, 82, BRONZE);
        g.fill(54, 79, 85, 80, running ? reclaimed ? MINT : GOLD : LIP);
        for (int i = 0; i < KilnCycle.SOCKETS; i++) {
            int x = i < 3 ? 61 + i * 10 : 114 + (i - 3) * 10;
            int bit = 1 << i;
            boolean fitted = (installed & bit) != 0;
            boolean held = (paid & bit) != 0;
            if (held || fitted) {
                g.fill(x, 43, x + 8, 74, held && !fitted ? RED : LIP);
                g.fill(x + 1, 44, x + 7, 73, held ? IRON : DECK);
                g.fill(x + 2, 48, x + 6, 61, INK);
                if (held && fitted) g.fill(x + 2, 59 - Math.round(fraction * 10), x + 6, 61, running ? GOLD : BRONZE);
                g.fill(x, 64, x + 8, 68, BRONZE);
                g.fill(x, 64, x + 8, 65, held && fitted ? GOLD : LIP);
            } else g.fill(x + 2, 51, x + 6, 55, LIP);
        }
        g.fill(89, 38, 114, 78, INK);
        g.fill(91, 40, 112, 76, LIP);
        g.fill(94, 36, 109, 40, IRON);
        g.fill(92, 38, 111, 41, BRONZE);
        g.fill(93, 45, 110, 68, INK);
        if (charged) {
            var face = fraction < .76f ? LOG : CHAR;
            g.item(face, 94, 46);
        }
        g.fill(94, 63, 109, 67, running ? FIRE : SOOT);
        int latch = 93 + Math.round(fraction * 12);
        g.fill(latch, 69, latch + 5, 75, charged ? GOLD : IRON);
        g.fill(114, 59, 147, 61, jammed ? RED : running ? MINT : LIP);
        g.fill(61, 85, 136, 92, INK);
        int end = 62 + Math.round(69 * fraction);
        if (end > 62) g.fill(62, 86, end, 91, jammed ? RED : running ? GOLD : LIP);
        for (int i = 0; i < 4; i++) g.fill(end + i, 85 + i, end + i + 1, 92 - i, jammed ? RED : running ? GOLD : SILVER);
    }
}
