package io.github.tki_sor.veilmatics.client;

import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;

/// Plate, oil-dark cast iron, and journal bronze share the actual loose
/// part sheet. A long casting repeats texels, not end caps or rivets.
final class PortalPressFinish {
    private PortalPressFinish() {}
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/hall_press_steel.png");
    static final Identifier ART_SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/compact_press_cast.png");
    private static final int WHITE=0xffffffff;
    private static final double TILE=.50;

    private enum Metal {
        BLACK(12,0), SHADOW(0,12), IRON(0,0), WORN(0,8), EDGE(8,0), COPPER(4,4), OLD_COPPER(0,4);
        final UV low,high;
        Metal(int x,int y){
            low=new UV((x+.5f)/16,(y+.5f)/16);
            high=new UV((x+3.5f)/16,(y+3.5f)/16);
        }
        FaceUV square(boolean alongV,boolean flipU,boolean flipV){
            float a=flipU?high.u():low.u(),b=flipU?low.u():high.u();
            float c=flipV?high.v():low.v(),d=flipV?low.v():high.v();
            return alongV?new FaceUV(new UV(a,c),new UV(a,d),new UV(b,d),new UV(b,c))
                         :new FaceUV(new UV(a,c),new UV(b,c),new UV(b,d),new UV(a,d));
        }
    }
    private static Metal metal(int color){
        return switch(color){
            case 0xff1b2e36 -> Metal.BLACK;
            case 0xff29414b -> Metal.SHADOW;
            case 0xff48616b -> Metal.IRON;
            case 0xff607a81 -> Metal.WORN;
            case 0xff8ca0a1,0xffa7b6b6 -> Metal.EDGE;
            case 0xffb4784c -> Metal.COPPER;
            case 0xff805d46 -> Metal.OLD_COPPER;
            default -> throw new IllegalArgumentException("Unknown portal casting finish "+Integer.toHexString(color));
        };
    }

    /// This work happens once per accepted geometry, never at animation rate.
    /// Only coplanar faces are split; outlines, joins and swept size are intact.
    static Plan bake(Plan body){return bake(body,SHEET);}
    static Plan bake(Plan body,Identifier sheet){
        var builder=new Builder();
        for(var piece:body.fragments()){
            var target=piece.detail()?builder.detail(piece.name(),piece.layer(),sheet)
                                     :builder.part(piece.name(),piece.layer(),sheet);
            for(int i=0;i<piece.faces();i++){
                var a=point(piece,i,0);var b=point(piece,i,1);var c=point(piece,i,2);var d=point(piece,i,3);
                var finish=metal(piece.color(i));
                // A little less light across the well-oiled center of a flat
                // die keeps the raw ingot readable against its working face.
                boolean oiled=piece.name().equals("portal_press_lower_flat_die")&&finish==Metal.EDGE;
                int tint=oiled?0xffa0b9bf:WHITE;
                double uSpan=span(a,b,d,c),vSpan=span(a,d,b,c);
                int columns=pieces(uSpan),rows=pieces(vSpan);
                // The original atlas has little variation along its U grain.
                // Put that grain along the long casting; repeating the atlas's
                // cross-shading down its length reads as false separate blocks.
                boolean alongV=vSpan>uSpan;
                for(int y=0;y<rows;y++){
                    double v0=y/(double)rows,v1=(y+1)/(double)rows;
                    var topLeft=between(a,d,v0);var topRight=between(b,c,v0);
                    var bottomLeft=between(a,d,v1);var bottomRight=between(b,c,v1);
                    for(int x=0;x<columns;x++){
                        double u0=x/(double)columns,u1=(x+1)/(double)columns;
                        target.quad(tint,between(topLeft,topRight,u0),between(topLeft,topRight,u1),
                            between(bottomLeft,bottomRight,u1),between(bottomLeft,bottomRight,u0),
                            finish.square(alongV,((alongV?y:x)&1)!=0,((alongV?x:y)&1)!=0));
                    }
                }
            }
            target.finish();
        }
        return builder.build();
    }
    private static double span(Point a,Point b,Point c,Point d){
        return Math.sqrt(Math.max(b.minus(a).lengthSquared(),d.minus(c).lengthSquared()));
    }
    private static int pieces(double length){
        return Math.max(1,(int)Math.ceil(length/TILE));
    }
    private static Point point(Fragment p,int face,int vertex){
        return new Point(p.position(face,vertex,0),p.position(face,vertex,1),p.position(face,vertex,2));
    }
    private static Point between(Point a,Point b,double step){
        return a.plus(b.minus(a).times(step));
    }
}
