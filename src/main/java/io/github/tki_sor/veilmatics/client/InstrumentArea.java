package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.client.renderer.Rect2i;
import org.jspecify.annotations.Nullable;

/// Field instruments use a 204 x 122 drawing inset into the bench. The reservoir
/// alone fills the whole menu: its left glass belongs to the float handle.
public enum InstrumentArea {
    RINSE(5, 20, 29, 65),
    CELL(6, 63, 30, 46),
    BOILER(6, 38, 30, 39),
    PUMP(107, 23, 69, 40),
    RESERVOIR(165, 29, 69, 17),
    JACKET(107, 119, 125, 26),
    RECUPERATOR(107, 145, 125, 16),
    COURSES(55, 23, 32, 16),
    APRON(87, 23, 14, 16),
    QUENCH(5, 20, 46, 97),
    CORE(153, 20, 46, 97),
    COLD_WELL(5, 20, 46, 97),
    HOT_WELL(153, 20, 46, 97);

    static final int INSET_X = 20, INSET_Y = 34;
    private final int x, y, w, h;

    InstrumentArea(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    boolean contains(double mx, double my) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private boolean inset() {
        return switch (this) {
            case CELL, BOILER, PUMP, RINSE, QUENCH, CORE, COLD_WELL, HOT_WELL -> true;
            default -> false;
        };
    }

    /// Pipe connections and the live drawing are different sheets; never
    /// let a meter answer a lookup through the button covering it.
    public static @Nullable InstrumentArea fluid(@Nullable PortStencil type, boolean live, double mx, double my) {
        if (!live) return null;
        if (type == PortStencil.THERMO && HOT_WELL.hit(mx,my)) return HOT_WELL;
        if (type == PortStencil.CONDENSER && CORE.hit(mx,my)) return CORE;
        var glass = water(type);
        return glass != null && glass.hit(mx,my) ? glass : null;
    }

    public boolean hit(double mx, double my) {
        return inset() ? contains(mx - INSET_X, my - INSET_Y) : contains(mx,my);
    }

    public Rect2i area(int left, int top) {
        return new Rect2i(left + x + (inset() ? INSET_X : 0), top + y + (inset() ? INSET_Y : 0), w, h);
    }

    public static @Nullable InstrumentArea water(@Nullable PortStencil type) {
        return switch (type) {
            case ELECTROLYSIS -> CELL;
            case STEAM -> BOILER;
            case PUMP -> PUMP;
            case TANK -> RESERVOIR;
            case RIFFLE, BLAST, RETORT, PLATING, MAGNET, GLASS, SAWMILL -> RINSE;
            case CONDENSER -> QUENCH;
            case THERMO -> COLD_WELL;
            case null, default -> null;
        };
    }

    /// The pump shows a partial lifting stroke, not the contents of a tank.
    public int waterMb(int storedMb, int driveJ) {
        return this == PUMP ? driveJ / Electrical.PUMP_J_PER_MB : storedMb;
    }
}
