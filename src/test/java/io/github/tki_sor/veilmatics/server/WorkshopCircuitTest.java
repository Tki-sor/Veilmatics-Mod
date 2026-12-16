package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource.*;
import static io.github.tki_sor.veilmatics.server.WorkshopTicket.count;
import static io.github.tki_sor.veilmatics.simulation.planning.SteamSupply.Drive.*;

import io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import io.github.tki_sor.veilmatics.simulation.planning.EtchStartup;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Plan;
import io.github.tki_sor.veilmatics.simulation.planning.SteamSupply;
import java.util.List;
import java.util.Map;

public final class WorkshopCircuitTest {
    private static final SteamSupply DIRECT = new SteamSupply(false, SHAFT);
    private static final SteamSupply ELECTRIC = new SteamSupply(false, SteamSupply.Drive.ELECTRIC);

    private WorkshopCircuitTest() {}

    public static void main(String[] args) {
        var single = WorkshopCircuit.size(MODULE, 1, 100, false, DIRECT, Map.of(),
                new WorkshopCircuit.ChipRoute(false, true), null);
        equal(single.installed().getOrDefault(MODULE, 0L), 1);
        equal(single.installed().getOrDefault(DRIVE, 0L), 0);
        var quad = WorkshopCircuit.size(MODULE, 2, 100, false, DIRECT, Map.of(),
                new WorkshopCircuit.ChipRoute(true, false), null);
        equal(quad.installed().getOrDefault(DRIVE, 0L), 1);
        equal(quad.installed().getOrDefault(MODULE, 0L), 0);
        equal(quad.lot(4).byproducts().getOrDefault(EMPTY, 0L), 1);
        var plan = order(DIRECT, false, Map.of());
        equal(count(plan, CRYSTAL), 3);
        equal(count(plan, WATER), 3);
        equal(count(plan, GRID), 1);
        var meters = WorkshopCircuit.crystalBank(3, false, false);
        near(meters.crystals(), 1.5);
        near(meters.freshMb() * 60, 33_750);
        near(meters.generatedW(), 6_000);
        near(meters.fuel() * 60, 11.25);
        var ticket = WorkshopTicket.issue(plan, DIRECT, 90, 1);
        equal(ticket.fuel(), 12);
        equal(ticket.deliveryMb(), 34_500);
        equal(ticket.storedJ(), 24_000);
        equal(ticket.lot().byproducts().get(NUGGET), 90);
        equal(WorkshopTicket.issue(plan, DIRECT, 90, 2).fuel(), 11);
        var run = plan.coverage(90, Map.of(SHARD, 90L, COPPER, 90L, FUEL, 11L));
        equal(run.ready(), 88);
        equal(run.next().get(FUEL), 1);
        var pressure = WorkshopTicket.backup(plan, DIRECT, ReserveValve.OPEN, 60);
        equal(pressure.drawMb(), 18_500);
        equal(pressure.tanks().orElseThrow(), 2);
        equal(WorkshopTicket.backup(plan, DIRECT, new ReserveValve(8), 60).tanks().orElseThrow(), 3);
        if (WorkshopTicket.backup(plan, DIRECT, new ReserveValve(16), 60).tanks().isPresent())
            throw new AssertionError("A locked reserve cannot be drawn");
        var hand = new SteamSupply(false, HAND);
        var buckets = WorkshopTicket.issue(order(hand, false, Map.of()), hand, 90, 1);
        equal(buckets.deliveryMb(), 36_000);
        equal(buckets.retainedMb(), 1_500);
        var relay = order(ELECTRIC, false, Map.of());
        var loop = WorkshopCircuit.meters(relay, ELECTRIC);
        near(loop.generatedW(), 60_000 / 7.);
        near(loop.generatedW(), loop.etchingW() + loop.pumpW());
        equal(count(relay, GRID), 2);
        var billed = WorkshopTicket.issue(relay, ELECTRIC, 90, 1);
        equal(billed.fuel(), 17);
        equal(billed.deliveryMb(), 39_500);
        equal(billed.storedJ(), 26_000);
        var split = order(DIRECT, true, Map.of());
        equal(count(split, COPPER), 3);
        equal(count(split, GRID), 2);
        near(split.rate(GENERATION), 12_000);
        equal(split.lot(90).byproducts().get(NUGGET), 180);
        equal(split.lot(90).inputs().get(FUEL), 23);
        near(order(DIRECT, true, Map.of(GRID, 1)).delivered(), 1);
        near(order(DIRECT, false, Map.of(WATER, 0)).delivered(), 0);
        var startup = new EtchStartup(3, 3, 2, 90);
        equal(startup.after(30, false).crystals(), 87);
        equal(startup.after(30, true).crystals(), 90);
        near(startup.completion(false), 62);
        var jacket = new CondenserDuty(1_250, 2, 20_000);
        equal(jacket.waitTicks(), 160);
        equal(jacket.continuousW(), 4_000);
        equal(new CondenserDuty(1_000, 0).waitTicks(), -1);
        checkSharedOrder();
        checkBelt();
        checkFreight(quad);
        checkConservation();
        System.out.println("WorkshopCircuitTest OK");
    }

    private static Plan<Resource> order(SteamSupply drive, boolean raw, Map<Resource, Integer> pins) {
        return WorkshopCircuit.size(CRYSTAL, 1.5, 100, raw, drive, pins, null, null);
    }

    private static void checkSharedOrder() {
        var a = new ProductionLine.Process<>("A", 1, 2, Map.of("B", 1, "C", 1), Map.of(), Map.of());
        var b = new ProductionLine.Process<>("B", 2, 1, Map.of("C", 3), Map.of(), Map.of());
        var c = new ProductionLine.Process<>("C", 4, 1, Map.of("D", 2), Map.of(), Map.of());
        var plan = new ProductionLine<>("A", List.of(a, b, c)).size(1, Map.of());
        near(plan.rate("C"), 2.5);
        equal(plan.lot(1).runs("C"), 1);
        equal(plan.lot(2).runs("C"), 2);
        var cycle = new ProductionLine.Process<>("C", 1, 1, Map.of("A", 1), Map.of(), Map.of());
        try {
            new ProductionLine<>("A", List.of(a, b, cycle));
            throw new AssertionError("An unresolved loop must not yield a finite target");
        } catch (IllegalArgumentException expected) {
            equal(plan.lot(0).runs("C"), 0);
        }
    }

    private static void checkFreight(Plan<Resource> quad) {
        var ordinary = order(DIRECT, false, Map.of());
        var feed = WorkshopFreight.INPUT.quote(ordinary, 5);
        near(feed.perMinute(), 180);
        equal(feed.normal().parallel(), 3);
        equal(feed.normal().dedicated(), 4);
        equal(feed.fast().parallel(), 2);
        equal(feed.normal().firstTicks(), 48);
        equal(feed.normal().firstMinute(), 219);
        equal(feed.normal().coldLanes().orElseThrow(), 3);
        var copper = order(DIRECT, true, Map.of());
        // Two sources of nuggets; only one shares the crystal output station.
        near(WorkshopFreight.OUTPUT.quote(copper, 5).perMinute(), 180);
        near(WorkshopFreight.WASTE.quote(copper, 5).perMinute(), 180);
        near(WorkshopFreight.WASTE.quote(ordinary, 5).perMinute(), 90);
        near(WorkshopFreight.COAL.quote(ordinary, 5).perMinute(), 11.25);
        var limited = order(DIRECT, true, Map.of(GRID, 1));
        near(WorkshopFreight.INPUT.quote(limited, 5).perMinute(), 120);
        var noWater = order(DIRECT, false, Map.of(WATER, 0));
        equal(WorkshopFreight.OUTPUT.quote(noWater, 1).normal().parallel(), 0);
        var parts = WorkshopFreight.CHIPS.quote(quad, 5);
        near(parts.perMinute(), 270);
        equal(parts.normal().parallel(), 4);
        equal(parts.normal().dedicated(), 5);
        var kit = parts.sample();
        equal(kit.size(), 9);
        equal(java.util.Collections.frequency(kit, CRYSTAL), 4);
        equal(java.util.Collections.frequency(kit, STEEL), 4);
        equal(java.util.Collections.frequency(kit, FULL), 1);
        equal(feed.sample().size(), 2);
        equal(WorkshopFreight.INPUT.quote(noWater, 5).sample().size(), 0);
        equal(feed.normal().delivered(47), 0);
        equal(feed.normal().delivered(48), 3);
        equal(feed.fast().delivered(23), 0);
        equal(feed.fast().delivered(24), 2);
        equal(feed.fast().delivered(48), 8);
        equal(feed.fast().delivered(1200), 296);
        for (var line : java.util.List.of(feed.normal(), feed.fast(), parts.normal(), parts.fast())) {
            long sum = 0;
            int step = 2 * BeltTransfer.stepTicks(line.fast());
            for (int elapsed = 0; elapsed <= WorkshopFreight.MINUTE; ++elapsed) {
                if (elapsed >= line.firstTicks() && (elapsed - line.firstTicks()) % step == 0) sum += line.parallel();
                equal(line.delivered(elapsed), sum);

                // One complete cold start, including the first crate, not
                // just the steady interval or the number at the receiver.
                var flight = line.flight(elapsed, true);
                long picked = (elapsed + step / 2) / step;
                long onBelt = 0;
                for (int age = flight.youngest(0); age < flight.end(); age += flight.cadence()) {
                    equal(flight.serial(age), picked - 1 - onBelt);
                    ++onBelt;
                }
                equal(sum + onBelt * line.parallel(), picked * line.parallel());
                int cut = flight.travel() / 2;
                long front = 0, back = 0;
                for (int age = flight.youngest(0); age < Math.min(cut, flight.end()); age += flight.cadence()) ++front;
                for (int age = flight.youngest(cut); age < flight.end(); age += flight.cadence()) ++back;
                equal(front + back, onBelt);
            }
            equal(sum, line.firstMinute());
        }
        near(WorkshopFreight.RETURN.quote(quad, 5).perMinute(), 30);
        if (WorkshopFreight.ORDER.quote(ordinary, 150).normal().coldLanes().isPresent())
            throw new AssertionError("No number of empty 150-block runs can beat first arrival");
        var shortRun = WorkshopFreight.ORDER.quote(ordinary, 148);
        equal(shortRun.normal().coldLanes().orElseThrow(), 90);
        equal(shortRun.normal().firstMinute(), 2);
    }

    private static void checkBelt() {
        equal(BeltTransfer.delivered(1_200, 4, false), 73);
        equal(BeltTransfer.delivered(1_200, 4, true), 148);
        for (int length = 1; length <= 48; length++)
            for (int goal = 1; goal <= 180; goal++)
                for (boolean fast : List.of(false, true)) {
                    long tick = BeltTransfer.finishTicks(goal, 3, length, fast);
                    if (3 * BeltTransfer.delivered(tick - 1, length, fast) >= goal
                            || 3 * BeltTransfer.delivered(tick, length, fast) < goal)
                        throw new AssertionError("Wrong first delivery estimate");
                }
    }

    private static void checkConservation() {
        for (boolean recovery : List.of(false, true)) {
            for (var drive : SteamSupply.Drive.values()) {
                var supply = new SteamSupply(recovery, drive);
                for (boolean ore : List.of(false, true)) {
                    var plan = order(supply, ore, Map.of());
                    long fuel = 0, water = 0;
                    for (int n = 1; n <= 50; n++) {
                        var ticket = WorkshopTicket.issue(plan, supply, 17, n);
                        fuel += ticket.fuel();
                        water += ticket.deliveryMb();
                        long cells = n * 17L * (ore ? 2 : 1);
                        equal(water, (recovery ? 0 : 1_000 * fuel) + 250 * cells + ticket.retainedMb());
                        equal(32_000 * fuel, 4_000 * cells + (drive == SteamSupply.Drive.ELECTRIC ? 4 * water : 0)
                                + ticket.storedJ());
                    }
                }
            }
        }
    }

    private static void equal(long value, long expected) {
        if (value != expected) throw new AssertionError(value + " != " + expected);
    }

    private static void near(double value, double expected) {
        if (!(Math.abs(value - expected) <= 1e-8)) throw new AssertionError(value + " != " + expected);
    }
}
