package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.ArrayList;
import java.util.List;

import static io.github.tki_sor.veilmatics.client.SeatCasting.Finish.*;

/// Equipment-side end plates. Units are 1/16 of a block, seen looking down on
/// a north-facing machine. Keep clear of the turbine, the crank slide and the
/// pass-through billet; the pipe's retaining flange ends on the other side.
final class SeatCasting {
    enum Mill { CELL, BOILER, FURNACE, PUMP, RELAY, QUENCH, LADLE, RIFFLE, SOLAR, THROTTLE, DRUM, ANALYZER, RETORT, PLATING, REFLUX }
    enum Finish { IRON, BLACK, BRASS, TEAL }
    record Piece(float x, float y, float z, float w, float h, float d, Finish finish, boolean detail) {
        Piece turn() {
            return new Piece(16-z-d, y, x, d, h, w, finish, detail);
        }
        Piece mirrorDepth() {
            return new Piece(x, y, 16-z-d, w, h, d, finish, detail);
        }

        /// Exclude fully covered faces at bake time, not at every frame.
        boolean covered(int plane, List<Piece> cast) {
            boolean xPlane = plane == 4 || plane == 5;
            boolean yPlane = plane < 2;
            float a = xPlane ? x : yPlane ? y : z;
            float b = xPlane ? x+w : yPlane ? y+h : z+d;
            float mid = (plane & 1) == 0 ? a-.001f : b+.001f;
            for (var q : cast) {
                if (q == this) continue;
                if (xPlane ? q.x > mid || q.x+q.w < mid : !spans(q.x, q.w, x, w)) continue;
                if (yPlane ? q.y > mid || q.y+q.h < mid : !spans(q.y, q.h, y, h)) continue;
                if (yPlane || xPlane ? !spans(q.z, q.d, z, d) : q.z > mid || q.z+q.d < mid) continue;
                return true;
            }
            return false;
        }
        private static boolean spans(float q, float qw, float p, float pw) {
            return q <= p+.0001f && q+qw >= p+pw-.0001f;
        }
    }

    private SeatCasting() {}

    static List<Piece> pieces(Mill mill, Port face) {
        if (face == Port.DOWN) return List.of(); // The machine foot is flush.
        if (mill == Mill.ANALYZER) return List.of();
        if (mill == Mill.CELL) return CellSocket.pieces(face);
        if (mill == Mill.THROTTLE || mill == Mill.DRUM) return pressure(mill,face);
        if (mill == Mill.RIFFLE) return riffle(face);
        if (mill == Mill.RETORT || mill == Mill.PLATING || mill == Mill.REFLUX) return wetBench(mill,face);
        if (mill == Mill.SOLAR) return solar(face);
        var cast = new ArrayList<Piece>();
        if (mill == Mill.BOILER) boiler(cast, face);
        else if (mill == Mill.PUMP) pump(cast, face);
        else if (mill == Mill.RELAY) relay(cast, face);
        else if (mill == Mill.LADLE && face == Port.UP) {
            // The sleeve is carried on a yoke, not suspended on the moving bowl.
            cast.add(new Piece(5.42f,15.47f,5.42f,5.16f,.49f,5.16f,BLACK,false));
            cast.add(new Piece(5.88f,15.12f,5.88f,4.24f,.35f,4.24f,BRASS,true));
            cast.add(new Piece(2.2f,14.97f,7.1f,11.6f,.4f,1.8f,IRON,false));
            cast.add(new Piece(2.2f,13.75f,7.1f,1.16f,1.22f,1.8f,BLACK,false));
            cast.add(new Piece(12.64f,13.75f,7.1f,1.16f,1.22f,1.8f,BLACK,false));
        }
        else if (mill == Mill.QUENCH || mill == Mill.LADLE) quench(cast, face);
        else furnace(cast, face);
        return List.copyOf(cast);
    }

    /// The cable ends at the block boundary. Bridge recessed metalwork
    /// without running a wire through a flywheel, a gauge or the cell bath.
    static List<Piece> terminal(Mill mill, Port face) {
        if (face == Port.DOWN || mill == Mill.LADLE || mill == Mill.FURNACE || mill == Mill.DRUM) return List.of();
        if (mill == Mill.ANALYZER) {
            if (face == Port.UP) return List.of();
            // An insulated shoe above the foot, never over the travelling specimen.
            var shoe = new Piece(6,6,.04f,4,4,1.3f,BLACK,false);
            var lug = new Piece(6.53f,3.20f,.28f,2.94f,2.8f,1.02f,IRON,false);
            var strip = new Piece(6.89f,4.25f,.2f,2.22f,.75f,.08f,BRASS,true);
            for (int i=0; i<face.ordinal(); i++) {
                shoe = shoe.turn();
                lug = lug.turn();
                strip = strip.turn();
            }
            return List.of(shoe, lug, strip);
        }
        if (mill == Mill.CELL && face == Port.UP) {
            // Over the rectifier, not under the moving electrodes.
            return List.of(new Piece(6.25f,15.22f,6.08f,3.5f,.74f,3.84f,BLACK,false),
                    new Piece(6.81f,14.82f,7.24f,2.38f,.4f,4.31f,IRON,false));
        }
        if (mill == Mill.BOILER && (face == Port.FRONT || face == Port.REAR)) {
            var sleeve = new Piece(5.96f,5.98f,.04f,4.08f,4.04f,1.46f,BLACK,false);
            var lug = new Piece(7.61f,6.44f,1.5f,2.94f,3.12f,1.89f,IRON,false);
            return face == Port.FRONT ? List.of(sleeve, lug) : List.of(sleeve.mirrorDepth(), lug.mirrorDepth());
        }
        if (mill == Mill.CELL || mill == Mill.BOILER && (face == Port.LEFT || face == Port.RIGHT)) {
            float inset = switch (face) {
                case FRONT, REAR -> 1.2f;
                case LEFT -> mill == Mill.BOILER ? 1 : .59f;
                default -> mill == Mill.BOILER ? .5f : .59f;
            };
            var shoe = new Piece(6.07f,6.06f,.04f,3.86f,3.88f,inset-.04f,BLACK,false);
            for (int i=0; i<face.ordinal(); i++) shoe = shoe.turn();
            if (face == Port.REAR)
                return List.of(shoe,new Piece(6.58f,7.17f,10.8f,2.84f,1.96f,4,IRON,false));
            return List.of(shoe);
        }
        // Pumps and thermal columns share the fixed mounting plate, never
        // a water spout or a turquoise fill mark.
        return pieces(mill, face).stream().filter(p -> p.finish != TEAL).toList();
    }

    /// Feed the retort below its glazed drum and the bath through the fixed
    /// rim, not the moving clamp. A top supply bridges to the rear manifold.
    private static List<Piece> wetBench(Mill mill, Port face) {
        if (face == Port.UP) {
            var sleeve = new Piece(6.04f,15.33f,6.04f,3.92f,.63f,3.92f,BLACK,false);
            if (mill == Mill.REFLUX) return List.of(sleeve,
                    new Piece(6.97f,14.58f,6.97f,2.06f,.75f,2.06f,IRON,false));
            if (mill == Mill.RETORT) return List.of(sleeve,
                    new Piece(6.71f,14.27f,6.71f,2.58f,1.06f,2.58f,IRON,false),
                    new Piece(7.05f,14.27f,9.29f,1.90f,.95f,2.82f,BRASS,false));
            return List.of(sleeve,
                    new Piece(6.77f,14.35f,6.77f,2.46f,.98f,2.46f,IRON,false),
                    new Piece(7.18f,14.35f,9.23f,1.64f,.72f,1.79f,BRASS,false));
        }
        float reach = mill == Mill.REFLUX ? 1.55f
                : mill == Mill.PLATING ? (face == Port.REAR ? 1.36f : 1.12f)
                : face == Port.FRONT ? 2.91f : .85f;
        var gland = new Piece(6.05f,6.04f,.04f,3.90f,3.92f,.72f,BLACK,false);
        var neck = new Piece(6.61f,6.09f,.76f,2.78f,3.30f,reach-.76f,IRON,false);
        var stripe = new Piece(7.05f,9.96f,.20f,1.90f,.17f,.40f,TEAL,true);
        for (int i=0; i<face.ordinal(); ++i) {
            gland = gland.turn();
            neck = neck.turn();
            stripe = stripe.turn();
        }
        return List.of(gland, neck, stripe);
    }

    /// A high feed hangs from the fixed wash header, between the two trip tabs.
    /// At the low end, both cheeks clear the two drains and the pilot between them.
    private static List<Piece> riffle(Port face) {
        return switch (face) {
            case UP -> List.of(
                    new Piece(5.94f,15.38f,5.94f,4.12f,.58f,4.12f,BLACK,false),
                    new Piece(6.81f,13.66f,6.87f,2.38f,1.72f,2.26f,IRON,false),
                    new Piece(6.81f,13.66f,9.13f,2.38f,1.29f,4.91f,IRON,false),
                    new Piece(7.42f,12.75f,12.94f,1.16f,.91f,1.10f,BRASS,true));
            case FRONT -> List.of(
                    new Piece(6.54f,4.25f,.34f,.70f,3.49f,1.12f,IRON,false),
                    new Piece(8.76f,4.25f,.34f,.70f,3.49f,1.12f,IRON,false),
                    new Piece(6.21f,7.74f,.04f,3.58f,1.44f,1.53f,BLACK,false));
            case REAR -> List.of(new Piece(5.95f,6.1f,15.5f,4.1f,3.8f,.46f,BLACK,false));
            case RIGHT, LEFT -> {
                boolean left = face == Port.LEFT;
                yield List.of(new Piece(left ? .04f : 15.75f,5.97f,6,.21f,4.03f,4,BLACK,false),
                        new Piece(left ? .25f : 15.5f,5.97f,6,.25f,2.03f,2.25f,IRON,false));
            }
            case DOWN -> List.of();
        };
    }

    /// The two side faces carry a gauge and a spinning armature. Meet only
    /// the ceramic guides and the upper sill; the other faces already sit flush.
    private static List<Piece> solar(Port face) {
        return switch (face) {
            case LEFT -> List.of(new Piece(.04f,6.08f,5.71f,.36f,3.84f,.54f,BLACK,false),
                    new Piece(.04f,6.08f,9.75f,.36f,3.84f,.54f,BLACK,false));
            case RIGHT -> List.of(new Piece(15.4f,9.83f,6.34f,.56f,.62f,3.32f,IRON,false));
            default -> List.of();
        };
    }

    /// Either medium may arrive here. The boot ends on the inset receiver;
    /// both concentric windows stay clear, even on a shared or rotated port.
    private static void quench(List<Piece> cast, Port face) {
        if (face == Port.UP) {
            cast.add(new Piece(6.64f,14.25f,6.64f,2.72f,.86f,2.72f,IRON,false));
            cast.add(new Piece(5.94f,15.11f,5.94f,4.12f,.37f,4.12f,BRASS,true));
            cast.add(new Piece(5.4f,15.48f,5.4f,5.2f,.48f,5.2f,BLACK,false));
        } else {
            cast.add(new Piece(5.53f,5.53f,.04f,4.94f,4.94f,.46f,BLACK,false));
            cast.add(new Piece(5.87f,5.87f,.5f,4.26f,4.26f,.44f,BRASS,true));
            cast.add(new Piece(6.29f,6.29f,.94f,3.42f,3.42f,.56f,IRON,false));
            for (int i=0; i<face.ordinal(); i++) cast.replaceAll(Piece::turn);
        }
    }

    /// The upper neck arches around the two journals, leaving the gear glass
    /// and the three-position rack clear. Lower outlets are flush in the foot.
    private static void relay(List<Piece> cast, Port face) {
        if (face == Port.UP) {
            cast.add(new Piece(5.38f,15.36f,5.38f,5.24f,.6f,5.24f,BLACK,false));
            cast.add(new Piece(5.91f,14.88f,5.91f,4.18f,.49f,4.18f,BRASS,true));
            cast.add(new Piece(6.32f,14.02f,6.58f,3.36f,.94f,6.32f,IRON,false));
            cast.add(new Piece(6.62f,11.78f,12.07f,2.76f,2.37f,1.34f,BLACK,false));
            cast.add(new Piece(6.42f,13.29f,11.86f,3.16f,.45f,1.75f,BRASS,true));
        } else {
            cast.add(new Piece(5.22f,5.22f,.04f,5.56f,5.56f,.50f,BLACK,false));
            cast.add(new Piece(5.61f,5.61f,.54f,4.78f,4.78f,.52f,BRASS,true));
            cast.add(new Piece(6.31f,6.31f,1.06f,3.38f,3.38f,1.12f,IRON,false));
            for (int i=0; i<face.ordinal(); i++) cast.replaceAll(Piece::turn);
        }
    }

    /// The delivery head shares the same check valve in all six configurations.
    /// The sockets sit outside the swept volume of the eccentric, not on its axle.
    private static void pump(List<Piece> cast, Port face) {
        if (face == Port.UP) {
            // Bridge over the rim, attaching behind the fixed shaft bracket.
            cast.add(new Piece(5.38f,15.36f,5.38f,5.24f,.6f,5.24f,BLACK,false));
            cast.add(new Piece(5.91f,14.91f,5.91f,4.18f,.47f,4.18f,BRASS,true));
            cast.add(new Piece(6.24f,14.77f,7.18f,3.52f,.53f,5.01f,IRON,false));
            cast.add(new Piece(7.76f,6.71f,10.75f,2.03f,8.09f,2.08f,IRON,false));
            cast.add(new Piece(7.6f,13.78f,10.59f,2.35f,.45f,2.4f,BRASS,true));
        } else if (face == Port.FRONT || face == Port.REAR) {
            cast.add(new Piece(5.21f,5.21f,.04f,5.58f,5.58f,.55f,BLACK,false));
            cast.add(new Piece(5.63f,5.63f,.56f,4.74f,4.74f,.57f,BRASS,true));
            cast.add(new Piece(6.39f,6.39f,1.12f,3.22f,3.22f,1.2f,IRON,false));
            cast.add(new Piece(6.91f,9.43f,1.14f,2.18f,.33f,.55f,TEAL,true));
            if (face == Port.REAR) cast.replaceAll(Piece::mirrorDepth);
        } else if (face == Port.LEFT) {
            // Slide back around the wheel. Only the narrow seal is near its rim.
            cast.add(new Piece(.04f,5.49f,5.49f,.54f,5.02f,5.02f,BLACK,false));
            cast.add(new Piece(.12f,6.36f,9.74f,.63f,3.28f,2.81f,BRASS,true));
            cast.add(new Piece(.37f,6.54f,10.65f,2.92f,2.91f,2.64f,IRON,false));
            cast.add(new Piece(1.58f,5.52f,10.99f,1.41f,1.39f,1.83f,IRON,false));
        } else if (face == Port.RIGHT) {
            cast.add(new Piece(15.37f,5.37f,5.37f,.59f,5.26f,5.26f,BLACK,false));
            cast.add(new Piece(14.79f,5.94f,5.94f,.61f,4.12f,4.12f,BRASS,true));
            cast.add(new Piece(14.27f,6.83f,6.72f,.57f,2.34f,2.56f,IRON,false));
            cast.add(new Piece(14.48f,8.89f,7.24f,.37f,.47f,1.52f,TEAL,true));
        }
    }

    /// The drum's moving crown and the turbine blades cannot carry a pipe.
    /// Seat the side brackets on the plinth or the stationary rear manifold.
    private static List<Piece> pressure(Mill mill, Port face) {
        boolean drum = mill == Mill.DRUM;
        if (face == Port.UP) {
            if (drum) return List.of();
            return List.of(new Piece(4.97f,15.32f,4.97f,6.06f,.64f,6.06f,BLACK,false),
                    new Piece(6.23f,13.89f,6.34f,3.54f,1.43f,3.32f,IRON,false),
                    new Piece(6.68f,13.89f,9.66f,2.64f,1.09f,2.46f,BRASS,false));
        }
        var plate = new Piece(4.97f,4.97f,.04f,6.06f,6.06f,.58f,BLACK,false);
        if (face == Port.REAR) {
            if (!drum) return List.of();
            return List.of(plate.mirrorDepth(), new Piece(5.62f,5.76f,14.82f,4.76f,4.48f,.56f,IRON,false));
        }
        if (face == Port.FRONT) {
            if (!drum) return List.of(plate);
            return List.of(plate, new Piece(6.2f,6.32f,.62f,3.6f,3.36f,.82f,IRON,false),
                    new Piece(2.50f,7.04f,.76f,3.7f,1.92f,1.47f,BRASS,false));
        }
        var ring = new Piece(.62f,6.11f,6.18f,1.66f,3.78f,3.64f,IRON,false);
        var side = plate.turn().turn().turn();
        var brace = drum
                ? new Piece(1.07f,3.60f,6.63f,1.74f,2.51f,2.74f,BRASS,false)
                : new Piece(1.16f,7.58f,9.82f,1.17f,1.78f,2.44f,BRASS,false);
        var pieces = new ArrayList<>(List.of(side,ring,brace));
        if (!drum) pieces.add(new Piece(2.33f,7.68f,11.53f,1.01f,1.58f,.68f,IRON,false));
        if (face == Port.RIGHT)
            pieces.replaceAll(p -> new Piece(16-p.x-p.w,p.y,p.z,p.w,p.h,p.d,p.finish,p.detail));
        return List.copyOf(pieces);
    }

    private static void boiler(List<Piece> cast, Port face) {
        if (face == Port.UP) {
            // The sloping crossover rises behind this seat. Anchor the
            // down leg to the front ledge of the stationary pressure shell.
            cast.add(new Piece(5.82f,15.43f,5.75f,4.36f,.53f,3.09f,BLACK,false));
            cast.add(new Piece(6.82f,14.52f,5.62f,3.88f,.91f,1.55f,IRON,false));
            cast.add(new Piece(9.11f,12.72f,5.59f,1.59f,1.80f,1.56f,IRON,false));
            cast.add(new Piece(8.96f,13.61f,5.42f,1.93f,.44f,1.77f,BRASS,true));
            return;
        }
        if (face == Port.FRONT || face == Port.REAR) {
            // The shaft sweeps x=.62..7.38. Approach the cylinder with a dog-leg
            // instead of passing the feed through the flywheel or sight glass.
            cast.add(new Piece(4.28f,5.61f,.04f,6.55f,4.78f,.68f,IRON,false));
            cast.add(new Piece(5.34f,4.29f,.04f,5.25f,1.32f,.68f,BLACK,false));
            cast.add(new Piece(5.34f,10.39f,.04f,5.25f,1.31f,.68f,IRON,false));
            cast.add(new Piece(5.84f,6.21f,.64f,4.58f,3.74f,1.42f,BLACK,false));
            cast.add(new Piece(7.69f,6.35f,1.96f,2.64f,3.28f,1.78f,IRON,false));
            cast.add(new Piece(7.56f,6.2f,2.18f,2.91f,3.57f,.44f,BRASS,true));
            cast.add(new Piece(6.33f,9.88f,.72f,3.35f,.51f,.84f,TEAL,true));
            if (face == Port.REAR) cast.replaceAll(Piece::mirrorDepth);
            return;
        }
        // Ears and cheeks sit between the cast iron ribs. The left inlet
        // crosses over the armature rather than ending at a generator coil.
        cast.add(new Piece(.04f,5.46f,4.36f,.75f,5.08f,7.28f,IRON,false));
        cast.add(new Piece(.04f,4.19f,5.13f,.75f,1.27f,5.74f,BLACK,false));
        cast.add(new Piece(.04f,10.54f,5.13f,.75f,1.27f,5.74f,IRON,false));
        cast.add(new Piece(.79f,10.64f,6.58f,.92f,.74f,2.84f,TEAL,true));
        if (face == Port.RIGHT) {
            cast.replaceAll(p -> new Piece(16-p.x-p.w,p.y,p.z,p.w,p.h,p.d,p.finish,p.detail));
            return;
        }
        cast.add(new Piece(.69f,7.91f,5.33f,1.75f,3.81f,1.94f,IRON,false));
        cast.add(new Piece(1.11f,10.63f,5.04f,7.61f,1.42f,1.64f,IRON,false));
        cast.add(new Piece(2.47f,10.56f,4.88f,.75f,1.62f,1.96f,BRASS,true));
        cast.add(new Piece(6.11f,10.56f,4.88f,.75f,1.62f,1.96f,BRASS,true));
    }

    private static void furnace(List<Piece> cast, Port face) {
        if (face == Port.UP) {
            // The rails and hot induction yokes need their full clear stroke.
            cast.add(new Piece(5.31f,15.7f,5.38f,5.38f,.26f,5.24f,BLACK,false));
            cast.add(new Piece(6.17f,12.39f,8.88f,3.66f,3.35f,1.44f,IRON,false));
            cast.add(new Piece(5.86f,15.12f,8.74f,4.28f,.52f,1.72f,BRASS,true));
            cast.add(new Piece(6.96f,12.1f,8.98f,2.08f,.37f,1.24f,TEAL,true));
        } else if (face == Port.FRONT || face == Port.REAR) {
            // Outlet gate rises to 11.97. Fold the lip underneath instead of
            // laying a solid bar across the moving plate.
            cast.add(new Piece(4.28f,7.9f,.04f,7.44f,1.16f,.72f,IRON,false));
            cast.add(new Piece(3.46f,8.56f,.04f,.67f,2.43f,.42f,BLACK,false));
            cast.add(new Piece(11.87f,8.56f,.04f,.67f,2.43f,.42f,BLACK,false));
            cast.add(new Piece(4.12f,10.71f,.04f,7.76f,.94f,.37f,IRON,false));
            cast.add(new Piece(6.57f,11.64f,.06f,2.86f,.37f,.34f,TEAL,true));
            if (face == Port.REAR) cast.replaceAll(Piece::mirrorDepth);
        } else {
            // The thick sidewall is flush to y=11.5. Only a low bolted
            // shoulder protrudes above it; the volume gauge remains free.
            cast.add(new Piece(.04f,9.25f,4.52f,.54f,2.64f,6.96f,IRON,false));
            cast.add(new Piece(.04f,11.89f,5.4f,.61f,.42f,4.93f,BLACK,false));
            cast.add(new Piece(.16f,12.31f,6.19f,.84f,.37f,1.63f,TEAL,true));
            cast.add(new Piece(.14f,12.31f,8.86f,.55f,.34f,.54f,BRASS,true));
            if (face == Port.RIGHT)
                cast.replaceAll(p -> new Piece(16-p.x-p.w,p.y,p.z,p.w,p.h,p.d,p.finish,p.detail));
        }
    }
}
