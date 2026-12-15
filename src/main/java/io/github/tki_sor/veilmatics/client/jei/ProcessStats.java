package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;

/// The power rail is a rate; batch energy is stable when an upgrade shortens a run.
record ProcessStats(Power kind, int amount, int ticks, int fasterTicks) {
    enum Power { NONE, GRID_IN, GRID_OUT, CELL, FUEL, WATER, FLOW, WHEEL, PRESS, MOON }
    record Reading(String power, String energy, String duration) {}
    record SteamDemand(int loadPercent, String makeup) {}

    record Rate(double batchesPerMinute) {
        static Rate at(int ticks, int loadPercent) {
            return new Rate(ticks <= 0 ? 0 : 60.0 * Electrical.TICKS_PER_SECOND * loadPercent / (100.0 * ticks));
        }

        String items(int count) {
            return EngineeringUnits.perMinute(count * batchesPerMinute);
        }

        String flow(int milliBuckets) {
            return EngineeringUnits.flowPerMinute(milliBuckets * batchesPerMinute);
        }

        SteamDemand suppliedBySteam(int joulesPerBatch) {
            double joulesPerMinute = batchesPerMinute * joulesPerBatch;
            int percent = (int) Math.round(100 * joulesPerMinute / (Electrical.STEAM_W * 60.0));
            double makeup = joulesPerMinute / Electrical.STEAM_BATCH_J * ProcessWater.STEAM_MB;
            return new SteamDemand(percent, EngineeringUnits.flowPerMinute(makeup));
        }
    }

    static ProcessStats unpowered(int ticks) {
        return new ProcessStats(Power.NONE, 0, ticks, 0);
    }

    String energyPerItem(int primaryYield) {
        return primaryYield <= 0 || joules() == 0 ? "" : EngineeringUnits.energy((double) joules() / primaryYield);
    }

    int joules() {
        return switch (kind) {
            case GRID_IN, GRID_OUT -> amount;
            case CELL -> amount * Electrical.CELL_BATCH_J;
            default -> 0;
        };
    }

    int previewTicks() {
        return Math.max(1, ticks);
    }

    Reading readAt(int periodTicks) {
        int energy = joules();
        return new Reading(energy <= 0 || periodTicks <= 0 ? "" : EngineeringUnits.power(Electrical.watts(energy, periodTicks)),
                energy <= 0 ? "" : EngineeringUnits.energy(energy), EngineeringUnits.duration(Electrical.seconds(periodTicks)));
    }

    double motorJ(boolean upgraded) {
        if (kind != Power.PRESS) return 0;
        return (double) amount * Electrical.MOTOR_J / (PressRule.READY * (upgraded ? 2 : 1));
    }
}
