package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;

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
                if (site == InstrumentArea.CORE || site == InstrumentArea.QUENCH) {
                    int rolesEnd = 29 + PortStencil.CONDENSER.roles().size()*17 - 1;
                    if (hit && (x < 8 || x >= 117 || y < rolesEnd || y >= 134))
                        throw new AssertionError("Condenser control overlap: " + site);
                    if (hit && (InstrumentArea.fluid(PortStencil.CONDENSER, false, x,y) != site
                            || InstrumentArea.fluid(PortStencil.CONDENSER, true, x,y) != null
                            || InstrumentArea.fluid(PortStencil.ELECTROLYSIS, false, x,y) != null))
                        throw new AssertionError("Lookup on wrong sheet: " + site);
                }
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
        System.out.println("InstrumentArea: " + count + " linked pixels checked, no control overlap");
    }
}
