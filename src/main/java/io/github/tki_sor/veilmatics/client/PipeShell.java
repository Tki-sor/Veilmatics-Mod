package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;
import static io.github.tki_sor.veilmatics.client.PipeShell.Finish.*;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/// Geometry recipes run only at atlas reload. Longitudinal profiles rather than piles
/// of cuboids keep the interior free of caps, even through a pair of 45° mitres.
final class PipeShell {
    /// Paint chips on the existing 16×16 fluid_pipe sheet; common with the handheld fitting.
    enum Finish {
        INK(8,0), BLUE(9,0), STEEL(11,0), RIM(10,0), EDGE(9,4),
        RUST(8,5), COPPER(8,1), AMBER(9,1), BRASS(11,1), STUD(15,0),
        WINDOW_TOP(1,1,true), WINDOW_SIDE(6,1,true), DARK_GLASS(3,1,true),
        GLASS_LIP(2,0,true), SKY(1,0,true), GLEAM(0,0,true);

        final int u, v;
        final boolean translucent;
        Finish(int u, int v) { this(u, v, false); }
        Finish(int u, int v, boolean translucent) { this.u = u; this.v = v; this.translucent = translucent; }
    }

    @FunctionalInterface
    interface Faces {
        void add(Finish finish, Vec3 a, Vec3 b, Vec3 c, Vec3 d);
    }

    private final Faces output;
    PipeShell(Faces output) { this.output = output; }

    private void quad(Finish paint, Vec3 normal, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        if (b.subtract(a).cross(c.subtract(a)).dot(normal) > 0) output.add(paint, a,b,c,d);
        else output.add(paint, d,c,b,a);
    }

    private void strip(Ring a, Ring b, double u0, double v0, double u1, double v1,
                       Vec3 normal, Finish paint) {
        quad(paint, normal, a.at(u0,v0), a.at(u1,v1), b.at(u1,v1), b.at(u0,v0));
    }

    private static Finish rail(Vec3 normal) {
        if (normal.y > .55) return RIM;
        if (normal.y < -.55) return BLUE;
        return STEEL;
    }

    /// Rings at an elbow can have the opposite winding to the straight that
    /// feeds them. Use the world-facing bevel instead of the arbitrary UV
    /// origin, or the bright and dark lips swap at the block boundary.
    private static Finish lip(Vec3 across, Vec3 face, int hand) {
        double exposure = hand * (2.1 * across.y - across.x - .76 * across.z);
        if (exposure < -.38) return DARK_GLASS;
        if (exposure < .38) return WINDOW_SIDE;
        return face.y > .75 ? SKY : GLASS_LIP;
    }

    /// One quarter runs from the start of a pane to the start of the next. Its folded
    /// return faces the inside: through an empty tube the rear rails stay legible.
    private void sleeve(Ring a, Ring b) {
        for (int q = 0; q < 4; q++, a = a.next(), b = b.next()) {
            Vec3 u = a.u().add(b.u()), v = a.v().add(b.v());
            Vec3 bevel = u.add(v);
            strip(a,b, -WINDOW,CASE, -1.36,CASE, v, lip(u,v,-1));
            strip(a,b, -1.36,CASE, 1.36,CASE, v, v.y > .75 ? WINDOW_TOP : WINDOW_SIDE);
            strip(a,b, 1.36,CASE, WINDOW,CASE, v, lip(u,v,1));
            strip(a,b, WINDOW,CASE, WINDOW,RAIL, u.scale(-1), INK);
            strip(a,b, WINDOW,RAIL, 1.84,RAIL, v, v.y > .75 ? EDGE : rail(v));
            strip(a,b, 1.84,RAIL, RAIL,1.84, bevel, rail(bevel));
            strip(a,b, RAIL,1.84, RAIL,WINDOW, u, rail(u));
            strip(a,b, RAIL,WINDOW, CASE,WINDOW, v.scale(-1), INK);
            strip(a,b, CASE,WINDOW, WINDOW,CASE, bevel.scale(-1), BLUE);
        }
    }

    void body(int mask) {
        int count = Integer.bitCount(mask);
        var bend = bend(mask);
        if (bend != null) {
            for (int i = 0; i < 3; i++) sleeve(bend.section(i), bend.section(i+1));
        } else if (count == 2) {
            var axis = positive(FACES[Integer.numberOfTrailingZeros(mask)]);
            sleeve(plane(axis,-8), plane(axis,8));
        } else if (count == 1) {
            var side = FACES[Integer.numberOfTrailingZeros(mask)];
            sleeve(plane(side,-1.75), plane(side,8));
            plug(side.getOpposite());
        } else {
            for (var face : FACES) socket(face, (mask & bit(face)) != 0);
        }
    }

    private static Vec3 rim(Ring ring, int p, double r, double w) {
        return switch (p & 7) {
            case 0 -> ring.at(-w, r);
            case 1 -> ring.at( w, r);
            case 2 -> ring.at( r, w);
            case 3 -> ring.at( r,-w);
            case 4 -> ring.at( w,-r);
            case 5 -> ring.at(-w,-r);
            case 6 -> ring.at(-r,-w);
            default -> ring.at(-r,w);
        };
    }

    private void band(Direction side, double a, double b, double r, double flat, Finish paint) {
        var start = plane(side,a);
        var end = plane(side,b);
        for (int i = 0; i < 8; i++) {
            var p = rim(start,i,r,flat);
            var q = rim(start,i+1,r,flat);
            var normal = p.add(q).scale(.5).subtract(start.centre());
            quad(paint, normal, p, q, rim(end,i+1,r,flat), rim(end,i,r,flat));
        }
    }

    private void shoulder(Direction side, double axial, boolean forward, double r, double w,
                          double hole, double clear, Finish finish) {
        var face = plane(side, axial);
        var normal = vector(forward ? side : side.getOpposite());
        for (int i = 0; i < 8; i++)
            quad(finish, normal, rim(face,i,r,w), rim(face,i+1,r,w),
                    rim(face,i+1,hole,clear), rim(face,i,hole,clear));
    }

    private void plate(Direction side, double depth, double r, Finish paint) {
        var face = plane(side, depth);
        quad(paint, vector(side), face.at(-r,-r), face.at(r,-r), face.at(r,r), face.at(-r,r));
    }

    private void plug(Direction side) {
        band(side,1.25,1.9,2.52,1.76,BLUE);
        shoulder(side,1.25,false,2.52,1.76,2,1.52,INK);
        band(side,1.9,2.34,2.52,1.76,COPPER);
        shoulder(side,2.34,true,2.52,1.76,1.82,1.40,AMBER);
        plate(side,2.29,1.84,INK);
        plate(side,2.35,1.11,RIM);
        plate(side,2.42,.53,BLUE);
    }

    private void socket(Direction side, boolean open) {
        var face = plane(side,2.75);
        // The square lands meet exactly along all twelve edges of one shared manifold.
        for (int i = 0; i < 4; i++, face = face.next()) {
            quad(RIM, vector(side), face.at(-2.75,2.75),face.at(2.75,2.75),
                    face.at(2.48,2.48),face.at(-2.48,2.48));
            quad(open ? STEEL : BLUE, vector(side), face.at(-2.48,2.48),face.at(2.48,2.48),
                    face.at(1.85,1.85),face.at(-1.85,1.85));
        }
        if (open) {
            sleeve(plane(side,2.75), plane(side,8));
            band(side,2.75,3.55,2.50,1.76,COPPER);
            shoulder(side,3.55,true,2.50,1.76,2.04,1.54,AMBER);
        } else {
            plate(side,2.75,1.85,WINDOW_SIDE);
            for (int i = 0; i < 4; i++, face = face.next()) {
                var trim = face.along(vector(side), .045);
                quad(i == 0 ? BRASS : COPPER, vector(side),trim.at(-2.23,2.23),trim.at(2.23,2.23),
                        trim.at(1.86,1.86),trim.at(-1.86,1.86));
            }
        }
    }

    /// A single pressed bronze winding crosses a straight blue-steel bore.
    /// Leave the lips of the two spans separate, even under the centre of the arch.
    void cross(int high) {
        var bridge = arch(high);
        for (int piece = 1; piece < bridge.pieces() - 1; piece++)
            sleeve(bridge.section(piece), bridge.section(piece+1));
        Direction low = bridge.last().getClockWise();
        sleeve(plane(low,-7), plane(low,7));
        for (var face : FACES) if (face.getAxis().isHorizontal()) {
            boolean raised = (high & bit(face)) != 0;
            double outer = raised ? 2.72 : 2.54;
            shoulder(face, 7, false, outer, 1.76, 2, 1.55, raised ? BRASS : RIM);
            band(face, 7, 7.65, outer, 1.76, raised ? COPPER : STEEL);
            band(face, 7.65, 8, outer, 1.76, INK);
            shoulder(face, 8, true, outer, 1.76, 2, 1.55, BLUE);
        }
    }

    void bonnet(Direction face) {
        // The two clean concentric lands are inset in the collar, not a
        // transparent capped pipe pretending to have a fifth connection.
        plate(face, 7.89, 2.02, INK);
        plate(face, 7.94, 1.51, STEEL);
        plate(face, 7.99, .7, RUST);
    }

    void gland(Direction side) {
        band(side,5.82,6.5,2.54,1.8,STEEL);
        shoulder(side,5.82,false,2.54,1.8,2.0,1.53,RIM);
        band(side,6.5,6.85,3.5,1.92,COPPER);
        shoulder(side,6.5,false,3.5,1.92,2.54,1.8,AMBER);
        band(side,6.85,7.48,3.5,1.92,BRASS);
        shoulder(side,7.48,true,3.5,1.92,3.12,1.8,RUST);
        band(side,7.48,8,3.12,1.8,INK);
        var front = plane(side,6.46);
        for (int i = 0; i < 4; i++, front = front.next()) {
            var normal = vector(side.getOpposite());
            quad(RUST,normal,front.at(-.44,2.64),front.at(.44,2.64),front.at(.44,3.40),front.at(-.44,3.40));
            var stud = front.along(normal,.045);
            quad(STUD,normal,stud.at(-.31,2.78),stud.at(.24,2.78),stud.at(.24,3.31),stud.at(-.31,3.31));
        }
    }

    /// The side glass sits two pixels inside the block. A sealing shoe touches
    /// both the glass and the gland, but only on the actual water face. The
    /// bottom is already flush. A top feed gets a short seat in the clear lid.
    void reservoir(Direction side) {
        if (side == Direction.DOWN) return;
        if (side == Direction.UP) {
            band(side,7.35,7.61,3.66,2.06,STEEL);
            shoulder(side,7.61,true,3.66,2.06,3.12,1.80,AMBER);
            band(side,7.61,8,3.12,1.80,INK);
            shoulder(side,7.35,false,3.66,2.06,1.86,1.40,BLUE);
            plate(side.getOpposite(),-7.32,1.88,INK);
            return;
        }
        band(side,6,6.38,3.70,2.05,BLUE);
        shoulder(side,6.38,true,3.70,2.05,3.28,1.86,RIM);
        band(side,6.38,6.73,3.28,1.86,INK);
        shoulder(side,6.73,true,3.28,1.86,2.58,1.79,COPPER);
        band(side,6.73,7.66,2.58,1.79,STEEL);
        shoulder(side,7.66,false,3.12,1.80,2.58,1.79,AMBER);
        band(side,7.66,8,3.12,1.80,INK);
        // Give the seal a real back when looking through the drained window.
        shoulder(side,5.98,false,3.70,2.05,1.86,1.40,STEEL);
        plate(side.getOpposite(),-5.95,1.88,INK);
        var back = plane(side.getOpposite(),-5.92);
        strip(back.along(back.u(),-.13),back.along(back.u(),.13),
                0,-1.70,0,1.70,vector(side.getOpposite()),RIM);
    }

    /// A recessed split grate, open from both sides. The four webs meet
    /// the glass rails above the bend instead of plating over the hole.
    void grate() {
        var up = Direction.UP;
        var top = plane(up,7.66);
        var base = plane(up,6.82);
        var above = vector(up);
        var below = vector(Direction.DOWN);
        double edge = 7.98, lip = 6.88, collar = 3.19;
        for (int i = 0; i < 4; i++, top = top.next(), base = base.next()) {
            quad(STEEL,above,top.at(-edge,edge),top.at(edge,edge),top.at(lip,lip),top.at(-lip,lip));
            quad(BLUE,below,base.at(-edge,edge),base.at(edge,edge),base.at(lip,lip),base.at(-lip,lip));
            strip(base,top,-edge,edge,edge,edge,top.v(),INK);
            strip(base,top,-lip,lip,lip,lip,top.v().scale(-1),BLUE);
            quad(i%2 == 0 ? STEEL : BLUE,above,top.at(-1.16,lip),top.at(1.16,lip),
                    top.at(.83,collar),top.at(-.83,collar));
            quad(BLUE,below,base.at(-1.16,lip),base.at(1.16,lip),base.at(.83,collar),base.at(-.83,collar));
            strip(base,top,-1.16,lip,-.83,collar,top.u().scale(-1),INK);
            strip(base,top,1.16,lip,.83,collar,top.u(),INK);
        }
        band(up,6.82,7.91,collar,1.93,INK);
        shoulder(up,6.82,false,collar,1.93,RAIL,WINDOW,BLUE);
        shoulder(up,7.91,true,collar,1.93,RAIL,WINDOW,RIM);
    }

    /// Steel clamp with a captive copper retainer. Only eligible world-grid sites receive one.
    void clamp(Direction axis) {
        // Each of the four copper dogs actually reaches the 3 px cradle.
        // The narrow web stays steel; a solid gold ring would read as cable.
        band(axis,-.80,-.45,2.55,1.82,INK);
        band(axis, .45, .80,2.55,1.82,INK);
        for (boolean positive : new boolean[]{false,true}) {
            shoulder(axis,positive ? .80 : -.80,positive,2.55,1.82,2.02,1.54,STEEL);
            shoulder(axis,positive ? .45 : -.45,positive,2.83,1.88,2.55,1.82,RIM);
        }
        band(axis,-.45,.45,2.83,1.88,STEEL);
        var a = plane(axis,-.45);
        var b = plane(axis,.45);
        for (int q = 0; q < 4; q++, a = a.next(), b = b.next()) {
            strip(a,b,-1.38,2.83,-1.14,3,a.v(),RUST);
            strip(a,b,-1.14,3,-.46,3,a.v(),COPPER);
            strip(a,b,-.46,3,.46,3,a.v(),BRASS);
            strip(a,b,.46,3,1.14,3,a.v(),COPPER);
            strip(a,b,1.14,3,1.38,2.83,a.v(),AMBER);
            quad(RUST,vector(axis.getOpposite()),a.at(-1.38,2.83),a.at(-1.14,3),
                    a.at(1.14,3),a.at(1.38,2.83));
            quad(AMBER,vector(axis),b.at(-1.38,2.83),b.at(-1.14,3),b.at(1.14,3),b.at(1.38,2.83));
        }
    }

    /// Only a few panes catch the sky. The little parallel score ends partway
    /// across the pane, so it cannot be mistaken for a joint between cells.
    void glint(Direction axis, boolean offset) {
        var face = plane(axis,0);
        var dir = vector(axis);
        for (int i = 0; i < 4; i++, face = face.next()) {
            var glass = face.along(face.v(),2.042);
            double start = (offset ? 1.25 : -3.2) + ((i & 1) == 0 ? .70 : 0);
            var base = glass.along(dir,start);
            var tip = base.along(dir,1.42);
            var bright = offset ? GLASS_LIP : GLEAM;
            quad(bright,face.v(),base.at(-1.29,0),base.along(dir,.46).at(-1.29,0),
                    tip.along(dir,.46).at(1.25,0),tip.at(1.25,0));
            quad(GLASS_LIP,face.v(),base.along(dir,1.03).at(-1.29,0),base.along(dir,1.31).at(-1.29,0),
                    base.along(dir,1.92).at(-.20,0),base.along(dir,1.64).at(-.20,0));
        }
    }
}
