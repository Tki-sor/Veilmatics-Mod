package io.github.tki_sor.veilmatics.client.processscene;

/// A cut-corner inspection plate. Its inlaid contact shadow fades out from the
/// footprint into a narrow light-catching edge. Do not hide the underside of
/// an exhibit when the player orbits below its feet.
public final class BenchStand {
    private record Rim(double x, double y, double z, double cut, int ink) {
        void point(BenchMesh m, int i, int alpha) {
            double a = (i & 3) == 0 || (i & 3) == 3 ? x - cut : x;
            double b = (i & 3) == 0 || (i & 3) == 3 ? z : z - cut;
            m.vertex(alpha | ink, i < 4 ? -a : a, y, i < 2 || i > 5 ? -b : b);
        }
    }

    private final Rim[] rim;
    private final double x, z, y;

    public BenchStand(double width, double depth, double bottom) {
        x = width * .5;
        z = depth * .5;
        y = bottom - .004;
        rim = new Rim[]{
                new Rim(x - .11, y, z - .11, .065, 0x0d1b22),
                new Rim(x - .01, y, z - .01, .084, 0x162931),
                new Rim(x + .064, y, z + .064, .109, 0x2e4851),
                new Rim(x + .078, y, z + .078, .118, 0x48616a),
                new Rim(x + .091, y - .013, z + .091, .123, 0x223941),
                new Rim(x + .091, y - .053, z + .091, .123, 0x102027)
        };
    }

    public void submit(BenchRenderer.Canvas canvas) {
        if (canvas.pitch() >= 10) canvas.solid(m -> surface(m, 0xff000000));
        else if (canvas.pitch() > 0)
            canvas.glass(m -> surface(m, Math.round(25.5f * canvas.pitch()) << 24));
    }

    private void surface(BenchMesh m, int alpha) {
        var center = rim[0];
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) & 7;
            m.vertex(alpha | center.ink, 0, y, 0);
            center.point(m, i, alpha);
            center.point(m, j, alpha);
            m.vertex(alpha | center.ink, 0, y, 0);
            for (int k = 1; k < rim.length; k++) {
                rim[k - 1].point(m, i, alpha);
                rim[k].point(m, i, alpha);
                rim[k].point(m, j, alpha);
                rim[k - 1].point(m, j, alpha);
            }
        }
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) {
            int color = alpha | 0x998366;
            double u = s * (x - .09), v = t * (z + .045);
            m.vertex(color, u - .033, y + .002, v - .014);
            m.vertex(color, u - .033, y + .002, v + .014);
            m.vertex(color, u + .033, y + .002, v + .014);
            m.vertex(color, u + .033, y + .002, v - .014);
        }
    }
}
