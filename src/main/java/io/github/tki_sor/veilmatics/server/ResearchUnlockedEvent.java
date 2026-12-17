package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.research.Technology;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

/// Fired once per newly completed project, after the shared grant is visible.
/// Loading old factory records does not replay the unlock.
public final class ResearchUnlockedEvent extends Event {
    private final ServerLevel level;
    private final Technology technology;

    ResearchUnlockedEvent(ServerLevel level, Technology technology) {
        this.level = level;
        this.technology = technology;
    }

    public ServerLevel level() { return level; }
    public Technology technology() { return technology; }
}
