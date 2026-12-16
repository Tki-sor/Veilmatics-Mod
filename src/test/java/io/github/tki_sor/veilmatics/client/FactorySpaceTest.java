package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.FactorySpace.Rect;

import java.util.Random;

/// Sizes are logical GUI units, not pixels. Obstructions deliberately include a
/// wide independent top-centre overlay, the open quest lane and a raised toolbar.
public final class FactorySpaceTest {
    private FactorySpaceTest() {}

    public static void main(String[] args) {
        compareWithPixelScan();
        var wide = FactorySpace.swept(320,240,120.4f,.2f,197.9f,24,65.1f,0,261.1f,95.6f);
        check(wide.equals(new Rect(65,0,197,96)));
        var large = new FactorySpace.Header(320,true,null,wide);
        check(large.guideY(185) == 98 && large.first(true) == 98);
        var low = FactorySpace.swept(320,240,102,205,230,266,0,0,0,0);
        check(low.equals(new Rect(102,205,128,35)));
        var bottom = new FactorySpace.Header(320,true,null,low);
        check(!bottom.narrow() && bottom.first(true) == 53 && bottom.guideY(185) == 30);
        check(FactorySpace.swept(320,240,19,19,19,80,0,0,0,0) == null);
        check(FactorySpace.swept(320,240,340,0,400,32,0,0,0,0) == null);
        check(FactorySpace.swept(320,240,0,0,Float.NaN,10,0,0,0,0) == null);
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
                                var legend = s.legend(x, y, desiredWidth, roles, desiredWidth > 100 ? 42 : 12);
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
                                var detail = s.detail(r.x()+4, r.y()+6, 86, 28, x, y, 18);
                                if (detail != null) {
                                    check(s.free(detail));
                                    check(!detail.touches(x-18, y-18, 37, 37, 1));
                                    s.reserve(detail);
                                }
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
        // On a real 1152x648 window the upper quadrants place the cell under
        // the objective (x=450) or the selected-name rail (x=126). Move only
        // the text. Preserve controls and reserve the shifted text for labels.
        for (int width : new int[]{320, 576, 942}) {
            for (boolean jade : new boolean[]{false, true}) {
                for (boolean planning : new boolean[]{false, true}) {
                    int height = width == 320 ? 240 : 324;
                    int guide = width - (width < 490 ? 135 : 181);
                    int radius = width < 490 ? 26 : 42;
                    for (int x : new int[]{74, width - 69}) {
                        var focus = new FactorySpace.Focus(x, 34, radius, height);
                        var header = new FactorySpace.Header(width, jade, focus);
                        int left = header.first(planning), right = header.guideY(guide);
                        check(!focus.meets(4,left,115,18));
                        check(!focus.meets(guide,right,width-5,18));
                        check(left + 18 < height-90 && right + 18 < height-90);
                        check(header.limit(left,guide) >= 107);
                        check((x > width/2) == header.clearCaption(28,7,128));
                    }
                }
            }
        }
        // A neighbour can sit directly between the cell and its menu. Follow
        // the intended destination through the gap, but keep panning and
        // inspecting adjacent units responsive when the pointer changes course.
        var panel = new FactorySpace.Legend(new Rect(100, 90, 60, 84), 6, 60, 14, 6);
        for (int[] start : new int[][]{{20, 130}, {225, 130}, {130, 20}, {130, 215},
                {20, 20}, {225, 20}, {20, 215}, {225, 215}}) {
            for (int i = 0; i < 6; ++i) {
                var approach = new FactorySpace.Approach();
                int x = start[0], y = start[1], goalX = panel.x(i) + 30, goalY = panel.y(i) + 7;
                check(!approach.heading(null, x, y));
                double midX = x + (goalX - x) * .15, midY = y + (goalY - y) * .15;
                check(approach.heading(panel, midX, midY));
                check(approach.heading(panel, midX, midY));
                check(approach.heading(panel, midX, midY));
                check(!approach.heading(panel, midX, midY));
                check(!approach.heading(panel, x, y));
                check(approach.heading(panel, midX, midY));
                check(!approach.heading(panel, goalX, goalY));
                check(!approach.heading(panel, x, y));
            }
        }
        var aim = new FactorySpace.Approach();
        check(!aim.heading(panel, 22, 130));
        check(!aim.heading(panel, 23, 160));
        check(!aim.heading(panel, 23, 161));
        check(aim.heading(panel, 35, 161));
        check(!aim.heading(null, 45, 161));
        check(!aim.heading(panel, 45, 161));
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

    /// An independent, deliberately slow oracle. It includes narrow gaps where
    /// opposite obstacles squeeze the same row and zero-clearance, odd-sized text.
    private static void compareWithPixelScan() {
        var random = new Random(20261215);
        for (int trial = 0; trial < 2048; trial++) {
            int width = random.nextInt(18, 68), height = random.nextInt(18, 50);
            var space = new FactorySpace(width, height);
            int blocks = random.nextInt(9);
            for (int i = 0; i < blocks; i++)
                space.reserve(random.nextInt(width) - 3, random.nextInt(height) - 3,
                        random.nextInt(2, width/2), random.nextInt(2, height/2));
            int x = random.nextInt(width), y = random.nextInt(height);
            int w = random.nextInt(1, width/2), h = random.nextInt(1, height/2), gap = random.nextInt(10);
            var chosen = space.place(x, y, w, h, gap);
            int best = Integer.MAX_VALUE;
            for (int top = 3; top + h <= height - 3; top++) {
                for (int left = 3; left + w <= width - 3; left++) {
                    var candidate = new Rect(left, top, w, h);
                    if (space.free(candidate)) best = Math.min(best, score(candidate, x, y, gap));
                }
            }
            if (chosen == null) check(best == Integer.MAX_VALUE);
            else check(best < Integer.MAX_VALUE && space.free(chosen) && score(chosen, x, y, gap) == best);
        }
    }

    private static int score(Rect r, int x, int y, int gap) {
        int dx = x - Math.clamp(x, r.x(), r.right());
        int dy = y - Math.clamp(y, r.y(), r.bottom());
        return Math.max(Math.abs(dx), Math.abs(dy)) < gap ? Integer.MAX_VALUE :
                dx*dx + dy*dy + Math.abs(x - r.x() - r.w()/2) + Math.abs(y - r.y() - r.h()/2);
    }

    static FactorySpace obstacles(int w, int h, boolean plan, boolean jade) {
        var s = new FactorySpace(w,h);
        int band = 61;
        s.reserve(0,h-23,w,23);
        s.reserve(w/2-112,h-band,224,band);
        if (plan) s.reserve(w/2-91,h-29-band,182,24);
        s.reserve(4,4,24,24);
        s.reserve(w-28,4,24,24);
        var header = new FactorySpace.Header(w,jade);
        int quest = w<490 ? 130 : 176;
        int left = w-quest-5, top=header.guideY(left), row=header.first(plan);
        var rail = new Rect(left,top,quest,w<490 ? 18 : 51);
        if (jade) {
            var identification = new Rect(header.left(),0,header.span(),58);
            check(!identification.touches(rail,2));
            s.reserve(identification);
        }
        s.reserve(rail);
        if (!header.narrow()) s.reserve(28,7,Math.min(128,header.limit(7,left)-28),18);
        var selected = new Rect(4,row,Math.min(156,header.limit(row,left)-4),18);
        check(s.free(selected));
        s.reserve(selected);
        // The backpack overlay grows upward. The guide may be wide, but all six
        // ports still have to fit in the smallest supported logical viewport.
        if (plan) s.reserve(4,29,48,22);
        if (plan && !header.narrow()) s.reserve(53,31,Math.min(122,header.limit(31,left)-53),18);
        if (plan && h>=216) s.reserve(55,h-112,Math.min(w-70,205),21);
        return s;
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("Factory HUD placement or hit region");
    }
}
