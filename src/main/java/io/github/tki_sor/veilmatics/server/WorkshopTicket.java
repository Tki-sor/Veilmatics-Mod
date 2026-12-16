package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.TICKS_PER_SECOND;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;
import static io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.roundUp;

import io.github.tki_sor.veilmatics.server.WorkshopCircuit.Resource;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Lot;
import io.github.tki_sor.veilmatics.simulation.planning.ProductionLine.Plan;
import io.github.tki_sor.veilmatics.simulation.planning.SteamSupply;
import java.util.OptionalLong;

/// Gross quantities to take from stock, separate from rates and installed parts.
/// A second shipment can spend the remainder of the first, but not its fuel again.
public record WorkshopTicket(long quantity, int shipment, Lot<Resource> lot, long processMb,
                             long boilerMb, long deliveryMb, long retainedMb, long storedJ) {
    public static WorkshopTicket issue(Plan<Resource> plan, SteamSupply supply, long quantity, int shipment) {
        if (shipment < 1 || quantity < 0) throw new IllegalArgumentException("Invalid delivery");
        long total = Math.multiplyExact(quantity, shipment);
        var through = plan.lot(total);
        var prior = plan.lot(total - quantity);
        var current = through.since(prior);
        long process = processMb(current);
        long steam = boilerMb(current, supply);
        long delivered = process + steam;
        long excess = 0;
        if (supply.manual()) {
            long hand = handFill(plan, through);
            delivered = hand - handFill(plan, prior) + steam;
            excess = hand - processMb(through);
        }
        return new WorkshopTicket(quantity, shipment, current, process, steam,
                delivered, excess, through.surplus().getOrDefault(GRID, 0L));
    }

    public long fuel() { return lot.inputs().getOrDefault(FUEL, 0L); }

    public static int count(Plan<Resource> plan, Resource part) {
        var bank = plan.banks().get(part);
        return bank == null ? 0 : bank.count();
    }

    private static long boilerMb(Lot<Resource> lot, SteamSupply supply) {
        return supply.condense() ? 0 : Math.multiplyExact(lot.runs(GENERATION), STEAM_MB);
    }

    private static long processMb(Lot<Resource> lot) {
        return Math.multiplyExact(lot.runs(CRYSTAL) + lot.runs(COPPER), ELECTROLYSIS_MB);
    }

    private static long handFill(Plan<Resource> plan, Lot<Resource> lot) {
        return BUCKET_MB * (SteamSupply.buckets(lot.runs(CRYSTAL), count(plan, CRYSTAL))
                + SteamSupply.buckets(lot.runs(COPPER), count(plan, COPPER)));
    }

    public record Backup(long totalMb, long onBoardMb, long drawMb, long flowTanks,
                         long usableMb, OptionalLong tanks) {}

    /// Model an interruption starting with full machine tanks. Only the direct boiler
    /// and the cells can donate their own inventory to themselves; never pool it.
    public static Backup backup(Plan<Resource> plan, SteamSupply supply, ReserveValve valve, int seconds) {
        if (seconds <= 0) throw new IllegalArgumentException("Expected a positive interruption");
        var meters = WorkshopCircuit.meters(plan, supply);
        var ticket = issue(plan, supply, roundUp(plan.delivered() * seconds), 1);
        long processMb = ticket.processMb;
        long steamMb = ticket.boilerMb;
        long onBoard = Math.min(steamMb, (long) CAPACITY_MB * count(plan, GENERATION));
        for (var stage : new Resource[]{CRYSTAL, COPPER}) {
            long demand = ticket.lot.runs(stage) * ELECTROLYSIS_MB;
            onBoard += Math.min(demand, (long) CAPACITY_MB * count(plan, stage));
        }
        long total = processMb + steamMb;
        long draw = total - onBoard;
        long flow = draw == 0 ? 0 : roundUp(meters.freshMb() * EMERGENCY_TICKS /
                (TICKS_PER_SECOND * EMERGENCY_MB));
        int usable = valve.usableMb();
        var tanks = draw == 0 ? OptionalLong.of(0) : usable == 0 ? OptionalLong.empty()
                : OptionalLong.of(Math.max(flow, Math.ceilDiv(draw, usable)));
        return new Backup(total, onBoard, draw, flow, usable, tanks);
    }
}
