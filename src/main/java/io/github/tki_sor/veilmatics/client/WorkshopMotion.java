package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.OptionInstance;
import net.minecraft.network.chat.Component;

/// A local accessibility preference shared by view transitions and screen artwork.
/// Simulation ticks, targeting and control timing never depend on it.
public final class WorkshopMotion {
    private WorkshopMotion() {}

    public static final OptionInstance<Boolean> REDUCE = OptionInstance.createBoolean(
            "options.veilmatics.reduce_motion",
            OptionInstance.cachedConstantTooltip(Component.translatable("options.veilmatics.reduce_motion.hint")),
            false);

    public static boolean reduced() {
        return REDUCE.get();
    }
}
