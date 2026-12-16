package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.GlassDose;
import io.github.tki_sor.veilmatics.simulation.GlassMotion;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/// Remove and reconnect transfer arms in the same tick without a render or a
/// visibility sample. The state being exercised is the client's actual cache.
final class GlassDisconnectTest {
    private static final int NORTH = 1 << Direction.NORTH.ordinal();
    private static final int EAST = 1 << Direction.EAST.ordinal();
    private static final int WEST = 1 << Direction.WEST.ordinal();
    private static final int SOUTH = 1 << Direction.SOUTH.ordinal();

    private GlassDisconnectTest() {}

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Unexpected disconnected branch");
    }

    private static void add(LinkedHashMap<BlockPos,SightGlass.Stroke> active, int x, int z,
                            int source, int outlets, boolean reverse) {
        var motion = new GlassMotion();
        motion.accept(101, outlets | (reverse ? 128 : 0),
                GlassDose.flow(Integer.numberOfTrailingZeros(source), 1, 5));
        var p = new BlockPos(x, 0, z);
        active.put(p, new SightGlass.Stroke(p, new AABB(p), false, motion));
    }

    private static int arms(LinkedHashMap<BlockPos, SightGlass.Stroke> active, BlockPos p) {
        var entry = active.get(p);
        if (entry == null) return 0;
        var snap = new GlassMotion.Snapshot();
        entry.motion().sample(108, 0, 63, snap);
        return snap.arms();
    }

    static void run() {
        var active = new LinkedHashMap<BlockPos, SightGlass.Stroke>(128, .75f, true);
        for (boolean reverse : new boolean[]{false,true}) for (boolean expired : new boolean[]{false,true}) {
            active.clear();
            for (int i = 1; i < 26; i++) {
                add(active,-i,0,WEST,EAST,reverse);
                add(active,0,i,NORTH,SOUTH,reverse);
                add(active,0,-i,SOUTH,NORTH,reverse);
            }
            add(active,0,0,WEST,NORTH | SOUTH,reverse);
            var cut = new BlockPos(0,0,-14);
            if (expired) active.remove(cut);
            SightGlass.disconnect(active, cut, NORTH | SOUTH, 108);
            require(active.size() == 51 && arms(active, BlockPos.ZERO) == (WEST | SOUTH));
            require(arms(active,new BlockPos(0,0,-1)) == 0);
            require(arms(active,new BlockPos(0,0,-25)) == 0);
            require(arms(active,new BlockPos(-25,0,0)) == (WEST | EAST));
            require(arms(active,new BlockPos(0,0,25)) == (NORTH | SOUTH));
            SightGlass.disconnect(active,new BlockPos(-4,0,0),WEST,108);
            require(active.isEmpty());
        }
        for (int i = 0; i < 2_048; i++) add(active, i, 0, WEST, EAST, false);
        SightGlass.disconnect(active,new BlockPos(1,0,0),WEST,108);
        require(active.isEmpty()); // iterative even at full capacity
        System.out.println("Hidden-branch cut: both polarities, retained tee, evicted marker and 2048-block chain");
    }
}
