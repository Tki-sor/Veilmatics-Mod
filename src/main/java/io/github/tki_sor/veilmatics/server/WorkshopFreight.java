package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.TICKS_PER_SECOND;

import io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Plan;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

/// A section through the running line, not a bill of materials. A crystal
/// consumed by the next station still has to cross the gap between them.
/// These sections overlap; never add them up to price a production order.
public enum WorkshopFreight {
    ORDER("order"), INPUT("feed"), OUTPUT("out"), WASTE("copper"),
    CHIPS("chips"), RETURN("return"), COAL("coal");

    private final String key;

    WorkshopFreight(String key) {
        this.key = "haul." + key;
    }

    public String key() { return key; }

    public static List<WorkshopFreight> sections(Plan<Resource> plan) {
        if (plan.product() == GRID) return List.of(COAL);
        if (plan.product() == CRYSTAL) return List.of(ORDER, INPUT, OUTPUT, WASTE, COAL);
        return plan.banks().containsKey(FULL)
                ? List.of(ORDER, INPUT, OUTPUT, WASTE, CHIPS, RETURN, COAL)
                : List.of(ORDER, INPUT, OUTPUT, WASTE, CHIPS, COAL);
    }

    public record Cargo(Resource item, double perMinute) {}
    public static final int MINUTE = 60 * TICKS_PER_SECOND;

    public record Bank(long parallel, long dedicated, int length, boolean fast, OptionalLong coldLanes) {
        public long firstTicks() { return BeltTransfer.firstTicks(length, fast); }
        public long firstMinute() { return delivered(MINUTE); }

        public Flight flight(int elapsed, boolean cold) {
            int pickup = BeltTransfer.stepTicks(fast);
            return new Flight(elapsed - pickup, Math.toIntExact(firstTicks() - pickup), 2 * pickup, cold);
        }

        public long delivered(long elapsed) {
            return parallel * BeltTransfer.delivered(elapsed, length, fast);
        }
    }

    /// Per-lane view after the first pickup. The first parcel is numbered
    /// zero. At the exact handoff tick it has left the belt and belongs
    /// only to delivered(). A warm view allows pre-existing cargo.
    public record Flight(int elapsed, int travel, int cadence, boolean cold) {
        public int youngest(int start) { return start + Math.floorMod(elapsed - start, cadence); }
        public int end() { return cold ? Math.min(travel, elapsed + 1) : travel; }
        public int serial(int age) { return (elapsed - age) / cadence; }
    }

    /// Full stores at pickup, empty lanes, free receiver, no splitter, lift
    /// or competing pickup. The pooled value assumes independently fed lanes
    /// sharing space; the dedicated value reserves whole lanes per material.
    public record Shipment(List<Cargo> cargo, double perMinute, Bank normal, Bank fast) {
        private static Bank bank(List<Cargo> cargo, double rate, int length, boolean fast) {
            long parallel = BeltTransfer.lanes(rate, fast);
            long dedicated = 0;
            long pieces = 0;
            for (Cargo part : cargo) {
                dedicated += BeltTransfer.lanes(part.perMinute(), fast);
                pieces += ProductionLine.roundUp(part.perMinute());
            }
            return new Bank(parallel, dedicated, length, fast, BeltTransfer.lanesBy(pieces, MINUTE, length, fast));
        }

        /// The drawing repeats a balanced mix instead of painting all plate
        /// deliveries first. No prices or throughput calculations use this
        /// sample. A four-pack shows four wafers, four plates and one cell.
        public List<Resource> sample() {
            if (perMinute <= 0) return List.of();
            double smallest = perMinute;
            for (var c : cargo) if (c.perMinute > 0) smallest = Math.min(smallest, c.perMinute);
            int size = Math.clamp(Math.round(perMinute / smallest), 1, 24);
            var drawn = new ArrayList<Resource>(size);
            double[] due = new double[cargo.size()];
            for (int k = 0; k < size; ++k) {
                int next = 0;
                for (int i = 0; i < cargo.size(); ++i) {
                    due[i] += cargo.get(i).perMinute;
                    if (due[i] > due[next]) next = i;
                }
                drawn.add(cargo.get(next).item);
                due[next] -= perMinute;
            }
            return List.copyOf(drawn);
        }
    }

    public Shipment quote(Plan<Resource> plan, int length) {
        var cargo = manifest(plan);
        double rate = 0;
        for (Cargo c : cargo) rate += c.perMinute();
        return new Shipment(cargo, rate, Shipment.bank(cargo, rate, length, false),
                Shipment.bank(cargo, rate, length, true));
    }

    private List<Cargo> manifest(Plan<Resource> plan) {
        return switch (this) {
            case ORDER -> List.of(new Cargo(plan.product(), plan.delivered() * 60));
            case INPUT -> List.of(in(plan, CRYSTAL, COPPER), in(plan, CRYSTAL, SHARD));
            case OUTPUT -> {
                int residue = plan.banks().get(CRYSTAL).process().byproducts().getOrDefault(NUGGET, 0);
                yield List.of(new Cargo(CRYSTAL, plan.actual(plan.rate(CRYSTAL)) * 60),
                        new Cargo(NUGGET, plan.cycles(CRYSTAL) * residue * 60));
            }
            case WASTE -> List.of(returned(plan, NUGGET));
            case CHIPS -> plan.banks().containsKey(FULL)
                    ? List.of(in(plan, MODULE, CRYSTAL), in(plan, MODULE, STEEL), in(plan, MODULE, FULL))
                    : List.of(in(plan, MODULE, CRYSTAL), in(plan, MODULE, STEEL));
            case RETURN -> List.of(returned(plan, EMPTY));
            case COAL -> List.of(in(plan, GENERATION, FUEL));
        };
    }

    private static Cargo in(Plan<Resource> plan, Resource bank, Resource item) {
        return new Cargo(item, plan.intake(bank, item) * 60);
    }

    private static Cargo returned(Plan<Resource> plan, Resource item) {
        return new Cargo(item, plan.actual(plan.byproducts().getOrDefault(item, 0.0)) * 60);
    }
}
