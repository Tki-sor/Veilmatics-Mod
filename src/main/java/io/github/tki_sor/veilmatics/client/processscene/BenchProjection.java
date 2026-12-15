package io.github.tki_sor.veilmatics.client.processscene;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Projection and picking share the exact orthographic axes used by the workshop lens.
public record BenchProjection(double cx, double cy, double scale,
                              double cosYaw, double sinYaw, double cosPitch, double sinPitch) {
    public record Point(double x, double y, double depth) {
        public int left() { return (int)Math.round(x); }
        public int top() { return (int)Math.round(y); }
    }
    public record Hit(Direction face, double u, double v, double depth) {}

    public static BenchProjection at(ScreenRectangle frame,double yaw,double pitch,double scale) {
        return new BenchProjection(frame.left()+frame.width()*.5,frame.top()+frame.height()*.5,scale,
                Math.cos(Math.toRadians(yaw)),Math.sin(Math.toRadians(yaw)),
                Math.cos(Math.toRadians(pitch)),Math.sin(Math.toRadians(pitch)));
    }

    public Point project(double x,double y,double z) {
        double horizontal = cosYaw*x+sinYaw*z;
        double outward = cosYaw*z-sinYaw*x;
        return new Point(cx+horizontal*scale,cy-(cosPitch*y-sinPitch*outward)*scale,sinPitch*y+cosPitch*outward);
    }

    /// The north face of the model points at the visitor and a west-facing pipe travels screen right.
    public @Nullable Hit pick(double mouseX,double mouseY,double x,double y,double z,double radius) {
        double a=(mouseX-cx)/scale, b=(cy-mouseY)/scale;
        double px=cosYaw*a+sinYaw*sinPitch*b-x, py=cosPitch*b-y, pz=sinYaw*a-cosYaw*sinPitch*b-z;
        double dx=-sinYaw*cosPitch, dy=sinPitch, dz=cosYaw*cosPitch;
        Hit best = null;
        for (var side : Direction.values()) {
            int nx=-side.getStepX(), ny=side.getStepY(), nz=-side.getStepZ();
            double toward = dx*nx + dy*ny + dz*nz;
            if (toward < 1.0e-6) continue;
            double t = (radius - (px*nx+py*ny+pz*nz))/toward;
            double hx = px+dx*t, hy=py+dy*t, hz=pz+dz*t;
            double u = nx == 0 ? hx : hz, v = ny == 0 ? hy : hz;
            if (Math.abs(u) > radius+1.0e-6 || Math.abs(v) > radius+1.0e-6) continue;
            if (best == null || t > best.depth) best = new Hit(side,u/radius,v/radius,t);
        }
        return best;
    }
}
