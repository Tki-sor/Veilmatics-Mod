package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.PreassemblyHeadEntity.Phase;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Diagnostic view of a single preassembly stroke, shared by the operator,
/// the planner and the inspection lens. Never read the stores or run the
/// recipe search just to draw the bridge.
public record ToolStroke(Phase phase, Item part, Item other, int running, int assigned, int draw, int charged) {
    private static final String KEY = "status.veilmatics.preassembly.";

    static @Nullable ToolStroke read(Level level, long now, List<BlockPos> parts, int selection) {
        Phase phase = Phase.WAIT;
        Item first = Items.AIR, second = Items.AIR;
        int running = 0, assigned = 0, draw = 0, charge = 0;
        while (selection != 0) {
            int index = Integer.numberOfTrailingZeros(selection);
            if (index >= parts.size()) return null;
            selection &= selection - 1;
            var pos = parts.get(index);
            // PlantShape has already checked every touched chunk. The
            // server also rejects a newly inhibited or detached head.
            if (level instanceof ServerLevel server && !KitReach.live(server, pos.below())) continue;
            if (!(level.getBlockEntity(pos) instanceof PreassemblyHeadEntity head) || head.isRemoved()) continue;
            var state = head.phase(now);
            if (state == Phase.WAIT) continue;
            ++assigned;
            charge += head.charge();
            if (state == Phase.SENT || state == Phase.WORK) {
                if (running++ == 0) first = head.part();
                else if (head.part() != first) second = head.part();
                boolean live = state == Phase.WORK && level.isClientSide();
                if (AssemblyClock.indicated(now - head.last(), live)) draw += head.draw();
                if (phase != Phase.WORK) phase = state;
            } else if (running == 0) {
                phase = state;
                first = head.part();
            }
        }
        return assigned == 0 ? null : new ToolStroke(phase, first, second, running, assigned, draw, charge);
    }

    public Component status() {
        if (running > 0 && running < assigned)
            return Component.translatable(KEY + "limited", running, assigned);
        var name = part.getDefaultInstance().getHoverName();
        if (running > 1) {
            if (running == 2 && other != Items.AIR) return Component.translatable(
                    KEY + (phase == Phase.SENT ? "pair_ready" : "pair"), name, other.getDefaultInstance().getHoverName());
            return Component.translatable(KEY + (phase == Phase.SENT ? "lots_ready" : "lots"), running);
        }
        return Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT), name);
    }
}
