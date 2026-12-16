package io.github.tki_sor.veilmatics.simulation;

/// Checks both extremes: one unit per pickup and all 64 in a single order.
public final class WeighLotTest {
    private static void require(boolean good) {
        if (!good) throw new AssertionError("Counter, belt and pan disagree");
    }

    private static void check(WeighLot.Reading r) {
        require(r.crate() >= 0 && r.belt() >= 0 && r.belt() <= 1 && r.pan() >= 0 && r.pan() <= r.stop());
        require(r.crate() + r.belt() + r.pan() + r.removed() == WeighLot.STACK);
        require(r.signal() >= 0 && r.signal() <= 15);
        require((r.signal() == 15) == r.full());
        require((r.signal() == 0) == (r.pan() == 0));
        require(!r.blocked() || r.belt() == 1 && r.full() && !r.empty());
    }

    private static void checkPunches() {
        for (int stop = 1; stop <= WeighLot.STACK; stop++) {
            for (int removed = 0; removed <= WeighLot.STACK; removed++) {
                for (int carried : new int[]{0, 3, 8, 15}) {
                    if (removed == WeighLot.STACK && carried != 0) continue;
                    var lot = new WeighLot(stop, removed, carried);
                    require(lot.contacts() == Math.min(stop + 1, WeighLot.STACK - removed));
                    double previous = 0;
                    for (int i = 1; i <= lot.contacts(); i++) {
                        double phase = lot.contact(i);
                        require(previous < phase && phase <= 1);
                        var r = lot.at(phase);
                        check(r);
                        require(r.pan() == Math.min(stop, i));
                        require(r.blocked() == (i > stop));
                        require(r.elapsed() + carried == i * 2 * BeltTransfer.STANDARD_TICKS);
                        previous = phase;
                    }
                    require(previous == (lot.spent() ? 0 : 1));
                }
            }
        }
    }

    public static void main(String[] args) {
        checkPunches();
        for (int n = 1; n <= WeighLot.STACK; n++) {
            var initial = new WeighLot(n, 0, 0);
            for (boolean fast : new boolean[]{false, true}) {
                int period = initial.ticks(fast);
                for (int tick = 0; tick <= period; tick++) {
                    var r = initial.at((double)tick / period);
                    check(r);
                    require(r.pan() == Math.min(n, BeltTransfer.delivered(tick, 1, fast)));
                    var clear = initial.take(r).at(r.pan() == 0 ? (double) tick / period : 0);
                    check(clear);
                    require(clear.removed() == r.pan() && clear.belt() == r.belt()
                            && clear.crate() == r.crate());
                    for (int limit : new int[]{1, 4, 16, 64}) {
                        var adjusted = initial.adjust(r, limit);
                        var current = adjusted.at((float)adjusted.preserve(r));
                        check(current);
                        require(current.pan() == r.pan() && current.belt() == r.belt());
                        require(current.stop() == (limit < r.pan() ? n : limit));
                    }
                }
            }
            int takes = 0;
            for (var pile = initial; !pile.spent();) {
                var end = pile.at(1);
                check(end);
                require(end.finished() && end.pan() > 0);
                pile = pile.take(end);
                require(++takes <= WeighLot.STACK);
                var after = pile.at(0);
                check(after);
                require(after.pan() == 0 && after.belt() == end.belt());
            }
            require(takes == Math.ceilDiv(WeighLot.STACK, n));
        }
        var old = WeighLot.FIRST.at(1);
        var raised = WeighLot.FIRST.adjust(old, 5);
        require(raised.at(raised.preserve(old)).pan() == 4);
        require(raised.at(1).pan() == 5);
        var carry = WeighLot.FIRST.take(old);
        require(carry.at(0).belt() == 1 && carry.at(1).pan() == 4);
        System.out.println("WeighLot: 64 rail marks, ordinary and fast transfer, stop/release and in-flight conservation passed");
    }
}
