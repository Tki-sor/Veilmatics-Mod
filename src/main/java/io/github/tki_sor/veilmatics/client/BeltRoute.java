package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

final class BeltRoute {
    private BeltRoute() {}

    record Result(List<BlockPos> cells, boolean overflow, boolean valid) {}

    // One belt per horizontal step. Keep bends level and put ramps near the high end
    // of each span so that as much of the run as possible can rest on the floor.
    static Result trace(List<BlockPos> anchors, List<Boolean> axes, boolean xFirst) {
        if (anchors.isEmpty()) return new Result(List.of(), false, true);
        var cells = new ArrayList<BlockPos>();
        var ends = new ArrayList<Integer>();
        cells.add(anchors.getFirst().immutable());
        for (int i = 1; i < anchors.size(); i++) {
            var end = anchors.get(i);
            var pos = cells.getLast();
            boolean alongX = i <= axes.size() ? axes.get(i - 1) : xFirst;
            while (pos.getX() != end.getX() || pos.getZ() != end.getZ()) {
                if (cells.size() == BuildRoute.MAX_CELLS) return new Result(List.copyOf(cells), true, false);
                if (alongX ? pos.getX() != end.getX() : pos.getZ() == end.getZ()) {
                    pos = pos.offset(Integer.compare(end.getX(), pos.getX()), 0, 0);
                } else {
                    pos = pos.offset(0, 0, Integer.compare(end.getZ(), pos.getZ()));
                }
                cells.add(pos);
            }
            ends.add(cells.size() - 1);
        }

        boolean valid = true;
        int start = 0;
        for (int i = 0; i < ends.size(); i++) {
            int end = ends.get(i);
            int y = anchors.get(i + 1).getY();
            int low = anchors.get(i).getY();
            int step = y > low ? -1 : 1;
            int height = Math.max(low, y);
            for (int j = step < 0 ? end : start; j != (step < 0 ? start : end); j += step) {
                int lower = j + step;
                boolean straight = lower == 0 || lower == cells.size() - 1
                        || output(cells, lower - 1) == output(cells, lower);
                if (height > Math.min(low, y) && straight) height--;
                cells.set(lower, cells.get(lower).atY(height));
            }
            if (height != Math.min(low, y)) valid = false;
            cells.set(end, anchors.get(i + 1).immutable());
            start = end;
        }
        var occupied = new HashSet<BlockPos>();
        for (int i = 0; i < cells.size(); i++) {
            var pos = cells.get(i);
            if (!occupied.add(pos)) valid = false;
            boolean down = i > 0 && cells.get(i - 1).getY() > pos.getY();
            boolean up = i + 1 < cells.size() && cells.get(i + 1).getY() > pos.getY();
            if (down && up || (down || up) && !occupied.add(pos.above())) valid = false;
        }
        return new Result(List.copyOf(cells), false, valid);
    }

    static Slope slope(List<BlockPos> path, int index) {
        int y = path.get(index).getY();
        if (index > 0 && path.get(index - 1).getY() > y) return Slope.DOWN;
        if (index + 1 < path.size() && path.get(index + 1).getY() > y) return Slope.UP;
        return Slope.FLAT;
    }

    static Direction output(List<BlockPos> path, int index) {
        int start = Math.min(index, path.size() - 2);
        var a = path.get(start);
        var b = path.get(start + 1);
        if (a.getX() != b.getX()) return b.getX() > a.getX() ? Direction.EAST : Direction.WEST;
        return b.getZ() > a.getZ() ? Direction.SOUTH : Direction.NORTH;
    }
}
