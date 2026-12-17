package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// A paper order is a ceiling, not permission to manufacture spares for
/// tomorrow's project. Ordinary orders never consult the research ledger.
public enum StudyFeed {
    OPEN, SWITCHED, PAUSED, COVERED, LINE, FULL, SETTLED;

    public Component label() {
        return Component.translatable("status.veilmatics.study_feed." + name().toLowerCase(Locale.ROOT));
    }

    static StudyFeed read(int code) {
        if (code == 0) return OPEN;
        var values = values();
        return code > 0 && code < values.length ? values[code] : OPEN;
    }

    static StudyFeed demand(ServerLevel level, String project, Item part) {
        if (ResearchLedger.has(level, project)) return SETTLED;
        var book = ResearchLedger.get(level);
        if (book.tech() == null || !project.equals(book.tech().id())) return SWITCHED;
        int remaining = book.requested(part);
        if (remaining == 0) return SETTLED;
        if (book.paused()) return PAUSED;
        return book.dispatch.covered(part, remaining) ? COVERED : OPEN;
    }

    /// Read the actual work route immediately before a paid stroke, and
    /// again before releasing a piece from a previous stroke. Only a single
    /// unbranched path may promise its last sample to a particular tray.
    record Quote(StudyFeed status, @Nullable SampleIntake endpoint) {}
    private final Quote hold = new Quote(this, null);

    static Quote quote(ServerLevel level, BlockPos pos, Direction flow, String project, Item part) {
        var need = demand(level, project, part);
        if (need != OPEN) return need.hold;
        pos = pos.relative(flow);
        int cargo = 0, same = 0;
        boolean descending = false;
        for (int n = 0; n <= DemandFeederEntity.REACH; n++) {
            if (!TransportBlockEntity.available(level, pos)) return LINE.hold;
            var node = TransportBlockEntity.present(level, pos);
            if (!descending && node instanceof SampleIntake lab) {
                if (!ComparatorOutput.canNotify(level, pos)) return LINE.hold;
                if (level.hasNeighborSignal(pos) || lab.room(level) <= cargo) return FULL.hold;
                // On this belt and in the global reservation ledger are
                // overlapping counts. Enforce each limit, never subtract both.
                if (lab.deficit(level, part) <= same) return same > 0 ? COVERED.hold : FULL.hold;
                return new Quote(OPEN, lab);
            }
            if (n == DemandFeederEntity.REACH || !(node instanceof TransportBlockEntity belt)
                    || belt.isRemoved()) return LINE.hold;
            var state = belt.getBlockState();
            if (!state.is(ContentRegistry.BELT.get()) || !ConveyorGeometry.admits(state, flow, descending, false))
                return LINE.hold;
            if (belt.hasCargo()) {
                cargo++;
                if (belt.plainCargo() == part) same++;
            }
            var slope = ConveyorGeometry.slope(state);
            if (slope != Slope.FLAT && (!TransportBlockEntity.available(level, pos.above())
                    || !level.isEmptyBlock(pos.above()))) return LINE.hold;
            flow = TransportBlock.output(state);
            pos = ConveyorGeometry.outlet(pos, flow, slope);
            if (!TransportBlockEntity.available(level, pos)) return LINE.hold;
            descending = level.isEmptyBlock(pos);
            if (descending) pos = pos.below();
        }
        return LINE.hold;
    }
}
