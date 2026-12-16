package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.SaddleTrial;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;

/// A tracked iris in the real cache, but no engine world. The independent oracle
/// floods separately from each head, then keeps the highest reachable surface.
final class StandingColumnTest implements ToIntFunction<BlockPos> {
    private static final Direction[] FACES = Direction.values();
    private static final Direction X = Direction.EAST;
    private final Map<BlockPos, Integer> map = new HashMap<>(), stock = new HashMap<>();
    private int reads, checks;
    private long time;

    static void run() {
        var t = new StandingColumnTest();
        try {
            t.saddle();
            t.riser();
            t.overlength();
            t.cyclic();
            t.streamed();
            t.wide();
            System.out.println("Reserve: " + t.checks
                    + " independent wet maps; 2,048 cached spans and 119 level changes without topology reads");
        } finally {
            StandingColumn.clear();
        }
    }

    @Override public int applyAsInt(BlockPos pos) {
        reads++;
        return map.getOrDefault(pos, 0);
    }

    private void reset() {
        StandingColumn.clear();
        map.clear();
        stock.clear();
    }

    private void root(BlockPos tank, int mb) {
        map.put(tank, StandingColumn.RESERVE);
        stock.put(tank, mb);
        StandingColumn.set(tank, X.ordinal(), mb);
    }

    private void link(BlockPos p, Direction side) {
        map.merge(p, 1 << side.ordinal(), (a,b) -> a | b);
        map.merge(p.relative(side), 1 << side.getOpposite().ordinal(), (a,b) -> a | b);
    }

    private void line(BlockPos tank, int length) {
        for (int x = 0; x < length; x++) link(tank.east(x), X);
        root(tank, 16_000);
    }

    private void saddle() {
        for (var over : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            reset();
            var under = over.getClockWise();
            var from = over.getOpposite();
            var p = new BlockPos(15, -30, -16);
            var overWest = p.relative(from, 2);
            var overEast = p.relative(over, 2);
            var bottom = p.relative(under, 2);
            var arch = new SaddleGlass(p);
            int top = 1 << over.ordinal() | 1 << from.ordinal();
            map.put(p, top << 6);
            for (var face : Direction.Plane.HORIZONTAL) {
                link(p, face);
                link(p.relative(face), face);
            }
            map.put(overWest, StandingColumn.RESERVE);
            map.put(overEast, StandingColumn.RESERVE);
            map.put(bottom, StandingColumn.RESERVE);
            for (int n : new int[]{0, 6_064, 6_065, 11_500, 12_784, 12_785, 16_000}) {
                StandingColumn.set(overWest, over.ordinal(), n);
                StandingColumn.set(bottom, under.getOpposite().ordinal(), n);
                StandingColumn.sample(++time, this);
                var trial = SaddleTrial.View.WATER_OVER.settle(n);
                expect((StandingColumn.at(arch) != null) == trial.inlet());
                expect((StandingColumn.at(p.relative(over)) != null) == trial.through());
                expect((StandingColumn.at(p.relative(under.getOpposite())) != null) ==
                        SaddleTrial.View.WATER_UNDER.settle(n).through());
            }
            StandingColumn.set(bottom, under.getOpposite().ordinal(), 0);
            StandingColumn.set(overWest, over.ordinal(), 12_000);
            StandingColumn.sample(++time, this);
            var lip = StandingColumn.at(arch);
            expect(lip != null && !lip.carried() && lip.rising() > 0 && lip.falling() == -1);
            expect(StandingColumn.at(p) == null && StandingColumn.at(p.relative(over)) == null);

            StandingColumn.set(bottom, under.getOpposite().ordinal(), 20_000);
            StandingColumn.set(overEast, from.ordinal(), 10_000);
            StandingColumn.sample(++time, this);
            var high = StandingColumn.at(arch);
            expect(high != null && !high.carried() && high.falling() > 0 && high.rising() > high.falling());
            expect(StandingColumn.at(p).full() && StandingColumn.at(p.relative(under.getOpposite())).full());

            // A one-millibucket increase above the lip now primes the other leg.
            StandingColumn.set(overEast, from.ordinal(), 0);
            StandingColumn.set(overWest, over.ordinal(), 12_784);
            StandingColumn.sample(++time, this);
            expect(!StandingColumn.at(arch).carried() && StandingColumn.at(p.relative(over)) == null);
            StandingColumn.set(overWest, over.ordinal(), 12_785);
            StandingColumn.sample(++time, this);
            expect(StandingColumn.at(arch).carried() && !StandingColumn.at(arch).full());
            expect(StandingColumn.at(p.relative(over)).surface() == StandingColumn.at(arch).surface());
            StandingColumn.set(overWest, over.ordinal(), 0);
            StandingColumn.sample(++time, this);
            expect(StandingColumn.at(arch) == null && StandingColumn.at(p).full());

            // Swap upper and lower rails without touching any connection bit.
            map.put(p, (map.get(p) & 63) | (60 ^ top) << 6);
            StandingColumn.changed(p);
            StandingColumn.sample(++time, this);
            expect(StandingColumn.at(p) == null && StandingColumn.at(arch).full());
        }
    }

    private void riser() {
        reset();
        var base = new BlockPos(14, -31, 9);
        line(base, 3);
        var elbow = base.east(3);
        link(elbow, Direction.UP);
        link(elbow.above(), X);
        link(elbow.above().east(), Direction.DOWN);
        link(elbow.above(), Direction.NORTH);
        var upper = elbow.above().north().west();
        link(upper, X);
        root(upper, 1);
        expect(check() == 3); // The lower-side pressure cannot crest the inverted U.
        for (int v = 1; v <= 16_000; v += 17) {
            root(upper, v);
            root(base, 16_001 - v);
            check();
        }
        root(base, 0);
        root(upper, 16_000);
        expect(check() == 7);
        var p = elbow.above().north();
        int before = reads;
        StandingColumn.changed(base.north(50));
        StandingColumn.changed(ChunkPos.containing(base.south(80)));
        check();
        expect(reads == before);
        int saved = map.remove(p);
        StandingColumn.changed(ChunkPos.containing(p));
        expect(check() == 0);
        map.put(p, saved);
        StandingColumn.changed(p);
        expect(check() == 7);
        map.remove(p);
        time += 120;
        expect(check() == 0); // foreign terrain edit
        map.put(p, saved);
        time -= 128;
        expect(check() == 7); // clock reset
        root(upper, 0);
        expect(check() == 0);
    }

    private void overlength() {
        reset();
        var origin = BlockPos.ZERO;
        line(origin, 64);
        expect(check() == 64);
        link(origin.east(64), X);
        StandingColumn.changed(origin.east(64));
        expect(StandingColumn.sample(++time, this).isEmpty());
        map.remove(origin.east(32));
        StandingColumn.changed(origin.east(32));
        expect(check() == 31);
        // Keep an unloaded or one-way neighbour out, even if the first end points at it.
        map.put(origin.east(32), 1 << X.ordinal());
        StandingColumn.changed(origin.east(32));
        expect(check() == 31);
    }

    private void cyclic() {
        var rng = new Random(0x4B25);
        for (int scenario = 0; scenario < 120; scenario++) {
            reset();
            var corner = new BlockPos(-18, (scenario % 4) * 13 + 4, 15);
            for (int x=0; x<4; x++) for (int y=0; y<3; y++) for (int z=0; z<4; z++) {
                var p = corner.offset(x,y,z);
                if (x<3 && rng.nextInt(5)>0) link(p,X);
                if (z<3 && rng.nextBoolean()) link(p,Direction.SOUTH);
                if (y<2 && rng.nextBoolean()) link(p,Direction.UP);
            }
            for (int y=0; y<3; y++) link(corner.offset(-1,y,y),X);
            for (int i=0; i<40; i++) {
                for (int y=0; y<3; y++) root(corner.offset(-1,y,y),rng.nextInt(16_001));
                check();
            }
        }
    }

    private void streamed() {
        reset();
        var tank = new BlockPos(-1, 35, -9);
        var chunk = ChunkPos.containing(tank);
        line(tank, 8);
        line(tank.south(18), 8);
        expect(check() == 16);
        StandingColumn.unloaded(chunk);
        stock.remove(tank);
        expect(check() == 8);
        StandingColumn.changed(chunk);
        expect(check() == 8); // new tank block, no discharge data yet
        root(tank, 16_000);
        expect(check() == 16);
        int edge = map.remove(tank.east());
        StandingColumn.unloaded(ChunkPos.containing(tank.east()));
        expect(check() == 8);
        map.put(tank.east(), edge);
        StandingColumn.changed(ChunkPos.containing(tank.east()));
        expect(check() == 16);
    }

    private void wide() {
        reset();
        for (int z = 0; z < 32; z++) line(new BlockPos(0, -40, z*3), 64);
        expect(check() == 2_048);
        int before = reads;
        for (int step=1; step<120; step++) {
            root(new BlockPos(0,-40,step%32*3),7_000+(step%16)*125);
            expect(check() == 2_048);
        }
        expect(reads == before);
    }

    private int check() {
        var actual = StandingColumn.sample(++time, this);
        Map<BlockPos, Float> expected = new HashMap<>();
        for (var s : stock.entrySet()) {
            var tank = s.getKey();
            if (s.getValue() <= 0 || map.getOrDefault(tank,0) != StandingColumn.RESERVE) continue;
            double top = tank.getY() + ReserveGlass.surface(s.getValue());
            var pending = new ArrayDeque<BlockPos>();
            var seen = new java.util.HashSet<BlockPos>();
            pending.add(tank);
            while (!pending.isEmpty()) {
                var pos = pending.remove();
                if (!seen.add(pos)) continue;
                int ports = map.getOrDefault(pos, 0);
                for (var side : FACES) {
                    if (pos.equals(tank) ? side != X : (ports & 1<<side.ordinal()) == 0) continue;
                    var next = pos.relative(side);
                    int back = map.getOrDefault(next,0);
                    if (back <= 0 || (back & 1<<side.getOpposite().ordinal()) == 0) continue;
                    double lip = side.getStepY() != 0 ? Math.max(pos.getY(),next.getY())
                            : next.getY()+.5-ReserveGlass.RADIUS;
                    if (top <= lip) continue;
                    var h = (float)Math.min(.5,top-next.getY()-.5);
                    expected.merge(next,h, Math::max);
                    if (top > next.getY()+.5-ReserveGlass.RADIUS) pending.add(next);
                }
            }
        }
        expect(actual.size() == expected.size());
        for (var cell : actual) {
            expect(cell.ports() == map.get(cell.pos()));
            expect(expected.get(cell.pos()) == cell.surface());
        }
        checks++;
        return actual.size();
    }

    private void expect(boolean test) {
        if (!test) throw new AssertionError("wet map " + checks + ", tick " + time + ", reads " + reads);
    }
}
