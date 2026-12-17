package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleBench.Stop;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// Follow the actual partner of an idle finishing table. Only the public
/// name of a missing part may escape, never the contents of a store or a
/// remote chest. This observer must not quote a fresh kit or reserve stock.
final class AssemblyTrace {
    private AssemblyTrace() {}

    static ModuleBench follow(ServerLevel level, BlockPos pos, ModuleBench source) {
        if (!TransportBlockEntity.available(level, pos)) return source;
        return switch (TransportBlockEntity.present(level, pos)) {
            case JigTableEntity jig when jig.active(level) -> finish(level, jig, source);
            case LocatorTableEntity bed when bed.active(level) -> locating(level, bed, source);
            case PickerArmEntity arm when arm.active(level) && arm.output() == 0
                    && (arm.phase() == PickerArmEntity.Phase.FEED || arm.phase() == PickerArmEntity.Phase.WAIT)
                    && arm.pattern() != Items.AIR -> source.waiting(Stop.MATERIAL, raw(arm.pattern()));
            case null, default -> source;
        };
    }

    private static @Nullable DieDrumEntity owner(ServerLevel level, JigTableEntity jig) {
        if (jig.booked()) return null;
        DieDrumEntity owner = null;
        for (var face : KitTrussBlock.SIDES) {
            var pos = jig.getBlockPos().relative(face);
            if (TransportBlockEntity.present(level, pos) instanceof DieDrumEntity drum && drum.monitors(level, jig)) {
                if (owner != null) return null;
                owner = drum;
            }
        }
        return owner;
    }

    private static @Nullable Stop waiting(DieDrumEntity drum) {
        return switch (drum.phase()) {
            case DRY -> Stop.MATERIAL;
            case NO_ROOM, SPARES, SHELF, NO_BIN, CLEAR -> Stop.OUTPUT;
            case STOP -> Stop.PAUSED;
            case RESEARCH -> Stop.RESEARCH;
            case RETURNING -> Stop.RECLAIMING;
            case TURN -> Stop.PREPARING;
            case READY -> Stop.IDLE;
            default -> null;
        };
    }

    /// The drum may be waiting before the first die is even set. Reading
    /// "set a die" here would send the operator to the wrong end of the line.
    static @Nullable Component status(ServerLevel level, JigTableEntity jig) {
        if (!jig.isEmpty() || !jig.active(level)) return null;
        var owner = owner(level, jig);
        if (owner != null && waiting(owner) != null) return owner.stage();
        if (!jig.paired() || jig.phase() != JigTableEntity.Phase.PARTS) return null;
        var bed = LocatorTableEntity.aheadOf(level, jig);
        return bed != null && bed.product() == jig.product() && bed.phase() != LocatorTableEntity.Phase.DONE
                ? bed.read() : null;
    }

    private static ModuleBench finish(ServerLevel level, JigTableEntity jig, ModuleBench source) {
        if (jig.isEmpty()) {
            var owner = owner(level, jig);
            if (owner != null) {
                var status = waiting(owner);
                if (status != null) return source.waiting(status, raw(owner.shortage()));
            }
            if (jig.paired() && jig.phase() == JigTableEntity.Phase.PARTS) {
                var bed = LocatorTableEntity.aheadOf(level, jig);
                if (bed != null)
                    return bed.product() == jig.product() ? locating(level, bed, source) : source;
            }
        }
        int slot = jig.issue();
        return jig.phase() == JigTableEntity.Phase.PARTS && slot >= 0 && jig.height(slot) == 0
                ? source.waiting(Stop.MATERIAL, raw(jig.print(slot))) : source;
    }

    private static ModuleBench locating(ServerLevel level, LocatorTableEntity bed, ModuleBench source) {
        return switch (bed.phase()) {
            case POWER -> source.waiting(Stop.POWER, 0);
            case PAUSE -> source.waiting(Stop.PAUSED, 0);
            case HOLD, OUTLET -> source.waiting(Stop.OUTPUT, 0);
            case CLAMP, SLIDE -> source.waiting(Stop.PREPARING, 0);
            case PARTS -> {
                var head = bed.engaged(level);
                if (head != null) yield switch (head.phase(level.getGameTime())) {
                    case FULL -> source.waiting(Stop.OUTPUT, 0);
                    case POWER -> source.waiting(Stop.POWER, 0);
                    case WORK, SENT -> source.waiting(Stop.PREPARING, 0);
                    case SHORT -> source.waiting(Stop.MATERIAL, raw(head.part()));
                    case WAIT -> source;
                };
                int slot = bed.issue();
                yield slot >= 0 && bed.height(slot) == 0
                        ? source.waiting(Stop.MATERIAL, raw(bed.print(slot))) : source;
            }
            default -> source;
        };
    }

    private static int raw(Item sample) {
        return sample == Items.AIR ? 0 : Math.max(0, Item.getId(sample));
    }
}
