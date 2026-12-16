package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import java.util.ArrayList;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Looking down the absorber: north stays up. All 48 possible sites have
/// their own spot. A missing dish cannot be mistaken for a dim active one.
final class SolarGauge {
    private static final int OCHRE = 0xFFFFB965, MINT = 0xFF89E2C4, WATER = 0xFF76D6E5;
    private static final int RIM = 0xFF436071, CREAM = 0xFFF7ECCE, DARK = 0xFF101F29;
    private static final String PREFIX = "status.veilmatics.sunwell.";

    private SolarGauge() {}

    static void draw(GuiGraphicsExtractor g, Font font, MachinePortsMenu menu, int x, int y) {
        int code = menu.programCode();
        int height = SolarArc.height(code), light = SolarArc.strength(code);
        long bits = menu.mirrorSites();
        int count = Long.bitCount(bits), power = SolarArc.potential(count, light);
        int cx = x + 26, cy = y + 29;
        int ink = light > 0 ? OCHRE : MINT;
        int onRay = -1;
        for (int ray = 0; ray < 8; ray++) {
            int dx = SolarArc.east(ray), dz = SolarArc.south(ray);
            int stride = (ray & 1) == 0 ? 3 : 4;
            for (int d = SolarArc.start(ray); d <= SolarArc.reach(height, ray); d++) {
                int px = cx + d * dx * stride, py = cy + d * dz * stride;
                boolean aimed = (bits & SolarArc.bit(ray, d)) != 0;
                g.fill(px-1, py-1, px+1, py+1, aimed ? ink : RIM);
                if (Math.abs(g.mouseX()-px) <= 1 && Math.abs(g.mouseY()-py) <= 1) onRay = ray;
            }
        }
        g.fill(cx-3,cy-3,cx+3,cy+3,RIM);
        g.fill(cx-2,cy-2,cx+2,cy+2,power > 0 ? CREAM : DARK);
        g.fill(cx-1,cy-32,cx+1,cy-28,CREAM);
        g.fill(cx-2,cy-30,cx+2,cy-28,CREAM);
        for (int i = 0; i < SolarArc.LIGHT; i++)
            g.fill(x + 4 + i * 6, y + 57, x + 9 + i * 6, y + 59, i < light ? OCHRE : RIM);
        int col = x + 56;
        WorkshopHud.text(g, Component.translatable(PREFIX + "count", count, SolarArc.sites(height)), col, y+1, 54, ink);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.power(power)), col, y+13, 54, CREAM);
        bar(g, col, y+36, menu.storedJ(), height * SolarArc.LAYER_J, OCHRE);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.energy(menu.storedJ())), col, y+25, 54, OCHRE);
        bar(g, col, y+55, menu.waterMb(), ProcessWater.CAPACITY_MB, WATER);
        WorkshopHud.text(g, Component.literal(EngineeringUnits.volume(menu.waterMb())), col, y+44, 54, WATER);
        if (g.mouseX() < x || g.mouseX() >= x+110 || g.mouseY() < y-2 || g.mouseY() > y+60) return;
        var tip = new ArrayList<Component>();
        if (height == 0) tip.add(Component.translatable(PREFIX + "column"));
        else {
            if (onRay != -1) {
                int n = 0;
                for (int d = SolarArc.start(onRay); d <= SolarArc.reach(height, onRay); d++)
                    if ((bits & SolarArc.bit(onRay, d)) != 0) n++;
                tip.add(Component.translatable(PREFIX + "spoke", Component.translatable(PREFIX + "ray." + onRay), n));
            }
            tip.add(Component.translatable(PREFIX + "rate", light * 100 / SolarArc.LIGHT, EngineeringUnits.power(power)));
            tip.add(Component.translatable(PREFIX + "reserve", EngineeringUnits.energy(menu.storedJ()),
                    EngineeringUnits.energy(height * SolarArc.LAYER_J)));
            tip.add(Component.translatable(PREFIX + "focus_help"));
            int issues = SolarArc.issues(code);
            if ((issues & SolarArc.TURNED) != 0) tip.add(Component.translatable(PREFIX + "turned"));
            if ((issues & SolarArc.BLOCKED) != 0) tip.add(Component.translatable(PREFIX + "blocked"));
            if ((issues & SolarArc.SHADED) != 0) tip.add(Component.translatable(PREFIX + "shaded"));
            if ((issues & SolarArc.PARKED) != 0) tip.add(Component.translatable(PREFIX + "parked"));
            if ((issues & SolarArc.OFFLINE) != 0) tip.add(Component.translatable(PREFIX + "offline"));
        }
        g.setComponentTooltipForNextFrame(font, tip, g.mouseX(), g.mouseY());
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int have, int total, int ink) {
        g.fill(x,y,x+50,y+3,DARK);
        int width = total <= 0 ? 0 : Math.min(50, (50 * have + total-1) / total);
        if (width > 0) g.fill(x,y,x+width,y+3,ink);
    }
}
