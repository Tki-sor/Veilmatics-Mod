package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A cross-section of this tower, not a second control. Amber shows the
/// protected range. A broken rail brakes the hoist even above the old limit.
final class WeightGauge {
    private static final String PREFIX = "status.veilmatics.gravity_winch.";
    private static final int PAPER = 0xFFF4E6C6, AMBER = 0xFFF4AD60, MINT = 0xFF74D8C3;
    private static final int STEEL = 0xFF567787, NIGHT = 0xFF0C1822, RED = 0xFFE57852;

    static void draw(GuiGraphicsExtractor g, MachinePortsMenu menu, int x, int y) {
        int code = menu.programCode();
        int frame = code & 15, latch = (code >> 4) & 15;
        if (frame > GravityRule.LEVELS || latch > frame) return;
        var phase = GravityRule.Phase.decode(code);
        var tower = new GravityRule.Stack(frame, latch);
        int energy = Math.max(0, menu.storedJ());
        int left = x + 6, right = x + 27, base = y + 54;
        int roof = base - 6 * frame;
        int bar = base - Math.min(6 * frame, 6 * energy / GravityRule.LEVEL_J);
        int tip = base - 6 * latch;
        int tint = phase == GravityRule.Phase.BRAKE ? RED : phase == GravityRule.Phase.RAISE ? MINT : AMBER;
        g.fill(left, roof, right, base + 2, NIGHT);
        for (int i = left; i < right; i += right - left - 2)
            g.fill(i, roof - 2, i + 2, base + 2, STEEL);
        for (int i=base; i>=roof; i-=6) g.fill(left - 2, i, left + 3, i + 1, PAPER);
        g.fill(left - 1, roof - 3, right + 1, roof, STEEL);
        g.fill(left + 7, roof, left + 8, bar, PAPER);
        g.fill(right - 8, roof, right - 7, bar, PAPER);
        if (latch > 0) {
            g.fill(left + 2, tip, right - 2, base, 0x66453427);
            g.fill(left - 2, tip, right + 2, tip + 2, AMBER);
        }
        g.fill(left + 4, bar - 4, right - 4, bar + 1, tint);
        g.fill(left + 5, bar - 2, right - 5, bar, 0xFF314758);
        g.fill(left - 2, base + 2, right + 2, base + 5, STEEL);
        int col = x + 34;
        WorkshopHud.text(g,Component.translatable(PREFIX + phase.id()),col,y + 3,72,tint);
        WorkshopHud.text(g,Component.literal(EngineeringUnits.energy(energy)),col,y + 16,73,PAPER);
        WorkshopHud.text(g,Component.translatable(PREFIX + "rated", EngineeringUnits.energy(tower.capacity())),
                col,y+30,73,0xFFAAC7D3);
        int free = phase == GravityRule.Phase.LOCKED ? 0 : tower.available(5 * energy);
        WorkshopHud.text(g,Component.translatable(PREFIX + "free", EngineeringUnits.energy(free)),
                col,y+44,73,free == 0 ? AMBER : MINT);
    }

    private WeightGauge() {}
}
