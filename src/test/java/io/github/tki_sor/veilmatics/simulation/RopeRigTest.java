package io.github.tki_sor.veilmatics.simulation;

import java.util.Random;

/// Independent corners of a moving carrier (including its deck and pin),
/// and an exhaustive oracle for the cheapest pair of additions to a dock.
final class RopeRigTest {
    private RopeRigTest() {}

    private static void exchange() {
        int poses = 0;
        for (int lane = 1; lane <= 4; lane++) {
            for (int i = 0; i <= 1200; i++) {
                float t = CableFeed.slide(i/300, i%300/300F);
                for (var path : new RelayGrip[]{RelayGrip.lower(lane, t),
                        RelayGrip.lift(lane, false, t), RelayGrip.lift(lane, true, t)}) {
                    float rim = Math.max(Math.abs(path.x()), Math.abs(path.z())) + path.width()/2;
                    if (rim > 6 || path.y() < path.base()-.001F || path.y() > 16+CableFeed.PLATFORM+.001F)
                        throw new AssertionError("transfer well " + path);
                    if (path.y() < RelayGrip.CROSS-.001F
                            && (Math.abs(path.x()-path.footX())>.001F || Math.abs(path.z()-path.footZ())>.001F))
                        throw new AssertionError("return tray " + path);
                    if (path.y()+RelayGrip.HEAD >= 16 && (Math.max(Math.abs(path.x()),Math.abs(path.z()))!=GondolaRig.LANE
                            || path.x()*path.z()!=0 || path.width() > CableFeed.OPENING))
                        throw new AssertionError("drum guides " + path);
                    if (path.saddle() > 0 && path.y() < 16+CableFeed.PLATFORM-.001F)
                        throw new AssertionError("unlatched in transfer " + path);
                    poses++;
                }
            }
        }
        System.out.println("Relay fork clearances: " + poses);
    }

    /// Stop the basket for the complete four-tick push, not just until
    /// the batch center crosses the station wall. The two rear slots
    /// have an interior width of 5.45 pixels at +/-3.625 from the axis.
    private static void beltTrays() {
        if (CableFeed.FEED_TICKS > RopeSpan.PERIOD * RopeSpan.DWELL || CableFeed.QUIET_TICKS <= 8)
            throw new AssertionError("batch timing");
        float last = 0;
        for (int i = -120; i <= 720; i++) {
            float p = CableFeed.slide(Math.floorDiv(i, 120), Math.floorMod(i, 120) / 120F);
            if (!(p >= last && p <= 1) || i <= 0 && p != 0 || i >= 480 && p != 1)
                throw new AssertionError("dispatch easing " + i);
            if (p >= .3 && CableFeed.lane(p) != 1 || p <= .42 && CableFeed.sweep(p) != 0)
                throw new AssertionError("rear stile or floor obstruction");
            float position = ConveyorMotion.position(p, true, false);
            for (float radius : new float[]{.035F, .125F, CableFeed.TRAY / 32}) {
                float seated = CableFeed.seated(position, radius);
                if (!(seated >= 0 && seated <= 1) || p == 0 && seated != 1
                        || position + radius >= 0 && seated != 0)
                    throw new AssertionError("tray crosses the deck before rising " + position);
            }
            float w = CableFeed.width(1 - CableFeed.sweep(p));
            if (!(w >= CableFeed.OPENING - .001 && w <= CableFeed.TRAY) || p <= .42 && w >= 5.45)
                throw new AssertionError("slot clearance");
            for (int size = 1; size <= RopeSpan.BATCH; size++) {
                float height = CableFeed.stepUp(p, size);
                if (!(height >= CableFeed.PLATFORM - .001 && height <= 9)
                        || p == 0 && height != CableFeed.pan(size) || p == 1 && height != CableFeed.PLATFORM)
                    throw new AssertionError("load height " + size);
            }
            last = p;
        }
    }

    private static void loaderRuns() {
        int frames = 0;
        for (int setting = 0; setting <= 3; setting++) for (boolean fast : new boolean[]{false, true}) {
            int limit = (new int[]{1, 4, 8, 16})[setting];
            var line = new LoaderTrial(setting, fast, false);
            var blocked = new LoaderTrial(setting, fast, true);
            if (line.trips() != Math.ceilDiv(19, limit) || line.joules() != 19 * 8 + line.trips() * 384
                    || line.joules() != blocked.joules() || blocked.ticks() < line.ticks()
                    || blocked.unloadAt(0) != line.unloadAt(0) + LoaderTrial.HOLD)
                throw new AssertionError("trip price / refused delivery");
            for (var run : new LoaderTrial[]{line, blocked}) {
                int prior = 0;
                for (int t = 0; t <= run.ticks(); t++) {
                    var p = run.point(t);
                    if (p.source() + p.table() + p.basket() + p.dock() + p.delivered() != LoaderTrial.ORDER
                            || p.table() > limit || p.basket() > limit || p.dock() > limit || p.joules() < prior
                            || p.blocked() && (p.joules() != prior || p.basket() != limit || p.dock() != 0)
                            || p.ended() != (t == run.ticks()) || p != run.at((float)t / run.ticks()))
                        throw new AssertionError("tray replay: " + p);
                    prior = p.joules();
                    frames++;
                }
                for (int i = 0; i < run.trips(); i++) {
                    var out = run.point(run.launchAt(i));
                    int order = Math.min(limit, 19 - i * limit);
                    if (out.basket() != order || out.tick() - out.lastInput() < (limit == order ? 4 : 40)
                            || run.point(run.unloadAt(i)).dock() != order)
                        throw new AssertionError("departure before the rollers cleared");
                }
            }
        }
        System.out.println("Ropeway Loader: 16 orders, " + frames + " tick snapshots");
    }

    private static void shadowAtlas() {
        try (var in = RopeRigTest.class.getResourceAsStream("/assets/veilmatics/textures/effect/landing.png")) {
            if (in == null) throw new AssertionError("missing landing stamps");
            var atlas = javax.imageio.ImageIO.read(in);
            if (atlas == null || atlas.getWidth() != 32 || atlas.getHeight() != 16)
                throw new AssertionError("bad landing sheet");
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 32; x++) {
                    int alpha = atlas.getRGB(x, y) >>> 24;
                    if (alpha != atlas.getRGB(x ^ 15, y) >>> 24 || alpha != atlas.getRGB(x, 15 - y) >>> 24)
                        throw new AssertionError("grip stamp drifts on reversal");
                    if ((x % 16 == 0 || x % 16 == 15 || y == 0 || y == 15) && alpha != 0)
                        throw new AssertionError("blur bleeds between stamps");
                }
            }
            if (atlas.getRGB(4, 4) >>> 24 < 230 || atlas.getRGB(8, 8) >>> 24 < 230
                    || atlas.getRGB(19, 8) >>> 24 < 230 || atlas.getRGB(23, 8) >>> 24 > 32)
                throw new AssertionError("closed pan or open gripper silhouette");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void horizon() {
        for (boolean follow : new boolean[]{false, true}) {
            int edge = follow ? 52 : 64;
            for (boolean loaded : new boolean[]{false, true}) {
                for (double drop : new double[]{0, .5, 5, 24, 27.5}) {
                    int original = SuspendedFoot.ink(drop, 0, loaded);
                    int previous = original;
                    for (int i = 0; i <= edge * 16 + 1; ++i) {
                        double d = i / 16d;
                        double exposure = SuspendedFoot.exposure(d * d, follow, loaded);
                        int value = SuspendedFoot.atReceiver(drop, exposure);
                        if (value > previous || previous - value > 1 || value < 0
                                || d <= edge - 16 && value != original || d >= edge - .5 && value != 0)
                            throw new AssertionError("hoist horizon " + d + "/" + edge + " drop " + drop);
                        previous = value;
                    }
                }
            }
        }
    }

    private static void shadows() {
        shadowAtlas();
        horizon();
        for (int i = 0; i <= 4096; i++) {
            double fraction = i / 4096d;
            int actual = SuspendedFoot.supported(94, fraction, 1);
            if (actual < 0 || actual > 94 || actual < SuspendedFoot.supported(94, fraction - 1 / 4096d, 1))
                throw new AssertionError("unreliable receiving area");
            if (fraction > 0 && SuspendedFoot.supported(94, fraction, fraction) != 94)
                throw new AssertionError("seam thins on continuous floor");
        }
        if (SuspendedFoot.supported(94, 0, 0) != 0 || SuspendedFoot.supported(94, .05, 1) > 1)
            throw new AssertionError("open floor or thin railing");
        for (int turn = -120; turn <= 120; turn++) {
            double pitch = turn * .1;
            double x = SuspendedFoot.underBasket(2, pitch);
            double y = SuspendedFoot.keel(4, pitch);
            if (Math.abs(SuspendedFoot.underBasket(2, -pitch) - (4 - x)) > 1e-8
                    || Math.signum(2 - x) != Math.signum(turn)
                    || Math.abs(y - SuspendedFoot.keel(4, -pitch)) > 1e-8)
                throw new AssertionError("basket roll");
        }
        for (int i = 0; i < 600; i++) {
            double height = i / 20d;
            double a = SuspendedFoot.edge(.485, height);
            if (SuspendedFoot.basketWidth(height) > GondolaRig.LANE / 16d)
                throw new AssertionError("overlapping returns");
            if (a >= .5 || SuspendedFoot.ink(height, 5, false) > SuspendedFoot.ink(height, 5, true)
                    || SuspendedFoot.ink(height, 5, true) < SuspendedFoot.ink(height + .05, 5, true))
                throw new AssertionError("fading footprint");
            for (double centre : new double[]{-3.5, -.004, .98, 16, 29_999_910.023}) {
                double low = centre - a, high = centre + a;
                int first = (int) Math.floor(low), last = (int) Math.floor(high);
                if (last - first > 1) throw new AssertionError("too many patches");
                double covered = 0;
                for (int k = first; k <= last; k++)
                    covered += (Math.min(k + 1, high) - Math.max(k, low)) / (2 * a);
                if (Math.abs(covered - 1) > 1e-6) throw new AssertionError("edge seam");
            }
        }
        if (SuspendedFoot.ink(0, 64, true) != 0 || SuspendedFoot.ink(28, 0, true) != 0
                || SuspendedFoot.ink(-.05, 0, true) != 0)
            throw new AssertionError("hidden receiver");
    }

    private static void sight() {
        if (!FreightSight.visible(22, 43, -43, 30, 5, 0, true)) throw new AssertionError("upper strand in long view");
        if (FreightSight.visible(0, 0, 110, 32, 0, 0, true)) throw new AssertionError("far outside the mill");
        if (!FreightSight.visible(80, 0, 0, 32, 0, 0, false)) throw new AssertionError("near trolley");
        if (FreightSight.visible(99, 0, 0, 32, 0, 0, false)) throw new AssertionError("past the far end");
        var random = new Random(74082);
        for (int i = 0; i < 20000; i++) {
            double x = random.nextDouble(-120, 120);
            double y = random.nextDouble(-120, 120);
            double z = random.nextDouble(-120, 120);
            int dx = i % 2 == 0 ? random.nextInt(-32, 33) : 0;
            int dz = dx == 0 ? random.nextInt(-32, 33) : 0;
            int dy = random.nextInt(-24, 25);
            boolean plan = (i & 2) != 0;
            boolean first = FreightSight.visible(x, y, z, dx, dy, dz, plan);
            if (first != FreightSight.visible(x-dx, y-dy, z-dz, -dx, -dy, -dz, plan))
                throw new AssertionError("one half of the pair disappeared first");
            double best = Double.MAX_VALUE;
            for (int j = 0; j <= 320; j++) {
                double u = j / 320.;
                best = Math.min(best, Math.hypot(Math.hypot(x-dx*u, y-dy*u), z-dz*u));
            }
            double limit = plan ? 96 : 64;
            if (!first && best < limit || first && best > limit + .001)
                throw new AssertionError("sampled distance " + best);
        }
        for (int i = 0; i < 1024; i++) {
            float r = GondolaRig.thread(i * i * .01);
            int top = FreightSight.shoulder(r, true);
            int foot = FreightSight.shoulder(r, false);
            if ((top >>> 24) != 255 || (foot >>> 24) != 255 || (top & 255) < (foot & 255)
                    || (top >>> 16 & 255) < (foot >>> 16 & 255)) throw new AssertionError("rope glint wrapped");
        }
    }

    private static void keeper() {
        float last = 0;
        for (int n = 0; n <= 960; n++) {
            float r = GondolaRig.thread(n*n / 100.);
            if (r < last || r > .62 || r < .315) throw new AssertionError("rope leaves the keeper");
            last = r;
        }
        var random = new Random(0x51ca1e);
        for (int n = 0; n < 16000; n++) {
            double w = n % 19 == 0 ? 0 : .05 + 1.3 * random.nextDouble();
            double h = .05 + 1.4 * random.nextDouble();
            double d = n % 3 != 0 ? 1.0/16 : random.nextDouble();
            int units = 1 + n % RopeSpan.BATCH;
            boolean upright = n % 5 == 0;
            var rig = GondolaRig.saddle(w,h,d,units,upright);
            if (upright && (rig.layers() != 1 || rig.pitch() != -9))
                throw new AssertionError("replicated or flipped an upright load");
            float t = (n % 101) * .01F;
            float tray = n % 7 == 0 ? CableFeed.TRAY : CableFeed.OPENING;
            float yaw = tray == CableFeed.TRAY ? 0 : (n % 4 - 1) * 90;
            var pose = GondolaRig.loading(rig, w, h, d, upright, tray, yaw, t);
            double tilt = Math.toRadians(pose.pitch()), turn = Math.toRadians(pose.yaw());
            double floor = 100, throat = (tray + t * (CableFeed.OPENING - tray)) / 2;
            if (rig.layers() > units || rig.layers() == 0 || rig.layers() > 3)
                throw new AssertionError("invented freight");
            double a = Math.toRadians(rig.pitch());
            for (int layer = 0; layer < rig.layers(); layer++) {
                if (layer > 0 && rig.centre(layer) - rig.centre(layer-1) <= d)
                    throw new AssertionError("sheets crossed");
                for (int i = 0; i < 8; i++) {
                    double x = ((i & 1) == 0 ? -.5 : .5) * w;
                    double y = ((i & 2) == 0 ? -.5 : .5) * h;
                    double z = ((i & 4) == 0 ? -.5 : .5) * d + rig.centre(layer);
                    double up = rig.seat() + rig.scale() * (y*Math.cos(a) - z*Math.sin(a));
                    double side = rig.scale() * (y*Math.sin(a) + z*Math.cos(a));
                    if (up < -9.96 || up > -4 || Math.abs(side) > 2.17 || Math.abs(x * rig.scale()) > 2.17)
                        throw new AssertionError("item escaped the sling");

                    // The worst footprint can occur midway through a turn,
                    // even when both the platform and basket endpoints fit.
                    double dz = (((i & 4) == 0 ? -.5 : .5) * d + rig.centre(layer) * t) * pose.z();
                    double dy = y * pose.y(), dx = x * pose.x();
                    double forward = dy * Math.sin(tilt) + dz * Math.cos(tilt);
                    double along = forward * Math.cos(turn) - dx * Math.sin(turn);
                    double across = forward * Math.sin(turn) + dx * Math.cos(turn);
                    floor = Math.min(floor, pose.centre() + dy * Math.cos(tilt) - dz * Math.sin(tilt));
                    if (Math.max(Math.abs(across), Math.abs(along)) > throat + .001)
                        throw new AssertionError("cargo corner hit the roller throat");
                }
            }
            if (Math.abs(floor) > .001) throw new AssertionError("load detached from fork");
        }
        if (GondolaRig.saddle(1,1,0,0).layers() != 0
                || GondolaRig.saddle(Double.NaN,0,1,8).layers() != 0
                || GondolaRig.saddle(1,1,1,8).layers() != 1)
            throw new AssertionError("invalid manifest");
    }

    static void check() {
        keeper();
        sight();
        shadows();
        beltTrays();
        exchange();
        loaderRuns();
        int lines = 0;
        for (int run = 2; run <= 32; run++) for (int grade = -24; grade <= 24; grade++) {
            if (!RopeSpan.fits(run, grade)) continue;
            var legacy = new RopeSpan(run, grade, 0, 0, true);
            if (Math.abs(legacy.sag() - Math.min(run, 20) * .025) > 1e-9)
                throw new AssertionError("old clearance changed");
            for (int near = 0; near <= 4; near++) for (int far = 0; far <= 4; far++) {
                var line = new RopeSpan(run, grade, near, far);
                if (run <= 8 && line.sag() > .04 || line.sag() > .5)
                    throw new AssertionError("short gondola line needs a trench");
                var back = line.reverse();
                if (!line.equals(back.reverse()) || line.strokes() != back.strokes()
                        || line.baseRise() != -back.baseRise()) throw new AssertionError("return address");
                int units = line.energyJ(64, 1);
                int paid = 0;
                for (int s = 0; s < line.strokes(); s++) paid += line.nextCost(units, s);
                if (paid != units || units != back.energyJ(1, 64)) throw new AssertionError("pair payment");
                int n = 8 * line.strokes();
                double prev = -1;
                for (int tick = 0; tick <= n; tick++) {
                    double at = tick / 8.0;
                    double x = line.distance(at);
                    if (x < prev || x > run || line.drop(at) < 0 || Math.abs(line.rockDegrees(at)) > 2.85
                            || Math.abs(line.distance(line.strokes()-at) + x - run) > 1e-8)
                        throw new AssertionError("winch reversed");
                    double y = line.height(x) - line.drop(at);
                    double mirrored = back.height(run-x) - back.drop(line.strokes()-at) + line.baseRise();
                    if (Math.abs(mirrored - y) > 1e-8 || tick == 0 && Math.abs(y - RopeSpan.EYE) > 1e-8
                            || tick == n && Math.abs(y - line.baseRise() - RopeSpan.EYE) > 1e-8)
                        throw new AssertionError("off-centre loading");
                    if (line.drop(at) > 0 && (x > 1e-10 && x < run - 1e-10 || line.rockDegrees(at) != 0))
                        throw new AssertionError("crossing before grip reached the eye");
                    double tilt = Math.toRadians(line.rockDegrees(at));
                    for (int side = -1; side <= 1; side += 2) {
                        double z = x + (3.0 * side * Math.cos(tilt) - 11.0 * Math.sin(tilt)) / 16;
                        double bottom = y - (11.0 * Math.cos(tilt) + 3.0 * side * Math.sin(tilt)) / 16;
                        int col = (int) Math.floor(z + .5);
                        if (col > 0 && col < run && (line.floor(col) > bottom || line.ceiling(col) + 1 <= y + 1./16))
                            throw new AssertionError("grazing " + line + "/" + at + " in " + col);
                    }
                    prev = x;
                }
                lines++;
            }
        }

        var random = new Random(0xED0DA51L);
        for (int i = 0; i < 2000; i++) {
            int run = 2 + random.nextInt(31), grade = random.nextInt(2 * run + 1) - run;
            int near = random.nextInt(5), far = random.nextInt(5);
            int ridge = 1 + random.nextInt(run - 1);
            int cliff = (int)Math.floor((double) grade * ridge / run) + random.nextInt(6) - 2;
            int ceiling = random.nextInt(10) + 1;
            RopeClearance.Space space = (x,y) -> {
                if (x == 0 || x == run) return y != ceiling && y != grade + ceiling;
                return x != ridge || y > cliff && y < cliff + ceiling;
            };
            int best = Integer.MAX_VALUE;
            for (int a = near; a <= 4; a++) for (int b = far; b <= 4; b++) {
                int rise = grade + b - a;
                if (!RopeSpan.fits(run, rise)) continue;
                var option = new RopeSpan(run, rise, a, b);
                boolean clear = true;
                for (int q = near + 1; q <= a; q++) clear &= space.free(0,q);
                for (int q = far + 1; q <= b; q++) clear &= space.free(run,grade+q);
                for (int q = option.floor(ridge); q <= option.ceiling(ridge); q++) clear &= space.free(ridge,q);
                if (clear) best = Math.min(best, price(option));
            }
            var pick = RopeClearance.rig(run, grade, near, far, space);
            if (pick.map(RopeRigTest::price).orElse(Integer.MAX_VALUE) != best)
                throw new AssertionError("riser advice " + pick + ", optimum " + best);
        }
        System.out.println(lines + " profiles with lifts, 2,000 two-bank clearance estimates");
    }

    private static int price(RopeSpan line) {
        return 10000 * (line.near() + line.far()) + 100 * line.strokes() + Math.abs(line.rise());
    }
}
