package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ForgingBench.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.BucketDockBlock.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.client.process.BucketFace;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// The tank reads one usable stroke, not the total water on the network.
/// A full bar means one container can move without touching the reserve.
final class BucketGauge {
    private static final ItemStack EMPTY = new ItemStack(Items.BUCKET);
    private static final ItemStack FULL = new ItemStack(Items.WATER_BUCKET);
    private static final ItemStack DRY_CAN = new ItemStack(vessel(CANISTER, false));
    private static final ItemStack WET_CAN = new ItemStack(vessel(CANISTER, true));
    private static final Component RATE = Component.literal(duration(CYCLE / 20d));
    private static final Component CAN_RATE = Component.literal(duration(cycleTicks(CANISTER) / 20d));

    private BucketGauge() {}

    private static Component title(String key) {
        return Component.translatable("machine_ports.veilmatics.bucket_dock." + key);
    }

    static @Nullable List<Component> draw(GuiGraphicsExtractor g, MachinePortsMenu m, int mx, int my, double now) {
        int program = m.recipe() & (FILL | POUR);
        boolean bulk = large(m.recipe()), train = (m.recipe() & ON_RAIL) != 0;
        int volume = volumeMb(m.recipe()), cost = workJ(m.recipe()), time = cycleTicks(m.recipe());
        var dry = bulk ? DRY_CAN : EMPTY;
        var wetCan = bulk ? WET_CAN : FULL;
        boolean ready = program != 0, fill = program != POUR;
        boolean run = m.mode() == ProcessBuffer.RUNNING, jam = m.mode() == ProcessBuffer.JAMMED;
        boolean issued = (m.recipe() & PAID) != 0;
        float t = issued ? 1 : Math.clamp((float)m.storedJ() / cost, 0, 1);
        int wet = Math.clamp(m.waterMb(), 0, volume);
        int lamp = jam ? GOLD : run ? MINT : m.mode() == ProcessBuffer.UNPOWERED ? INK : SILVER;
        g.fill(0, 0, 204, 122, 0xff172c34);
        g.fill(0, 0, 204, 19, 0xff12232b);
        header(g, m, title(train ? fill ? "train_fill" : "train_drain" : !ready ? "auto" : fill ? "load" : "unload"));
        g.fill(8, 27, 31, 77, INK);
        g.fill(10, 29, 29, 75, 0xff214050);
        int head = Math.ceilDiv(46 * wet, volume);
        if (head > 0) {
            g.fill(10, 75-head, 29, 75, fill ? 0xff356f8d : 0xff486772);
            g.fill(10, 75-head, 29, 76-head, fill ? WATER : MINT);
        }
        for (int i=0;i<=4;i++) g.fill(i==4?23:26,74-i*11,32,75-i*11,i==4?GOLD:SILVER);
        g.fill(31,48,82,53,INK);
        g.fill(31,49,82,51,wet >= volume ? WATER : 0xff466b7a);
        g.fill(133,48,171,53,INK);
        g.fill(133,49,171,51,0xff4d6c79);
        int lead = 136 + Math.round(29*t);
        if (ready && lead>136) g.fill(136,49,lead,51,MINT);
        gate(g, 150, 50, jam, run && !WorkshopMotion.reduced(), now);
        socket(g, m, Role.FEED, fill ? dry : wetCan, 46, 42);
        socket(g, m, Role.PRODUCT, fill ? wetCan : dry, 169, 42);
        if (!ready) {
            g.item(FULL, 52, 39);
            g.item(EMPTY, 175, 39);
        }
        BucketFace.draw(g,107,53,fill,t,run,lamp,bulk);
        text(g, ready ? Component.literal(volume(wet)) : face(m, Role.WATER), 26,82,48, wet == volume ? WATER : SILVER);
        Component budget = switch (m.waterMb()) {
            case -1 -> Component.translatable("status.veilmatics.bucket_dock.range");
            case -2 -> Component.translatable("status.veilmatics.bucket_dock.no_tower");
            case -3 -> Component.translatable("status.veilmatics.bucket_dock.no_outlet");
            default -> title(!ready ? "water" : fill ? "supply" : "room");
        };
        text(g, budget, 103,82,102, m.faultPort()==Role.WATER ? RED : SILVER);
        text(g, bulk ? CAN_RATE : RATE, 176,82,35, SILVER);
        g.fill(4, 98, 200, 119, INK);
        g.fill(74, 106, 143, 111, 0xff3a515b);
        meter(g, m, cost);
        var role = target(PortStencil.BUCKET_DOCK, mx, my);
        if (role == null) return null;
        if (role == Role.WATER) return explain(m, role, cost, time, budget, title(bulk ? "bulk" : "limit"));
        if (train && (role == Role.FEED || role == Role.PRODUCT)) return explain(m, role, cost, time,
                Component.translatable("tooltip.veilmatics.bucket_dock.wagon"));
        if (role == Role.FEED) return explain(m, role, cost, time,
                Component.translatable("tooltip.veilmatics.bucket_dock.feed"));
        return explain(m, role, cost, time);
    }
}
