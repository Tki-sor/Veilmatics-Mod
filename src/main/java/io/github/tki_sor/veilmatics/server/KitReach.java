package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Only geometry is cached. Stock, locks, redstone and the die are read again
/// for each stroke. A shorter path wins; ties follow the six fixed directions.
record KitReach(PlantShape.View view, Map<BlockPos, Long> paths, List<BlockPos> tools, Map<BlockPos, Long> outlets) {
    private static final String STATUS = "status.veilmatics.kitting_rail.";

    static @Nullable KitReach read(ServerLevel level, BlockPos head, @Nullable KitReach previous) {
        var view = KitTrussBlock.SHAPE.read(level, head);
        if (!view.active() || !head.equals(view.owner())) return null;
        if (previous != null && previous.view == view) return previous;
        var paths = trace(level, head, view);
        var outlets = new LinkedHashMap<BlockPos, Long>();
        paths.entrySet().removeIf(e -> {
            var end = e.getKey().above();
            if (!(level.getBlockState(end).getBlock() instanceof AssemblyOutfeedBlock)) return false;
            outlets.put(end, e.getValue());
            return true;
        });
        var tools = paths.keySet().stream().map(BlockPos::above)
                .filter(p -> level.getBlockState(p).getBlock() instanceof PreassemblyHeadBlock).toList();
        return new KitReach(view, paths, tools, outlets);
    }

    private static Map<BlockPos, Long> trace(ServerLevel level, BlockPos head, PlantShape.View view) {
        var parts = new HashMap<BlockPos, BlockState>();
        for (var p : view.parts()) parts.put(p, level.getBlockState(p));
        var queue = new ArrayDeque<BlockPos>();
        var route = new HashMap<BlockPos, Long>();
        var stores = new LinkedHashMap<BlockPos, Long>();
        route.put(head, 0L);
        queue.add(head);
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            var state = level.getBlockState(p);
            long path = route.get(p);
            if (KitTrussBlock.docks(state)) stores.put(p.below(), path);
            for (var side : KitTrussBlock.SIDES) {
                var next = p.relative(side);
                var block = parts.get(next);
                if (block == null || !KitTrussBlock.join(state, side, block)) continue;
                parts.remove(next);
                route.put(next, path << 3 | side.get3DDataValue() + 1L);
                queue.addLast(next);
            }
        }
        return stores;
    }

    static boolean live(ServerLevel level, BlockPos store) {
        var grip = store.above();
        var part = PowerCableBlock.loaded(level, grip);
        return part != null && KitTrussBlock.pickup(part) && level.isAreaLoaded(grip, 1)
                && !level.hasNeighborSignal(grip);
    }

    static Component describe(ServerLevel level, PlantShape.View view) {
        var owner = view.owner();
        if (!view.active() || owner == null)
            return Component.translatable(STATUS + view.status().name().toLowerCase(Locale.ROOT));
        int online = 0, outlets = 0, span = 0;
        for (var entry : trace(level, owner, view).entrySet()) {
            var store = entry.getKey();
            if (level.getBlockState(store.above()).getBlock() instanceof AssemblyOutfeedBlock) {
                if (FreightBay.find(level,store) != null) {
                    ++outlets;
                    span = Math.max(span, length(entry.getValue()));
                }
                continue;
            }
            if (!live(level, store) || !PickSheet.stockroom(level, store)) continue;
            ++online;
            span = Math.max(span, length(entry.getValue()));
        }
        if (outlets > 0) return Component.translatable(STATUS + "freight", online, outlets, span);
        if (online == 0) return Component.translatable(STATUS + "jaw");
        return Component.translatable(STATUS + "ready", online, span, view.parts().size());
    }

    static int length(long path) { return (66 - Long.numberOfLeadingZeros(path)) / 3; }
}
