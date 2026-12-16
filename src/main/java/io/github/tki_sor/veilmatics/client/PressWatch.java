package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import net.minecraft.network.chat.Component;

/// A press has no block entity. While the cursor stays here, the already
/// synchronized stroke number is sufficient to tell a moving ram from a
/// parked billet. Do not read the surrounding stock, infer a blocked belt
/// from a finished plate, or pretend the first frame proves shaft power.
final class PressWatch {
    enum Phase {
        EMPTY(ProcessBuffer.IDLE, "factory.veilmatics.hold"),
        BILLET(ProcessBuffer.IDLE, "factory.veilmatics.billet"),
        STROKE(ProcessBuffer.RUNNING, "machine_ports.veilmatics.press.stroke"),
        STILL(ProcessBuffer.PAUSED, "factory.veilmatics.pause"),
        PLATE(ProcessBuffer.IDLE, "factory.veilmatics.awaiting_pickup"),
        JAM(ProcessBuffer.JAMMED, "machine_ports.veilmatics.press.blocked");

        final int mode;
        final Component label;
        Phase(int mode, String key) {
            this.mode = mode;
            label = Component.translatable(key);
        }
    }

    private int previous = -1;
    private long changed;
    private Phase phase = Phase.EMPTY;

    Phase current() {
        return phase;
    }

    Phase observe(int stage, long now) {
        return observe(stage, now, false);
    }

    Phase observe(int stage, long now, boolean refused) {
        if (refused) {
            phase = Phase.JAM;
            previous = stage;
            changed = now;
        } else if (previous != stage || now < changed || phase == Phase.JAM) {
            boolean advanced = previous >= PressRule.EMPTY && stage > previous && now >= changed;
            phase = switch (stage) {
                case PressRule.EMPTY -> Phase.EMPTY;
                case PressRule.READY -> Phase.PLATE;
                default -> advanced ? Phase.STROKE : Phase.BILLET;
            };
            previous = stage;
            changed = now;
        } else if (PressStroke.still(stage, now - changed)) {
            phase = Phase.STILL;
        }
        return phase;
    }
}
