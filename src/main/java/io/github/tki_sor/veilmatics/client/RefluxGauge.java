package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import io.github.tki_sor.veilmatics.client.process.RefluxWindow;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock.Phase;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// Sump stock is not drinking water. Keep it copper until paid discharge;
/// the two flow meters show receipts, not a notional infinite supply.
final class RefluxGauge {
    private RefluxGauge() {}
    private static Component mark(String key, Object... args) {
        return Component.translatable("machine_ports.veilmatics.gauge.reflux." + key, args);
    }

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        var phase = Phase.at(m.recipe());
        boolean flow = phase == Phase.FLOW;
        boolean spin = flow && !WorkshopMotion.reduced();
        int tone = switch (phase) {
            case FLOW -> MINT;
            case IDLE, HOLD -> SILVER;
            case VOLTAGE -> RED;
            default -> GOLD;
        };
        int tiers = m.programCode() & 15, sections = m.programCode() >>> 4;
        int percent = Reflux.percent(tiers);
        int pending = m.waterMb();
        g.fill(0,0,204,122,0xff172c34);
        g.fill(0,0,204,19,0xff12232b);
        g.fill(8,7,11,13,tone);
        text(g, phase.message(), 88, 6, 146, tone);
        text(g, Component.literal(percent + "%"), 180, 6, 36, tiers > 0 ? PAPER : SILVER);

        g.fill(10,57,78,63,INK);
        int left = Math.round(60f * pending / Reflux.HOLD_MB);
        g.fill(12,59,76,61,0xff485960);
        if (left > 0) g.fill(12,59,12+left,61,0xffd48b5c);
        g.fill(125,39,184,45,INK);
        g.fill(126,41,182,43,flow ? MINT : 0xff416773);
        if (spin) {
            int spot = 127+(int)(now*2.5)%50;
            g.fill(spot,41,spot+4,43,PAPER);
        }
        for (int i=0; i<4; i++) g.fill(184-i,41-i,185-i,43+i,flow ? MINT : SILVER);
        RefluxWindow.draw(g, 101, 56, tiers, pending, spin, now);

        text(g, mark("sump"), 38, 29, 64, SILVER);
        text(g, Component.literal(volume(pending)), 38, 44, 65, GOLD);
        text(g, Component.literal(flow(m.intakeMb()/4d)), 38, 70, 64, SILVER);
        text(g, ForgingBench.face(m, Role.PRODUCT), 164, 26, 64, WATER);
        text(g, Component.literal(flow(m.deliveryMb()/4d)), 164, 52, 64, WATER);
        text(g, mark("tiers",tiers), 164, 70, 65, SILVER);
        g.fill(6,94,198,116,INK);
        g.fill(68,102,136,108,0xff36505a);
        int rate = Math.clamp((long)m.watts()*68 / Reflux.POWER_W, 0, 68);
        if (rate > 0) g.fill(68,102,68+rate,108,flow ? MINT : GOLD);
        for (int i=1; i<8; i++) g.fill(68+i*17/2,102,69+i*17/2,108,INK);
        text(g, Component.literal(power(m.watts())), 37, 101, 55, tone);
        text(g, Component.literal(power(Reflux.POWER_W)), 166, 101, 54, SILVER);

        if (mx < 5 || mx > 199 || my < 2 || my > 118) return null;
        if (my > 91) return List.of(mark("power", ForgingBench.face(m,Role.POWER), energy(Reflux.J_PER_MB*1000)),
                mark("rate", flow(Reflux.RATE_MB), power(Reflux.POWER_W)));
        if (my < 20) return List.of(phase.message(), mark("layout"));
        if (mx < 70) return List.of(mark("hold",volume(pending),volume(Reflux.HOLD_MB)), mark("spill"));
        if (mx < 135) return List.of(mark("stack",sections,tiers,percent), mark("layout"));
        return List.of(mark("out",ForgingBench.face(m,Role.PRODUCT)),mark("rates",volume(m.intakeMb()),volume(m.deliveryMb())));
    }
}
