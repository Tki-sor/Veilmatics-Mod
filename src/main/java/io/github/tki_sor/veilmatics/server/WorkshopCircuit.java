package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Plan;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Process;
import io.github.tki_sor.veilmatics.simulation.planning.SteamSupply;
import java.util.ArrayList;
import java.util.Map;

/// A recipe specifies per-operation quantities, not rounded per-minute display rates.
/// Keep the graph independent of client registries so real workshop tests can use it too.
public final class WorkshopCircuit {
    public enum Resource {
        CRYSTAL, COPPER, RAW, SHARD, NUGGET, MODULE, STEEL, FULL, EMPTY, DRIVE,
        WATER, FUEL, GENERATION, GRID, JACKET
    }

    public record ChipRoute(boolean quad, boolean upgraded) {
        public int output() { return quad ? 4 : 1; }
    }

    /// Flow rates in items/s, mB/s and W, except primeMb which is a one-time charge.
    public record Meters(double crystals, double etchingMb, double refiningMb, double boilerMb,
                         double recycledMb, long primeMb, double generatedW, double pumpW,
                         double etchingW, double refiningW, double assemblyW, double chargingW,
                         double fuel) {
        public double freshMb() { return etchingMb + refiningMb + boilerMb; }
        public double workingW() { return generatedW - pumpW; }
    }

    private WorkshopCircuit() {}

    public static Meters crystalBank(int count, boolean boosted, boolean condense) {
        var supply = new SteamSupply(condense, SteamSupply.Drive.SHAFT);
        double rate = count / seconds(workshopTicks(boosted));
        var plan = size(CRYSTAL, rate, boosted ? 200 : 100, false, supply, Map.of(), null, null);
        return meters(plan, supply);
    }

    public static Plan<Resource> size(Resource product, double target, int speedPercent, boolean fromOre,
                                      SteamSupply supply, Map<Resource, Integer> fixed,
                                      ChipRoute chips, CondenserDuty cooler) {
        if (speedPercent < 1 || speedPercent > 200) throw new IllegalArgumentException("Invalid duty");
        var steps = new ArrayList<Process<Resource>>();
        if (product == MODULE) {
            int n = chips.output();
            steps.add(new Process<>(MODULE, n, seconds(workshopTicks(!chips.quad && chips.upgraded)),
                    chips.quad ? Map.of(STEEL, n, CRYSTAL, n, FULL, 1)
                            : Map.of(STEEL, n, CRYSTAL, n, GRID, ASSEMBLY_J),
                    chips.quad ? Map.of(EMPTY, 1) : Map.of(), chips.quad ? Map.of(DRIVE, 1)
                            : chips.upgraded ? Map.of(MODULE, 1) : Map.of()));
            if (chips.quad)
                steps.add(new Process<>(FULL, 1, seconds(MoonCycle.resonanceTicks(true)),
                        Map.of(EMPTY, 1, GRID, MoonCycle.resonanceJ()), Map.of(), Map.of()));
        }
        double time = seconds(WORKSHOP_TICKS) * 100 / speedPercent;
        int electrical = ELECTROLYSIS_J + supply.pumpingJoules(ELECTROLYSIS_MB);
        steps.add(new Process<>(CRYSTAL, 1, time,
                Map.of(COPPER, 1, SHARD, 1, WATER, ELECTROLYSIS_MB, GRID, electrical),
                Map.of(NUGGET, 1), speedPercent > 100 ? Map.of(MODULE, 1) : Map.of()));
        if (fromOre)
            steps.add(new Process<>(COPPER, 1, seconds(WORKSHOP_TICKS),
                    Map.of(RAW, 1, WATER, ELECTROLYSIS_MB, GRID, electrical), Map.of(NUGGET, 1), Map.of(CRYSTAL, 1)));

        steps.add(new Process<>(GRID, supply.netJoules(), (double) STEAM_BATCH_J / CABLE_W,
                Map.of(GENERATION, STEAM_BATCH_J), Map.of(), Map.of()));
        int continuousW = cooler == null ? STEAM_W : cooler.continuousW();
        Map<Resource, Integer> installation = !supply.condense() ? Map.of()
                : cooler == null ? Map.of(CRYSTAL, 1, WATER, STEAM_MB)
                : Map.of(CRYSTAL, 1, WATER, STEAM_MB + cooler.waterMb(), JACKET, 1);
        steps.add(new Process<>(GENERATION, STEAM_BATCH_J,
                (double) STEAM_BATCH_J / (continuousW > 0 ? continuousW : STEAM_W),
                supply.condense() ? Map.of(FUEL, 1) : Map.of(FUEL, 1, WATER, STEAM_MB),
                Map.of(), installation));
        if (!supply.manual())
            steps.add(new Process<>(WATER, 1, seconds(PUMP_TICKS) / PUMP_MB, Map.of(), Map.of(), Map.of()));
        var result = new ProductionLine<>(product, steps).size(target, fixed);
        return continuousW == 0 ? result.stopped() : result;
    }

    public static Meters meters(Plan<Resource> plan, SteamSupply supply) {
        double cells = plan.intake(CRYSTAL, WATER);
        double refining = plan.intake(COPPER, WATER);
        double steam = plan.intake(GENERATION, WATER);
        double recycled = supply.condense() ? plan.cycles(GENERATION) * STEAM_MB : 0;
        return new Meters(plan.actual(plan.rate(CRYSTAL)), cells, refining, steam, recycled,
                plan.installed().getOrDefault(WATER, 0L), plan.actual(plan.rate(GENERATION)),
                supply.pumpWatts(cells + refining + steam), plan.intake(CRYSTAL, GRID) - supply.pumpWatts(cells),
                plan.intake(COPPER, GRID) - supply.pumpWatts(refining), plan.intake(MODULE, GRID),
                plan.intake(FULL, GRID), plan.intake(GENERATION, FUEL));
    }
}
