package io.github.tki_sor.veilmatics.client;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** One outstanding workshop interaction. Vanilla owns prediction and reconciliation. */
public final class PlacementAck {
    public interface SequenceSource {
        int veilmatics$currentSequence();
    }

    private record Pending<W>(WeakReference<W> world, BlockPos pos, int sequence, long sentAt) {}
    private static final Tracker<ClientLevel> tracker = new Tracker<>();

    static final class Tracker<W> {
        private @Nullable Pending<W> flight;

        void track(W level, BlockPos pos, int before, int after, long now) {
            // A guard can cancel useItemOn before vanilla starts the prediction.
            if (after != before) {
                flight = new Pending<>(new WeakReference<>(level), pos.immutable(), after, now);
            }
        }

        void acknowledged(W level, int sequence) {
            var sent = flight;
            if (sent != null && sent.world.get() == level && sequence - sent.sequence >= 0) flight = null;
        }

        private @Nullable Pending<W> current(@Nullable W level) {
            if (flight != null && (level == null || flight.world.get() != level)) flight = null;
            return flight;
        }

        @Nullable BlockPos position(@Nullable W level) {
            var sent = current(level);
            return sent == null ? null : sent.pos;
        }

        // Stop automatic work on timeout. A late ACK must still reconcile the predicted block.
        boolean timedOut(@Nullable W level, long now) {
            var sent = current(level);
            return sent != null && now - sent.sentAt >= 5_000_000_000L;
        }
    }

    private PlacementAck() {}

    static int sequence(ClientLevel level) {
        return ((SequenceSource) (Object) level).veilmatics$currentSequence();
    }

    static void track(ClientLevel level, BlockPos pos, int before) {
        tracker.track(level, pos, before, sequence(level), System.nanoTime());
    }

    public static void acknowledged(ClientLevel level, int sequence) {
        tracker.acknowledged(level, sequence);
        BeltDrawing.acknowledge(level, sequence);
    }

    static boolean pending() {
        return position() != null;
    }

    static @Nullable BlockPos position() {
        return tracker.position(Minecraft.getInstance().level);
    }

    static boolean timedOut() {
        return tracker.timedOut(Minecraft.getInstance().level, System.nanoTime());
    }
}
