package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.FEED;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Installed power that depends on *other* blocks in a captured module.
/// No stock, redstone, outside neighbours or departing packets are copied.
final class ModuleLoad {
    private final Map<BlockPos, Part> at = new HashMap<>();

    private ModuleLoad(List<Part> parts) {
        for (var part : parts) at.put(part.offset(), part);
    }

    private @Nullable BlockState state(BlockPos p) {
        var part = at.get(p);
        return part == null ? null : part.shape();
    }

    static int extraWatts(List<Part> parts) {
        if (parts.stream().noneMatch(p -> p.shape().getBlock() instanceof PreassemblyHeadBlock)) return 0;
        var grid = new ModuleLoad(parts);
        int total = 0;
        for (var part : parts) if (part.shape().getBlock() instanceof AssemblyGantryBlock)
            total += grid.auxiliary(part);
        return total;
    }

    /// The locator's normal clamp and its overhead presses share an
    /// alternating feed. The first press replaces, not adds to, its kW.
    /// The finishing die can still work on the preceding kit in parallel.
    private int auxiliary(Part bridge) {
        var origin = bridge.offset().below();
        var bed = at.get(origin);
        if (bed == null || bed.ports() == null || !AssemblyGantryBlock.fits(bridge.shape(), bed.shape())) return 0;
        var out = bed.ports().side(PRODUCT);
        var die = at.get(origin.relative(out));
        if (die == null || !(die.shape().getBlock() instanceof JigTableBlock)
                || die.ports() == null || die.ports().side(FEED) != out.getOpposite()) return 0;
        var rail = KitTrussBlock.SHAPE.plan(bridge.offset(), this::state);
        if (!rail.active()) return 0;
        int width = 0;
        for (var part : rail.parts()) {
            if (!(at.get(part).shape().getBlock() instanceof PreassemblyHeadBlock)) continue;
            var target = part.below();
            var bin = state(target);
            if (bin == null || !(WorksCrateBlock.accepts(bin) || bin.getBlock() instanceof PalletRackBlock)
                    || !PreassemblyHeadEntity.reachable(origin, target, bed.ports())) continue;
            if (++width == PreassemblyHeadEntity.LANES) break;
        }
        return (int) Electrical.watts(Math.max(width - 1, 0) * JigTableEntity.STEP_J, JigTableEntity.STEP);
    }
}
