package io.github.tki_sor.veilmatics.server;

import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A station holds only a direction and an allowance, never the cart's cargo.
/// Cap the entire visit at the initial deficit. A hopper withdrawing each
/// stroke must not turn a small top-up into a drain of the whole train.
final class RailVisit {
    final UUID id;
    final Direction heading;
    int remaining;
    long next;
    boolean released;

    RailVisit(UUID id, Direction heading, int remaining, long next, boolean released) {
        this.id = id;
        this.heading = heading;
        this.remaining = remaining;
        this.next = next;
        this.released = released;
    }

    void write(ValueOutput out) {
        out.putLong("sidingHi", id.getMostSignificantBits());
        out.putLong("sidingLo", id.getLeastSignificantBits());
        out.putString("travel", heading.getName());
        out.putInt("manifestLeft", remaining);
        out.putLong("serviceAt", next);
        out.putBoolean("departing", released);
    }

    static @Nullable RailVisit read(ValueInput in) {
        var name = in.getStringOr("travel", "");
        for (var d : Direction.Plane.HORIZONTAL) {
            if (!d.getName().equals(name)) continue;
            var id = new UUID(in.getLongOr("sidingHi", 0), in.getLongOr("sidingLo", 0));
            return new RailVisit(id, d, Math.clamp(in.getIntOr("manifestLeft", 0), 0, 1728),
                    in.getLongOr("serviceAt", 0), in.getBooleanOr("departing", false));
        }
        return null;
    }

    static void redact(CompoundTag tag) {
        tag.remove("sidingHi");
        tag.remove("sidingLo");
        tag.remove("travel");
        tag.remove("manifestLeft");
        tag.remove("serviceAt");
        tag.remove("departing");
    }
}
