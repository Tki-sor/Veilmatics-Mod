package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.FactorySpace.Rect;

import java.util.Random;

/// Sizes are logical GUI units, not pixels. Obstructions deliberately include a
/// wide independent top-centre overlay, the open quest lane and a raised toolbar.
public final class FactorySpaceTest {
    private FactorySpaceTest() {}

    private static void statusLanes() {
        check(FactorySpace.Badges.fit(427,true,true,null,0,0,0) == null);
        for (int w : new int[]{320, 321, 352, 427, 533, 720}) {
            var jade = new Rect(w/2-42,0,84,24);
            var exit = new Rect(w-28,4,24,24);
            for (int good = 0; good <= 8; good++) for (int bad = 0; bad <= 4; bad++) {
                if (good + bad == 0) continue;
                var lane = FactorySpace.Badges.fit(w,true,true,jade,0,good,bad);
                var reserved = lane.box();
                check(!reserved.touches(exit,1) && !reserved.touches(jade,1));
                check(reserved.x()>=0 && reserved.right()<=w && reserved.bottom()<150);
                var map = new java.util.ArrayList<Rect>();
                for (int n=0; n<good + bad; ++n) {
                    int i = n < good ? n : n - good;
                    var slot = new Rect(lane.x(i),lane.y(i,n < good),24,24);
                    check(reserved.hits(slot.x(),slot.y()) && reserved.hits(slot.right()-1,slot.bottom()-1));
                    for (var prior : map) check(!slot.touches(prior,0));
                    map.add(slot);
                }
                var header = new FactorySpace.Header(w,true,null,jade,reserved);
                var guide = new Rect(w-142,header.guideY(w-142),142,51);
                check(!reserved.touches(guide,1));
                var toast = FactorySpace.notifications(w,240,160,64,true,90,jade,null,reserved);
                if (reserved.bottom()+2+64<=150) check(!reserved.touches(toast,1));
            }
        }
        // A beneficial and a harmful effect take two rows with or without Jade.
        // Keep the full 47-unit card under both rows, including its bottom line.
        var effects = FactorySpace.Badges.fit(320,true,false,null,0,1,1).box();
        var bare = new FactorySpace.Header(320,false,null,null,effects);
        var plain = new FactorySpace.Header(320,false);
        check(plain.guideY(135) == 30 && bare.guideY(135) == 53);
        var labels = new FactorySpace(320,240);
        labels.reserve(effects);
        labels.reserve(135,bare.guideY(135),185,47);
        check(!labels.free(new Rect(147,80,98,18)));
        check(labels.free(new Rect(147,102,98,18)));
        var six = FactorySpace.Badges.fit(427,true,true,new Rect(178,0,69,24),0,6,0);
        check(six.y(5,true)>six.y(0,true) && six.x(0)<427-28);
    }

    private static void stackedNotices() {
        var effects = FactorySpace.Badges.fit(320,true,false,null,0,1,1).box();
        var card = new Rect(135,53,180,47);
        var rail = new FactorySpace.Header(320,false,null,null,effects);
        check(rail.limit(70,135,16) == 132 && rail.limit(71,135,16) == 286);
        check(rail.limit(71,135,47) == 132 && rail.limit(102,135,47) == 286);
        int floor = FactorySpace.noticeFloor(true,false,39);
        var pair = FactorySpace.notifications(320,240,160,64,true,floor,null,card,effects);
        check(pair.y() == 102 && pair.bottom() <= 180);
        check(!FactorySpace.waitForLane(pair,null,card,effects));
        var overflow = FactorySpace.notifications(320,240,160,96,true,floor,null,card,effects);
        check(FactorySpace.waitForLane(overflow,null,card,effects));

        var many = FactorySpace.Badges.fit(320,true,false,null,0,7,1).box();
        var lower = new Rect(135,79,180,47);
        var single = FactorySpace.notifications(320,240,160,32,true,floor,null,lower,many);
        check(single.y() == 128 && !FactorySpace.waitForLane(single,null,lower,many));
        int pinned = FactorySpace.noticeFloor(true,true,39);
        check(pinned == 90 && FactorySpace.noticeFloor(true,true,80) == 111);
        check(FactorySpace.noticeFloor(false,true,39) == 51);
        var reserved = FactorySpace.notifications(320,240,160,64,true,pinned,null,card,effects);
        check(FactorySpace.waitForLane(reserved,null,card,effects));
        var folded = new Rect(250,53,65,16);
        var two = FactorySpace.notifications(320,240,160,64,true,pinned,null,folded,effects);
        check(!FactorySpace.waitForLane(two,null,folded,effects));
    }

    public static void main(String[] args) {
        statusLanes();
        stackedNotices();
        compareWithPixelScan();
        var name = new Rect(107, 0, 106, 26);
        var quest = new Rect(184, 30, 130, 38);
        var bar = FactorySpace.notifications(320, 240, 160, 64, true, 90, name, quest);
        check(bar.y() == 70 && !bar.touches(name, 1) && !bar.touches(quest, 1));
        check(FactorySpace.notifications(320, 240, 160, 64, false, 51, name, null).y() == 28);
        check(FactorySpace.notifications(640, 360, 160, 32, false, 51, name, null).y() == 0);
        check(FactorySpace.notifications(320, 240, 160, 32, true, 90, name, null).y() == 30);
        check(FactorySpace.notifications(320, 240, 160, 160, true, 51, name, null).bottom() <= 189);
        chainedIntervals();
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
                                int gap = desiredWidth > 100 ? 42 : 12;
                                var projected = InspectorLayoutTest.projection(x,y,roles,gap,0);
                                var display = InspectorLayout.arrange(s,x,y,gap,desiredWidth,1,true,
                                        projected,null,-1,-1);
                                if (display == null || display.keys().length != roles) throw new AssertionError(
                                        w + "x" + h + " anchor " + x + "," + y + " roles " + roles
                                                + " width " + desiredWidth + " variant " + variant);
                                var r = display.label();
                                check(!s.visible(r.x(), r.y()) && !s.free(r));
                                for (int i=0;i<roles;i++) {
                                    var key = display.keys()[i];
                                    check(display.at(key.x(),key.y()) == i && !s.visible(key.x(),key.y()));
                                }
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
        check(covered.place(160, 20, 42, 17, 12) == null);
        check(!covered.visible(0, 0));
        check(covered.place(9200, -5, 0, 0, 4) == null);
        check(covered.place(2,1,0,88,12) == null);
        System.out.println("Factory HUD: " + placements + " placements and hit regions verified");
    }

    /// The only viable slot requires sweeping three times. The second
    /// jump crosses an obstacle which was not in the previous search prefix.
    private static void chainedIntervals() {
        for (boolean mirror : new boolean[]{false, true}) {
            var space = new FactorySpace(58, 14);
            for (int[] strip : new int[][]{{24, 5}, {36, 2}, {16, 3}, {47, 10}}) {
                int start = mirror ? 58 - strip[0] - strip[1] : strip[0];
                space.reserve(start, 0, strip[1], 14);
            }
            Rect rect = space.place(mirror ? 21 : 37, 7, 6, 8, 0);
            check(new Rect(mirror ? 44 : 8, 3, 6, 8).equals(rect));
        }
        var area = new FactorySpace(58, 14);
        check(new Rect(34, 3, 6, 8).equals(area.place(29, 7, 6, 8, 5)));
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
        // socket keys still have to fit in the smallest supported logical viewport.
        if (plan) s.reserve(4,29,48,22);
        if (plan && !header.narrow()) s.reserve(53,31,Math.min(122,header.limit(31,left)-53),18);
        if (plan && h>=216) s.reserve(55,h-112,Math.min(w-70,205),21);
        return s;
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("Factory HUD placement or hit region");
    }
}
