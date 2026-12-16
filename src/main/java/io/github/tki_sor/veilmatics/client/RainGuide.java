package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.RainCrownBlock;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// A temporary brass straightedge for the roof installer. This is a
/// spout survey, not an animation of water. The actual runoff remains
/// visible below. Native depth testing keeps the markings off the walls.
final class RainGuide {
    private static final int BRASS = 0xffffcb70, RED = 0xffff7157, ASH = 0xff9faeb3;
    private static final int INK = 0xe51a2833;

    private RainGuide() {}

    static boolean draw(BlockPos pos, BlockState state) {
        boolean crown = state.getBlock() instanceof RainCrownBlock;
        if (!(crown || state.getBlock() instanceof RainTroughBlock)) return false;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get()))
            return false;
        var origin = Vec3.atBottomCenterOf(pos).add(0, .59, 0);
        // Frame only the chosen five-by-five bay, not the whole apron.
        corners(origin, .45, .16, BRASS);
        if (crown) {
            corners(origin, RainDeck.REACH + .46, .55, BRASS);
            return true;
        }
        var route = RainTroughBlock.trace(mc.level, pos);
        var tail = origin;
        var end = route.end();
        var here = pos;
        int ink = BRASS;
        Direction previous = null;
        for (int i = 0; i < route.length(); i++) {
            if (end == RainTroughBlock.End.LOOP && route.at().equals(here)) ink = RED;
            var exit = route.step(i);
            int x = exit.getStepX(), z = exit.getStepZ();
            boolean last = i == route.length() - 1;
            boolean stop = last && end != RainTroughBlock.End.CROWN;
            // Leave space for the physical grate. A fault ends before
            // the gap, not floating a metre past the last real spout.
            double span = stop ? .45 : last ? .67 : 1;
            var tip = tail.add(span*x, 0, span*z);
            stroke(tail, tip, ink);
            if (!stop && previous != exit) {
                var point = tail.add(.29*x, 0, .29*z);
                stroke(point, point.add(-.16*x-.115*z, 0, -.16*z+.115*x), ink);
                stroke(point, point.add(-.16*x+.115*z, 0, -.16*z-.115*x), ink);
            }
            previous = exit;
            here = here.relative(exit);
            tail = tip;
        }
        if (end == RainTroughBlock.End.CROWN) {
            corners(Vec3.atBottomCenterOf(route.at()).add(0, .59, 0), .32, .12, BRASS);
        } else {
            int color = end == RainTroughBlock.End.UNSEEN ? ASH : RED;
            stroke(tail.add(-.15, 0, -.15), tail.add(.15, 0, .15), color);
            stroke(tail.add(-.15, 0, .15), tail.add(.15, 0, -.15), color);
        }
        return true;
    }

    private static void corners(Vec3 at, double width, double arm, int color) {
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? 1 : -1, z = (i & 2) == 0 ? 1 : -1;
            var p = at.add(x * width, 0, z * width);
            stroke(p, p.add(-x * arm, 0, 0), color);
            stroke(p, p.add(0, 0, -z * arm), color);
        }
    }

    private static void stroke(Vec3 a, Vec3 b, int color) {
        Gizmos.line(a, b, INK, 5.5f);
        Gizmos.line(a, b, color, 2.7f);
    }
}
