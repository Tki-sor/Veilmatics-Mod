package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.*;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Builder;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.FaceUV;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Part;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.UV;
import io.github.tki_sor.veilmatics.server.PressCrossbarDrive;
import net.minecraft.resources.Identifier;

/// Assembled mechanical geometry, not a wall-clock animation. Local X is
/// the shaft, and the caller anchors only the actually selected fitting.
/// The open guard leaves the wheel, axle and separate eccentric readable.
public final class PortalPressDriveGeometry {
    private PortalPressDriveGeometry(){}
    public static final double WHEEL_RADIUS=PressCrossbarDrive.WHEEL_RADIUS;
    public static final double WHEEL_OUTWARD=PressCrossbarDrive.WHEEL_OUTWARD;
    public static final double PIN_X=.131, THROW=.20;
    private static final double HALF=.102;
    private static final int RIM_SIDES=24;
    private static final int TEXTURE=0xffffffff;
    private static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/hall_press_steel.png");

    private enum Surface {
        CAST(0,12),FACE(0,0),BRUSH(8,0),BORE(12,0),DARK_COPPER(0,4),COPPER(4,4);
        final int u,v;
        Surface(int u,int v){this.u=u;this.v=v;}
        UV pixel(double x,double y){return new UV((float)(u+.5+x*3)/16,(float)(v+.5+y*3)/16);}
        FaceUV face(double start,double end,boolean reverse){
            double v0=reverse?1:0,v1=1-v0;
            return new FaceUV(pixel(start,v0),pixel(end,v0),pixel(end,v1),pixel(start,v1));
        }
    }

    private record Metals(int dark,int frame,int iron,int tread,int light,int copper,int darkCopper){}
    private record Forms(Plan wheel,Plan guard,Plan cam){}
    private static final Forms STEEL=make(new Metals(0xff1b2e36,0xff29414b,0xff48616b,
                                                     0xff607a81,0xff8ca0a1,0xffb4784c,0xff805d46),true);
    private static final Forms GRAY=make(new Metals(0xff272a2a,0xff404747,0xff576363,
                                                    0xff707779,0xffa0a7a7,0xff8f8c85,0xff696561),false);

    public static Plan wheel(boolean gray){return (gray?GRAY:STEEL).wheel();}
    public static Plan guard(boolean gray){return (gray?GRAY:STEEL).guard();}
    public static Plan eccentric(boolean gray){return (gray?GRAY:STEEL).cam();}

    /// Point on the moving eccentric to which the real common link mounts.
    /// The eccentric plan has this point at the top when progress is zero.
    public static Point pin(double progress){
        return radial(PIN_X,THROW,Math.TAU*Math.clamp(progress,0,1));
    }

    private static Forms make(Metals m,boolean textured){
        var b=new Builder();
        var rim=textured?b.part("forged_ring_flywheel",WORKING,SHEET):b.part("forged_ring_flywheel",WORKING);
        band(rim,textured,m.dark(),Surface.CAST,-HALF,HALF,0,.568,.426,RIM_SIDES);
        band(rim,textured,m.tread(),Surface.BRUSH,-.108,-.082,0,.574,.488,RIM_SIDES);
        band(rim,textured,m.iron(),Surface.FACE,.082,.108,0,.574,.488,RIM_SIDES);
        band(rim,textured,m.darkCopper(),Surface.DARK_COPPER,-.086,-.071,0,.524,.505,RIM_SIDES);
        band(rim,textured,m.copper(),Surface.COPPER,.071,.086,0,.524,.505,RIM_SIDES);
        rim.finish();

        var hub=textured?b.part("keyed_hub",WORKING,SHEET):b.part("keyed_hub",WORKING);
        band(hub,textured,m.iron(),Surface.FACE,-.111,.112,0,.195,.087,16);
        band(hub,textured,m.darkCopper(),Surface.DARK_COPPER,-.109,-.076,0,.161,.089,12);
        band(hub,textured,m.copper(),Surface.COPPER,.076,.113,0,.161,.089,12);
        hub.finish();
        b.part("flywheel_keyway",WORKING).box(m.light(),-.110,.073,-.029,.112,.121,.029).finish();
        var spokes=b.part("five_heavy_casting_webs",WORKING);
        var fasteners=b.detail("flywheel_recessed_fasteners",WORKING);
        for(int i=0;i<5;i++){
            double a=Math.TAU*i/5;
            spokes.beam(m.dark(),radial(0,.142,a-.075),radial(0,.31,a+.04),.144,.134)
                .beam(m.iron(),radial(0,.286,a+.026),radial(0,.444,a+.095),.108,.108)
                .beam(m.tread(),radial(.039,.323,a+.05),radial(.039,.448,a+.095),.035,.037);
            var p=radial(.087,.386,a+.07);
            fasteners.tube(m.darkCopper(),p,p.plus(x(.023)),.028,.006,8,true,true);
        }
        spokes.finish();fasteners.finish();
        var teeth=b.detail("machined_outside_gear_teeth",WORKING);
        for(int i=0;i<RIM_SIDES;i++){
            double a=Math.TAU*i/RIM_SIDES;
            segment(teeth,m.tread(),-.055,.055,.566,WHEEL_RADIUS,a-.075,a+.075);
        }
        teeth.finish();

        var guard=new Builder();
        var collar=textured?guard.part("outer_shaft_thrust_collar",FRAME,SHEET):guard.part("outer_shaft_thrust_collar",FRAME);
        band(collar,textured,m.frame(),Surface.CAST,-.168,-.113,0,.187,.093,12);
        band(collar,textured,m.copper(),Surface.COPPER,-.159,-.143,0,.170,.095,12);
        collar.finish();
        var skin=textured?guard.part("open_top_only_gear_guard",COVER,SHEET):guard.part("open_top_only_gear_guard",COVER);
        for(int i=0;i<10;i++){
            double a=-.71+1.42*i/10;
            segment(skin,m.frame(),-.129,.130,.601,.627,a,a+.142,textured?Surface.CAST:null,i);
        }
        skin.finish();
        var cover=guard.part("guard_foot_and_seam",COVER);
        var stays=guard.part("fixed_guard_stays_behind_flywheel",FRAME);
        for(int side:new int[]{-1,1}){
            double a=side*.695;
            cover.beam(m.iron(),radial(-.132,.563,a),radial(-.132,.615,a),.078,.065)
                .beam(m.copper(),radial(-.126,.584,a),radial(.118,.611,a),.043,.047);
            // Back stays bridge the shroud to the fitted bearing without
            // reaching through the turning wheel or hiding its outer face.
            stays.beam(m.frame(),radial(-.224,.145,side*.24),radial(-.209,.401,side*.49),.081,.062)
                 .beam(m.iron(),radial(-.209,.396,side*.48),radial(-.201,.574,a),.074,.059)
                 .beam(m.darkCopper(),radial(-.204,.579,a),radial(-.142,.590,a),.045,.044);
        }
        stays.finish();cover.finish();

        var cam=new Builder();
        var disc=textured?cam.part("eccentric_disk_and_trimmed_boss",WORKING,SHEET):cam.part("eccentric_disk_and_trimmed_boss",WORKING);
        band(disc,textured,m.dark(),Surface.CAST,-.061,.076,0,.31,.087,18);
        band(disc,textured,m.iron(),Surface.FACE,.064,.091,0,.297,.119,18);
        band(disc,textured,m.darkCopper(),Surface.DARK_COPPER,.066,.109,THROW,.092,.044,12);
        band(disc,textured,m.copper(),Surface.COPPER,.108,.153,THROW,.079,.039,12);
        band(disc,textured,m.light(),Surface.BRUSH,.144,.166,THROW,.053,.022,10);
        disc.finish();
        cam.part("eccentric_counterweight_web",WORKING)
            .beam(m.frame(),new Point(.088,-.20,0),new Point(.088,.22,0),.102,.080).finish();
        return new Forms(b.build(),guard.build(),cam.build());
    }

    private static Point x(double x){return new Point(x,0,0);}
    private static Point radial(double x,double r,double angle){return new Point(x,r*Math.cos(angle),r*Math.sin(angle));}
    /// The existing 16x16 steel sheet is shared with the press. Repeat a
    /// small patch over two short sectors, not a stretched full texture
    /// around the entire ring. Inner faces use the actual dark bore patch.
    private static void band(Part part,boolean textured,int gray,Surface coat,double from,double to,
                             double centreY,double radius,double bore,int sectors){
        var centre=new Point(0,centreY,0);
        if(!textured){
            part.tube(gray,x(from).plus(centre),x(to).plus(centre),radius,bore,sectors,true,true);
            return;
        }
        for(int i=0;i<sectors;i++){
            double a=Math.PI*.5+Math.TAU*i/sectors,b=Math.PI*.5+Math.TAU*(i+1)/sectors;
            var lo=radial(from,radius,a).plus(centre);var lower=radial(from,radius,b).plus(centre);
            var hi=radial(to,radius,b).plus(centre);var upper=radial(to,radius,a).plus(centre);
            var il=radial(from,bore,a).plus(centre);var ib=radial(from,bore,b).plus(centre);
            var ih=radial(to,bore,b).plus(centre);var iu=radial(to,bore,a).plus(centre);
            double first=(i%2)*.5,next=first+.5;
            part.quad(TEXTURE,lo,lower,hi,upper,coat.face(first,next,false))
                .quad(TEXTURE,il,iu,ih,ib,new FaceUV(Surface.BORE.pixel(first,0),Surface.BORE.pixel(first,1),
                    Surface.BORE.pixel(next,1),Surface.BORE.pixel(next,0)))
                .quad(TEXTURE,lower,lo,il,ib,coat.face(next,first,true))
                .quad(TEXTURE,upper,hi,ih,iu,coat.face(first,next,true));
        }
    }
    private static void segment(Part p,int color,double left,double right,double inner,double radius,double a,double b){
        segment(p,color,left,right,inner,radius,a,b,null,0);
    }
    private static void segment(Part p,int color,double left,double right,double inner,double radius,double a,double b,
                                @org.jspecify.annotations.Nullable Surface paint,int sector){
        Point la=radial(left,radius,a),lb=radial(left,radius,b),ra=radial(right,radius,a),rb=radial(right,radius,b);
        Point lc=radial(left,inner,a),ld=radial(left,inner,b),rc=radial(right,inner,a),rd=radial(right,inner,b);
        if(paint==null){
            p.quad(color,la,lb,rb,ra).quad(color,lc,rc,rd,ld)
                .quad(color,la,lc,ld,lb).quad(color,ra,rb,rd,rc)
                .quad(color,la,ra,rc,lc).quad(color,lb,ld,rd,rb);
            return;
        }
        double begin=(sector%2)*.5,end=begin+.5;
        p.quad(TEXTURE,la,lb,rb,ra,paint.face(begin,end,false))
            .quad(TEXTURE,lc,rc,rd,ld,Surface.BORE.face(0,1,false))
            .quad(TEXTURE,la,lc,ld,lb,paint.face(0,1,false))
            .quad(TEXTURE,ra,rb,rd,rc,paint.face(begin,end,true))
            .quad(TEXTURE,la,ra,rc,lc,paint.face(0,1,false))
            .quad(TEXTURE,lb,ld,rd,rb,paint.face(0,1,false));
    }
}
