package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock.Phase;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The half strokes are deliberately separate: 200 J is still useful to
/// a lift when the standard ram can no longer make a full stroke.
final class CrankGauge {
    private static final String STATUS = "status.veilmatics.steam_engine.";
    private static final int DARK = 0xff0c161b, COOL = 0xff78deb8, COPPER = 0xffebb86d, PAPER = 0xffeee2bc;

    private CrankGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        var station = Phase.read(menu.programCode());
        int teeth = CrankTravel.teeth(menu.storedJ());
        var stock = Component.literal(EngineeringUnits.energy(menu.storedJ()));
        g.fill(x, y, x + 109, y + 59, DARK);
        g.fill(x + 5, y + 17, x + 104, y + 18, 0xff29434c);
        WorkshopHud.text(g, station.label(), x + 5, y + 5, 99, teeth > 0 ? COOL : COPPER);
        WorkshopHud.text(g, stock, x + 5, y + 21, 34, PAPER);
        for (int i = 0; i < 26; i++) {
            int u = x + 5 + i * 3 + i / 2 * 2;
            int ink = i >= teeth ? 0xff233842 : i == teeth - 1 && (teeth & 1) == 1 ? COOL : COPPER;
            g.fill(u, y + 33, u + 2, y + 40, ink);
        }
        WorkshopHud.text(g, Component.translatable(STATUS + "heavy", teeth / 2), x + 5, y + 45, 45, COPPER);
        WorkshopHud.text(g, Component.translatable(STATUS + "light", teeth), x + 56, y + 45, 48, COOL);
        if (g.mouseX() >= x && g.mouseX() < x + 109 && g.mouseY() >= y && g.mouseY() < y + 59)
            g.setComponentTooltipForNextFrame(font, List.of(station.label(), stock,
                    Component.translatable(STATUS + "buffer", teeth),
                    Component.translatable(STATUS + "vertical")), g.mouseX(), g.mouseY());
    }
}
