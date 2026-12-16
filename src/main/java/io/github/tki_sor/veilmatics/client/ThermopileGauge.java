package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.Thermopile.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/// Equal-height pointers on the two wells mark the water/lava pair that can
/// be used now. Residual joules are in the reserve, not counted as liquid.
final class ThermopileGauge {
    static final Identifier SHEET = texture("thermal_console");
    private static final String ROOT = "status.veilmatics.thermopile.";

    private ThermopileGauge() {}

    static int joint(int cold, int hot) {
        return TwinWells.pixels(Math.min(hot,cold / WATER_PER_LAVA),ProcessWater.QUENCH_LAVA_MB);
    }

    private static Component lineFor(String key, Object... args) {
        return Component.translatable(ROOT + key,args);
    }

    static @Nullable List<Component> center(GuiGraphicsExtractor g, MachinePortsMenu m, @Nullable Role selected) {
        int cold = m.waterMb(), hot = m.lavaMb();
        int reserve = available(cold,hot,m.storedJ());
        int watts = m.watts();
        int ink = m.paused() ? GOLD : watts > 0 ? MINT : SILVER;
        text(g,lineFor("reserve"),102,23,72,SILVER);
        text(g,Component.literal(energy(reserve)),102,44,42,reserve > 0 ? PAPER : RED);
        text(g,lineFor("at_peak",duration((double) reserve / RATED_W)),102,67,74,SILVER);
        text(g,line("circuit",MachineRoleLabels.name(m.machine(),Role.POWER_OUT),face(m,Role.POWER_OUT)),
                102,84,84,ink);
        TwinWells.meter(g,watts,RATED_W,ink);
        text(g,Component.literal(power(watts) + " / " + power(RATED_W)),102,106,74,ink);
        if (selected == null) return null;
        var tip = new ArrayList<Component>();
        tip.add(line("circuit",MachineRoleLabels.name(m.machine(),selected),face(m,selected)).copy().withColor(MINT));
        if (selected != Role.POWER_OUT) tip.add(TwinWells.stored(m,selected == Role.MEDIUM));
        if (m.paused()) tip.add(lineFor("hold"));
        if (reserve == 0) tip.add(lineFor(hot == 0 ? "empty" : "dry"));
        else {
            tip.add(lineFor("span",duration((double) reserve / RATED_W)));
            if (watts > 0 && watts != RATED_W) tip.add(lineFor("actual",duration((double) reserve / watts)));
        }
        int needed = hot * WATER_PER_LAVA - cold;
        if (needed > 0) tip.add(lineFor("balance",volume(needed)));
        tip.add(lineFor("feed"));
        tip.add(line("inspect").copy().withColor(SILVER));
        return tip;
    }
}
