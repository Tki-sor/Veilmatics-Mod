package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.RockCondenserBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// External supplies bypass the glasses, never adding to stored volumes.
/// The central stamp describes the recipe, not the output inventory.
final class QuenchGauge {
    static final Identifier SHEET = texture("quench_console");
    private static final int COST = Electrical.STORAGE_STEP_J;
    private static final Component STREAM = label("stream"), POT = label("pot");
    private static final class Recipe {
        static final ItemStack STONE = new ItemStack(Items.COBBLESTONE);
    }

    private QuenchGauge() {}

    static Component label(String key, Object... args) {
        return Component.translatable("machine_ports.veilmatics.quench." + key, args);
    }

    static boolean outside(int code, boolean hot) {
        int internal = hot ? LAVA_INSIDE : WATER_INSIDE;
        int ready = hot ? LAVA_READY : WATER_READY;
        return (code & (internal | ready)) == ready;
    }

    static int shortfall(int code, boolean hot, int stored) {
        return outside(code, hot) ? 0 : Math.max(0, (hot ? QUENCH_LAVA_MB : QUENCH_MB) - stored);
    }

    static @Nullable Component source(MachinePortsMenu m, boolean hot) {
        return outside(m.programCode(),hot) ? hot ? POT : STREAM : null;
    }

    static @Nullable List<Component> center(GuiGraphicsExtractor g, MachinePortsMenu m, @Nullable Role selected) {
        text(g,label("per_batch"),102,23,72,SILVER);
        g.item(Recipe.STONE,84,40);
        text(g,Component.literal("×" + STONES),112,44,22,PAPER);
        text(g,line("circuit", MachineRoleLabels.name(m.machine(),Role.PRODUCT),face(m,Role.PRODUCT)),
                102,67,74,SILVER);
        text(g,Component.literal(power(m.watts())),102,84,74,m.watts() > 0 ? MINT : SILVER);
        TwinWells.meter(g,m.storedJ(),COST,GOLD);
        text(g,Component.literal(energy(m.storedJ()) + " / " + energy(COST)),102,106,74,GOLD);

        if (selected == null) return null;
        if (selected == Role.POWER) return explain(m,selected,COST,INTERVAL);
        if (selected == Role.PRODUCT) return explain(m,selected,COST,INTERVAL,
                label("yield",energy(COST),STONES));
        boolean hot = selected == Role.MEDIUM;
        int stored = hot ? m.lavaMb() : m.waterMb();
        int missing = shortfall(m.programCode(),hot,stored);
        var rule = outside(m.programCode(),hot) ? label(hot ? "pot_rule" : "stream_rule")
                : missing > 0 ? label(hot ? "need_lava" : "need_water",volume(missing))
                : hot ? label("retained") : label("batches",stored / QUENCH_MB);
        return explain(m,selected,COST,INTERVAL,TwinWells.stored(m,hot),rule);
    }
}
