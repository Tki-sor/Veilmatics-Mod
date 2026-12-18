package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/// Read the press tower's actual local route and carrier only when inspected.
/// No packet stream, inventory transfer or simulated power purchase is needed.
final class PressTowerStatus {
    private static final String TEXT = "status.veilmatics.press_lift.readout.";

    static Component fitting(ServerLevel level, BlockPos at) {
        var body = VoxelPlant.read(level,at);
        var core = body.core();
        if (!body.formed() || core == null) return body.message();
        for (var flight : PressTowerLiftPlan.read(body).flights()) {
            if (flight.head().equals(at) || flight.holds(at)) return show(level,core,flight,"lift");
            for (var stop : flight.landings()) if (stop.rollers().contains(at))
                return show(level,core,flight,stop.inbound()?"feed":"exit");
        }
        return message("detached");
    }

    static Component foot(ServerLevel level, BlockPos at) {
        var body = VoxelPlant.read(level,at);
        var core = body.core();
        var lower = body.parts().get(at.below());
        // A foot in a hall with several independent lifts cannot tell
        // which vehicle the player means; read the particular guide instead.
        if (!body.formed() || core == null || lower != null && PressHallPlan.COLUMN.equals(lower.role()))
            return body.message();
        var flights = PressTowerLiftPlan.read(body).flights();
        return flights.size()==1?show(level,core,flights.getFirst(),"lift"):body.message();
    }

    private static Component show(ServerLevel level, BlockPos core, PressTowerLiftPlan.Flight flight, String label) {
        if (!(TransportBlockEntity.present(level,core) instanceof PressHallCabinet cabinet))
            return message("waiting");
        for (var carrier : cabinet.lifts()) {
            if (!flight.holds(carrier.seat())) continue;
            boolean stopped = level.hasNeighborSignal(core) || level.hasNeighborSignal(flight.head());
            return Component.translatable(TEXT+"line",message(label),reason(carrier.phase(),stopped),
                    message(carrier.occupied()?"loaded":"empty"));
        }
        return message("waiting");
    }

    static Component reason(PressLiftCarriage.Phase phase, boolean redstone) {
        if (redstone) return message("off");
        return message(switch (phase) {
            case WAIT_STOCK -> "wait_stock";
            case WAIT_ROUTE -> "wait_route";
            case RETURN -> "return";
            case INFEED -> "infeed";
            case LIFT -> "moving";
            case UNLOAD -> "unload";
            case WAIT_OUT -> "wait_out";
            case STARVED -> "starved";
            case OBSTRUCTED -> "obstructed";
            case AFTER_EDIT -> "after_edit";
        });
    }

    private static Component message(String key) { return Component.translatable(TEXT+key); }
    private PressTowerStatus() {}
}
