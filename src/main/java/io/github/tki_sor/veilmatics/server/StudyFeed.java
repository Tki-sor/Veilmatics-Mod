package io.github.tki_sor.veilmatics.server;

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
    /// known tray can be promised a sample, even beyond a freight hub.
    record Quote(StudyFeed status, @Nullable SampleIntake endpoint) {}
    private final Quote hold = new Quote(this, null);

    static Quote quote(ServerLevel level, BlockPos pos, Direction flow, String project, Item part) {
        var need = demand(level, project, part);
        if (need != OPEN) return need.hold;
        return intake(level, SupplyLine.follow(level, pos, flow), part);
    }

    static Quote intake(ServerLevel level, SupplyLine line, Item part) {
        if (!line.suppliesSamples()) return LINE.hold;
        var lab = line.recipient(level, part);
        if (lab == null) return FULL.hold;
        if (level.hasNeighborSignal(lab.getBlockPos()) || lab.room(level) <= line.traffic().size()) return FULL.hold;
        // Local traffic and the global ledger can include the same piece.
        // Enforce both limits without deducting any sample twice.
        int same = line.count(part);
        if (lab.deficit(level, part) <= same) return same > 0 ? COVERED.hold : FULL.hold;
        return new Quote(OPEN, lab);
    }
}
