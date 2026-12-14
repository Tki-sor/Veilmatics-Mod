package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

final class BeltRoute {
    private BeltRoute() {}

    // BuildRoute removes duplicate positions. A repeated cell cannot encode two outputs.
    static boolean valid(List<BlockPos> points, int cellCount) {
        long count = points.isEmpty() ? 0 : 1;
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            if (a.getY() != b.getY()) return false;
            count += Math.abs((long) a.getX() - b.getX()) + Math.abs((long) a.getZ() - b.getZ());
        }
        return count == cellCount;
    }

    static Direction output(List<BlockPos> path, int index) {
        int start = Math.min(index, path.size() - 2);
        var a = path.get(start);
        var b = path.get(start + 1);
        if (a.getX() != b.getX()) return b.getX() > a.getX() ? Direction.EAST : Direction.WEST;
        return b.getZ() > a.getZ() ? Direction.SOUTH : Direction.NORTH;
    }
}
