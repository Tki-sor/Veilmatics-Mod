package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/// Name of the public pattern on a starved work station. No item data,
/// quantities, hidden options or upstream inventories cross this boundary.
final class AssemblyTrace {
    private AssemblyTrace() {}

    static int supply(ServerLevel level, BlockPos pos) {
        if (!TransportBlockEntity.available(level, pos)) return 0;
        return switch (TransportBlockEntity.present(level, pos)) {
            case JigTableEntity jig when jig.active(level) && jig.phase() == JigTableEntity.Phase.PARTS -> {
                // A paired finishing table is meant to be empty while its
                // neighbour is clamping a set. Do not advertise the first
                // ingredient of the downstream mould as a shortage.
                var upstream = jig.paired() ? LocatorTableEntity.aheadOf(level, jig) : null;
                if (upstream != null && jig.isEmpty())
                    yield upstream.product() == jig.product() ? awaiting(upstream) : 0;
                yield jig.issue() < 0 || jig.height(jig.issue()) != 0 ? 0 : raw(jig.print(jig.issue()));
            }
            case LocatorTableEntity bed when bed.active(level) -> awaiting(bed);
            case PickerArmEntity arm when arm.active(level) && arm.output() == 0 &&
                    (arm.phase() == PickerArmEntity.Phase.FEED || arm.phase() == PickerArmEntity.Phase.WAIT) ->
                    raw(arm.pattern());
            case null, default -> 0;
        };
    }

    private static int awaiting(LocatorTableEntity bed) {
        int slot = bed.issue();
        return bed.phase() == LocatorTableEntity.Phase.PARTS && slot >= 0 && bed.height(slot) == 0
                ? raw(bed.print(slot)) : 0;
    }

    private static int raw(Item sample) {
        return sample == Items.AIR ? 0 : Math.max(0, Item.getId(sample));
    }
}
