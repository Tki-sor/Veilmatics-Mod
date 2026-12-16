package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import net.minecraft.core.Direction;

/// Flat paint for each plane, not a brightness multiplier for the pipe. A full
/// water column only changes its surface detail as a stroke settles; it never
/// pinches down to a thread and pops back to full. Lava has no reserve head.
record WaterInk(int roof, int wall, int base, int rim, int shadow, int trail, int glint, int echo, int distant) {
    static final WaterInk STILL = new WaterInk(0xFF418EAB, 0xFF245F7B, 0xFF173956,
            0xFF246980, 0xFF184558, 0xFF529AB1, 0xFF66ABBF, 0xFF4996AE, 0xFF438FAB);
    private static final WaterInk RIPPLE = new WaterInk(0xFF449AB7, 0xFF246D92, 0xFF194361,
            0xFF246F88, 0xFF1D516B, 0xFF6BB4C6, 0xFF86CBD5, 0xFF57ACBB, 0xFF4BA3BE);
    private static final WaterInk RISE = new WaterInk(0xFF48A6C0, 0xFF24759F, 0xFF19496E,
            0xFF287995, 0xFF205773, 0xFF85C9D1, 0xFFA8E0E1, 0xFF6DBDCF, 0xFF55AFC9);
    private static final WaterInk FLOW = new WaterInk(0xFF4BB2CA, 0xFF267EA9, 0xFF1D547A,
            0xFF2A849E, 0xFF235E7C, 0xFF9EDDDC, 0xFFC4EDE6, 0xFF78CED7, 0xFF60BFD2);
    static final WaterInk LAVA = new WaterInk(0xFFE99948, 0xFFCF632E, 0xFF943821,
            0xFFB66131, 0xFF8E321F, 0xFFAA4825, 0xFFFFD48A, 0xFFF6B765, 0xFFCF692B);

    static boolean full(int ports, float surface) {
        return surface >= ((ports & (1 << Direction.UP.ordinal())) == 0 ? ReserveGlass.RADIUS : .5f);
    }

    static float radius(int strength, boolean held) {
        float base = held ? ReserveGlass.RADIUS : 0;
        return base + (GlassHighlight.RADIUS - base) * (strength / 31f);
    }

    /// A fading stroke meets the lower lip instead of hanging above the
    /// reservoir. Keep its underside just clear of the still layer.
    static float settle(float radius) {
        return radius >= ReserveGlass.RADIUS ? 0 : radius - (ReserveGlass.RADIUS + .0004f);
    }

    static WaterInk moving(boolean hot, boolean held, int strength) {
        if (hot) return LAVA;
        if (!held || strength >= 28) return FLOW;
        return strength >= 20 ? RISE : strength >= 10 ? RIPPLE : STILL;
    }
}
