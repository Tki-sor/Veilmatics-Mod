package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.EnumSet;

public final class InstrumentAreaTest {
    private InstrumentAreaTest() {}

    public static void main(String[] args) {
        int count = 0;
        for (var site : InstrumentArea.values()) {
            var rect = site.area(37, 53);
            for (int y = 0; y < 166; y++) for (int x = 0; x < 244; x++) {
                var hit = site.hit(x + .99, y + .99);
                // MC's Rect2i.contains includes the outside edge. Screen pixels
                // and these JEI hit tests exclude it (adjacent controls).
                int u = x + 37 - rect.getX(), v = y + 53 - rect.getY();
                boolean inside = u >= 0 && v >= 0 && u < rect.getWidth() && v < rect.getHeight();
                if (hit != inside) throw new AssertionError(site + " at " + x + "," + y);
                if (hit && (y < 23 || (site == InstrumentArea.JACKET || site == InstrumentArea.RESERVOIR)
                        && HydraulicBench.overGauge(x,y))) throw new AssertionError("Control overlap: " + site);
                if (hit) ++count;
            }
        }
        if (InstrumentArea.water(PortStencil.PUMP) != InstrumentArea.PUMP
                || InstrumentArea.water(PortStencil.TANK) != InstrumentArea.RESERVOIR
                || InstrumentArea.water(PortStencil.ASSEMBLER) != null || InstrumentArea.water(null) != null
                || !InstrumentArea.CELL.hit(33,103) || !InstrumentArea.BOILER.hit(33,85)
                || !InstrumentArea.PUMP.hit(156,73) || !InstrumentArea.JACKET.hit(117,135)
                || !InstrumentArea.RESERVOIR.hit(200,35)
                || InstrumentArea.CELL.waterMb(250,0) != 250
                || InstrumentArea.PUMP.waterMb(4000,Electrical.PUMP_J/2) != 500
                || InstrumentArea.PUMP.waterMb(4000,0) != 0) throw new AssertionError("Wrong field reading");
        for (boolean hot : new boolean[]{false, true}) {
            int capacity = hot ? ProcessWater.QUENCH_LAVA_MB : ProcessWater.CAPACITY_MB;
            int cost = hot ? ProcessWater.QUENCH_LAVA_MB : ProcessWater.QUENCH_MB;
            int inside = hot ? RockCondenserBlock.LAVA_INSIDE : RockCondenserBlock.WATER_INSIDE;
            int ready = hot ? RockCondenserBlock.LAVA_READY : RockCondenserBlock.WATER_READY;
            for (int amount=0; amount<=capacity; amount++) {
                // The other medium can be independently replaced without changing this one.
                int other = 15 & ~(ready | inside);
                for (int flags : new int[]{0,other}) {
                    int internal = flags | inside | (amount >= cost ? ready : 0);
                    if (QuenchGauge.outside(internal,hot)
                            || QuenchGauge.shortfall(internal,hot,amount) != Math.max(0,cost-amount)
                            || !QuenchGauge.outside(flags | ready,hot)
                            || QuenchGauge.shortfall(flags | ready,hot,amount) != 0)
                        throw new AssertionError("Wrong medium at " + amount);
                }
            }
        }
        for (int i=0; i<=4_000; i++) {
            int fill = TwinWells.pixels(i,4_000);
            if ((i == 0) != (fill == 0) || (i == 4_000) != (fill == 48))
                throw new AssertionError("Incorrectly empty or full: " + i);
            int lava = 1_000 - i / 4;
            int mark = ThermopileGauge.joint(i,lava);
            if (mark > fill || mark > TwinWells.pixels(lava,1_000)
                    || mark != TwinWells.pixels(Math.min(i / 4,lava),1_000))
                throw new AssertionError("Unmatched water/lava notch at " + i);
        }
        verifySheet(PortStencil.CONDENSER);
        verifySheet(PortStencil.THERMO);
        verifySheet(PortStencil.RIFFLE);
        verifySheet(PortStencil.SWAGE);
        verifySheet(PortStencil.BLAST);
        System.out.println("InstrumentArea: " + count + " linked pixels checked, no control overlap");
    }

    private static void verifySheet(PortStencil type) {
        if (!HydraulicBench.supports(type)) throw new AssertionError("Missing sheet: " + type);
        var seen = EnumSet.noneOf(Role.class);
        for (int y = 0; y < 166; y++) for (int x = 0; x < 244; x++) {
            double mx = x + .97, my = y + .97;
            var role = ForgingBench.target(type, mx - InstrumentArea.INSET_X, my - InstrumentArea.INSET_Y);
            if (role != null) {
                if (x < 20 || x >= 224 || y < 34 || y >= 156 || !type.roles().contains(role))
                    throw new AssertionError("Invalid instrument " + role + " at " + x + "," + y);
                seen.add(role);
            }
            InstrumentArea expected = switch (type) {
                case RIFFLE, BLAST -> InstrumentArea.RINSE.hit(mx,my) ? InstrumentArea.RINSE : null;
                case CONDENSER -> InstrumentArea.QUENCH.hit(mx,my) ? InstrumentArea.QUENCH
                        : InstrumentArea.CORE.hit(mx,my) ? InstrumentArea.CORE : null;
                case THERMO -> InstrumentArea.COLD_WELL.hit(mx,my) ? InstrumentArea.COLD_WELL
                        : InstrumentArea.HOT_WELL.hit(mx,my) ? InstrumentArea.HOT_WELL : null;
                default -> null;
            };
            boolean hot = expected == InstrumentArea.HOT_WELL || expected == InstrumentArea.CORE;
            if (InstrumentArea.fluid(type,true,mx,my) != expected
                    || expected != null && role != (hot ? Role.MEDIUM : Role.WATER)
                    || InstrumentArea.fluid(type,false,mx,my) != null)
                throw new AssertionError("Unexpected wet port at " + x + "," + y);
        }
        if (!seen.containsAll(type.roles())) throw new AssertionError(type + " missing targets: " + seen);
    }
}
