package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.FactorySpace.Rect;

/// Sizes are logical GUI units, not pixels. Obstructions deliberately include a
/// wide independent top-centre overlay, the open quest lane and a raised toolbar.
public final class FactorySpaceTest {
    private FactorySpaceTest() {}

    public static void main(String[] args) {
        int placements = 0;
        for (int[] frame : new int[][]{{320,180}, {320,240}, {384,216}, {427,240}, {480,270},
                {512,288}, {640,360}, {854,480}, {1280,720}}) {
            int w = frame[0], h = frame[1];
            for (int x : new int[]{0, w/2, w-1}) {
                for (int y : new int[]{0, h/2, h-1}) {
                    for (int roles : new int[]{1, 3, 5, 6}) {
                        for (int desiredWidth : new int[]{50, 180}) {
                            for (int variant = 0; variant < 4; variant++) {
                                boolean plan = (variant & 1) != 0, jade = (variant & 2) != 0;
                                var s = obstacles(w, h, plan, jade);
                                var legend = s.legend(x, y, desiredWidth, roles);
                                if (legend == null) throw new AssertionError(
                                        w + "x" + h + " anchor " + x + "," + y + " roles " + roles
                                                + " width " + desiredWidth + " variant " + variant);
                                check(s.free(legend.rect()));
                                for (int index = 0; index < roles; index++) {
                                    check(legend.at(legend.x(index), legend.y(index)) == index);
                                    check(legend.at(legend.x(index) + legend.columnWidth() - .01,
                                            legend.y(index) + legend.rowHeight() - .01) == index);
                                }
                                var r = legend.rect();
                                check(legend.at(r.right(), r.y()) == -1);
                                check(legend.at(r.x(), r.bottom()) == -1);
                                check(legend.at(r.x() - .01, r.y()) == -1);
                                check(legend.at(r.x(), r.y() - .01) == -1);
                                s.reserve(r);
                                check(!s.visible(r.x(), r.y()) && !s.free(r));
                                // Nearby operating and fault labels may be culled, never stacked.
                                for (int n = 0; n < 4; n++) {
                                    var label = s.place(x, y, 50 + n * 19, 14, 8);
                                    if (label == null) break;
                                    check(s.free(label));
                                    s.reserve(label);
                                }
                                placements++;
                            }
                        }
                    }
                }
            }
        }
        var lane = new FactorySpace(320,180);
        lane.reserve(8,8,14,18);
        check(lane.clear(5,5,8,8));
        check(lane.clear(22,18,24,21));
        check(!lane.clear(6,6,9,9));
        check(!lane.clear(19,15,28,25));
        check(!lane.clear(19,24,23,29));
        check(!lane.clear(-1,4,6,6));
        check(!lane.clear(7,7,7,7));
        var covered = new FactorySpace(320, 180);
        covered.reserve(new Rect(0, 0, 320, 180));
        check(covered.legend(160, 20, 42, 2) == null);
        check(!covered.visible(0, 0));
        check(covered.place(9200, -5, 0, 0, 4) == null);
        check(covered.legend(2, 1, 88, 0) == null);
        System.out.println("Factory HUD: " + placements + " placements and hit regions verified");
    }

    private static FactorySpace obstacles(int w, int h, boolean plan, boolean jade) {
        var s = new FactorySpace(w,h);
        int band = 61;
        s.reserve(0,h-23,w,23);
        s.reserve(w/2-112,h-band,224,band);
        if (plan) s.reserve(w/2-91,h-29-band,182,24);
        s.reserve(4,4,24,24);
        s.reserve(w-28,4,24,24);
        s.reserve(28,7,128,18);
        s.reserve(4,30,140,18);
        int quest = w<490 ? 130 : 176;
        s.reserve(w-quest-5,29,quest,54);
        if (jade) s.reserve(w/2-110,0,220,58);
        return s;
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("Factory HUD placement or hit region");
    }
}
