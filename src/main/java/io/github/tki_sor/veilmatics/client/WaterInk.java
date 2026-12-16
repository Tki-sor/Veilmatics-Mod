package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import net.minecraft.core.Direction;

/// Flat paint for each plane, not a brightness multiplier for the pipe. A full
/// water column only changes its surface detail as a stroke settles; it never
/// pinches down to a thread and pops back to full. Lava has no reserve head.
record WaterInk(int roof, int wall, int base, int rim, int shadow, int trail, int glint, int echo, int distant) {
    static final WaterInk STILL = new WaterInk(0xFF459EB9, 0xFF225D85, 0xFF183858,
            0xFF236C88, 0xFF19465D, 0xFF4EA6BF, 0xFF67B6CC, 0xFF479FBB, 0xFF469FBA);
    private static final WaterInk RIPPLE = new WaterInk(0xFF49ABC8, 0xFF1E699D, 0xFF18446F,
            0xFF257591, 0xFF1D506E, 0xFF6BC5D9, 0xFF8CDBEB, 0xFF5EBACF, 0xFF4FB0CD);
    private static final WaterInk RISE = new WaterInk(0xFF4FBCD9, 0xFF1B7ABB, 0xFF1A5190,
            0xFF2883A6, 0xFF205C8B, 0xFF89E4F1, 0xFFB0F4FB, 0xFF73D0E1, 0xFF5AC1DD);
    private static final WaterInk FLOW = new WaterInk(0xFF52CAEC, 0xFF188BDD, 0xFF1C5EAF,
            0xFF288FB0, 0xFF2066A2, 0xFFA7F5FA, 0xFFD6FCFF, 0xFF8DE9F1, 0xFF66D3EF);
    static final WaterInk LAVA = new WaterInk(0xFFFFAB39, 0xFFEB5D18, 0xFFA82910,
            0xFFC2521C, 0xFFC2521C, 0xFFAD3614, 0xFFFFE691, 0xFFFFC840, 0xFFE06A24);

    static boolean full(int ports, float surface) {
        return surface >= ((ports & (1 << Direction.UP.ordinal())) == 0 ? ReserveGlass.RADIUS : .5f);
    }

    static float radius(int strength, boolean held) {
        float base = held ? ReserveGlass.RADIUS : 0;
        return base + (GlassHighlight.RADIUS - base) * (strength / 31f);
    }

    static WaterInk moving(boolean hot, boolean held, int strength) {
        if (hot) return LAVA;
        if (!held || strength >= 28) return FLOW;
        return strength >= 20 ? RISE : strength >= 10 ? RIPPLE : STILL;
    }
}
