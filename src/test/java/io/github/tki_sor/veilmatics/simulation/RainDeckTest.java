package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;
import static io.github.tki_sor.veilmatics.simulation.RainSeam.*;

import java.util.Random;

public final class RainDeckTest {
    public static void main(String[] args) {
        var deck = new RainDeck();
        for (int i = 0; i < AREA; ++i) {
            require(index(x(i),z(i)) == i);
            deck.aim(i, -Integer.signum(x(i)), x(i) == 0 ? -Integer.signum(z(i)) : 0);
        }
        int full = (1 << AREA) - 1;
        require(deck.connected() == full);
        require(deck.runoff(full,false,5000).amount() == 500);
        require(deck.runoff(full,true,5000).amount() == 1000);
        var test = deck.runoff(1 << index(-2,-2),false,7);
        require(test.amount() == 7 && Integer.bitCount(test.washed()) == 1 && Integer.bitCount(test.pouring()) == 5);
        for (int cell = 0; cell < AREA; cell++) {
            int branches = deck.inlets(cell, full);
            if (cell == CENTER || Math.abs(x(cell)) == 2) require(branches == 0);
            else if (x(cell) != 0) require(branches == 4);
            else require(branches == (Math.abs(z(cell)) == 1 ? 7 : 3));
        }
        var feeder = new Tile(0, 2, 0);
        require(between(feeder, 0, VOID).cut() == Cut.STOP);
        require(between(feeder, 0, new Tile(2, 2, 7)).cut() == Cut.STOP);
        require(between(feeder, 0, new Tile(1, 1, 1)).cut() == Cut.OUTLET);
        require(between(feeder, 0, new Tile(1, 1, 2)).cut() == Cut.POURING);
        require(between(feeder, 0, new Tile(1, 1, 2)).size() == Size.SPUR);
        require(between(feeder, 0, new Tile(0, 1, 4)).size() == Size.RUN);
        require(between(feeder, 0, WET).size() == Size.MAIN);
        require(between(feeder, 0, DRY).cut() == Cut.OUTLET);
        require(!between(new Tile(0, 0, 7), 0, WET).cut().wet());
        int[] faces = new int[AREA];
        var tiles = new Tile[AREA];
        int checks = 0;
        var r = new Random(0x2a25);
        int[] dx = {0,1,0,-1,0}, dz = {-1,0,1,0,0}, neighbours = new int[AREA];
        for (int n = 0; n < 40000; n++) {
            int eligible = r.nextInt() & full, room = r.nextInt(1040);
            boolean storm = r.nextBoolean();
            for (int i = 0; i < AREA; i++) {
                int d = r.nextInt(5);
                faces[i] = d;
                deck.aim(i,dx[d],dz[d]);
                neighbours[i] = d == 4 ? -1 : index(x(i)+dx[d],z(i)+dz[d]);
            }
            int valid = 0;
            for (int i = 0; i < AREA; i++) {
                int cur = i, budget = AREA;
                while (cur >= 0 && cur != CENTER && budget-- > 0) cur = neighbours[cur];
                if (cur == CENTER) valid |= 1 << i;
            }
            var report = deck.runoff(eligible,storm,room);
            int expected = Math.min(room, Integer.bitCount(eligible & valid) * drops(storm));
            require(deck.connected() == valid && report.amount() == expected);
            require((report.washed() & ~(eligible & valid)) == 0);
            require(Integer.bitCount(report.washed()) == Math.ceilDiv(expected, drops(storm)));
            int touched = 0;
            for (int i = 0; i < AREA; i++) if ((report.washed() & 1 << i) != 0) {
                int cur = i;
                do {
                    touched |= 1 << cur;
                    if (cur == CENTER) break;
                    cur = neighbours[cur];
                } while (cur >= 0);
            }
            require(touched == report.pouring());
            for (int i = 0; i < AREA; i++) {
                int layer = (report.washed() & 1 << i) != 0 ? 2 : (touched & 1 << i) != 0 ? 1 : 0;
                tiles[i] = i == CENTER ? (expected > 0 ? WET : DRY)
                        : new Tile(faces[i] & 3, layer, deck.inlets(i, touched));
            }
            // For every view of both sides of each shared edge, both halves
            // must have exactly the same width and agree on the directed film.
            for (int i = 0; i < AREA; i++) for (int side = 0; side < 4; side++) {
                int j = index(x(i) + dx[side], z(i) + dz[side]);
                var edge = between(tiles[i], side, j < 0 ? VOID : tiles[j]);
                if (j < 0) {
                    require(!edge.cut().wet());
                    continue;
                }
                var reverse = between(tiles[j], side ^ 2, tiles[i]);
                require(edge.size() == reverse.size());
                require(edge.cut().wet() == reverse.cut().wet());
                boolean delivered = i != CENTER && neighbours[i] == j && (touched & 1 << i) != 0;
                require((edge.cut() == Cut.POURING) == delivered);
                require((reverse.cut() == Cut.RECEIVING) == delivered);
            }
            for (int i = 0; i < AREA; i++) {
                int limbs = 0;
                if (i != CENTER) for (int j = 0; j < AREA; j++)
                    if (j != CENTER && neighbours[j] == i && (touched & 1 << j) != 0) limbs++;
                require(Integer.bitCount(deck.inlets(i, touched)) == limbs);
            }
            checks++;
        }
        System.out.println(checks + " directed roofs: rain, cover, clipping, disconnected runs and loops");
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("Catchment topology");
    }
}
