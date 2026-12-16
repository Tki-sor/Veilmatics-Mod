package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.client.renderer.Rect2i;
import org.jspecify.annotations.Nullable;

/// Field instruments use a 204 x 122 drawing inset into the bench. The reservoir
/// alone fills the whole menu: its left glass belongs to the float handle.
public enum InstrumentArea {
    CELL(6, 63, 30, 46),
    BOILER(6, 38, 30, 39),
    PUMP(107, 23, 69, 40),
    RESERVOIR(165, 29, 69, 17),
    JACKET(107, 119, 125, 26),
    RECUPERATOR(107, 145, 125, 16),
    COURSES(55, 23, 32, 16),
    APRON(87, 23, 14, 16),
    QUENCH(8, 98, 109, 15),
    CORE(8, 115, 109, 15),
    COLD_WELL(8, 66, 14, 60),
    HOT_WELL(31, 66, 14, 60);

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

    private boolean inset() { return this == CELL || this == BOILER || this == PUMP; }

    /// Pipe connections and the live drawing are different sheets; never
    /// let a meter answer a lookup through the button covering it.
    public static @Nullable InstrumentArea fluid(@Nullable PortStencil type, boolean live, double mx, double my) {
        if (!live) {
            if (type == PortStencil.THERMO) {
                if (HOT_WELL.hit(mx,my)) return HOT_WELL;
                return COLD_WELL.hit(mx,my) ? COLD_WELL : null;
            }
            if (type != PortStencil.CONDENSER) return null;
            if (CORE.hit(mx,my)) return CORE;
            return QUENCH.hit(mx,my) ? QUENCH : null;
        }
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
            case null, default -> null;
        };
    }

    /// The pump shows a partial lifting stroke, not the contents of a tank.
    public int waterMb(int storedMb, int driveJ) {
        return this == PUMP ? driveJ / Electrical.PUMP_J_PER_MB : storedMb;
    }
}
