package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.PortalPressMotion;
import io.github.tki_sor.veilmatics.server.PressFlywheelProfile;
import net.minecraft.client.renderer.SubmitNodeCollector;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;

/// Working components of the open-throat press. The formed body supplies
/// exactly one physical side journal and an independent crank pocket for
/// each fitted station. A wider blank section gets only the common axle.
/// Poses are supplied by the same paid stroke as the workpieces.
final class CPressDriveGeometry {
    private CPressDriveGeometry(){}

    private record Metal(int deep,int shell,int iron,int wear,int burnished,int brown,int copper){}
    private record End(Plan bearing,Plan wheel){}
    private static final Metal STEEL=new Metal(0xff1b2e36,0xff29414b,0xff48616b,
            0xff607a81,0xff8ca0a1,0xff805d46,0xffb4784c);
    private static final Metal GRAY=new Metal(0xff292929,0xff3c3c3c,0xff525252,
            0xff747474,0xff9e9e9e,0xff696969,0xff848484);
    private static final End[][] ENDS=ends();
    private static final Plan[][] CAMS={makeCams(STEEL,false),makeCams(GRAY,true)};
    private static final Plan[] ART_CAM={cam(PortalPressMotion.radius(2),STEEL,false,true),
        cam(PortalPressMotion.radius(2),GRAY,true,true)};

    /// The caller locates the actual outside wheel center, with positive X
    /// pointing outwards. The same model mirrors around the built axle;
    /// no alternate prefab rotates or appears when an unused fitting is idle.
    static void end(PoseStack pose,SubmitNodeCollector out,double angleDegrees,Mode mode,
                    boolean gray,boolean detail,double top,int light){
        end(pose,out,PressFlywheelProfile.STANDARD,angleDegrees,mode,gray,detail,top,light);
    }

    static void end(PoseStack pose,SubmitNodeCollector out,PressFlywheelProfile profile,
                    double angleDegrees,Mode mode,boolean gray,boolean detail,double top,int light){
        var group=ENDS[profile.ordinal()][gray?1:0];
        MachineAssemblyView.world(pose,out,group.bearing(),mode,detail,top,light);
        PortalPressDriveCrown.rock(pose,out,group.wheel(),mode,detail,top,light,0,0,Math.toRadians(angleDegrees));
    }

    static void station(PoseStack pose,SubmitNodeCollector out,int span,double localBedY,double progress,
                        Mode mode,boolean gray,boolean detail,double top,int light){
        station(pose,out,span,localBedY,PressFlywheelProfile.STANDARD,progress,mode,gray,detail,top,light);
    }

    static void station(PoseStack pose,SubmitNodeCollector out,int span,double localBedY,PressFlywheelProfile profile,
                        double progress,Mode mode,boolean gray,boolean detail,double top,int light){
        var eccentric=span==2&&profile==PressFlywheelProfile.THICK_CAST?ART_CAM[gray?1:0]
            :CAMS[gray?1:0][span<=2?0:span==3?1:2];
        PortalPressDriveCrown.stationWithThrow(pose,out,span,localBedY,progress,mode,gray,detail,top,light,eccentric);
    }

    private static End[][] ends(){
        var profiles=PressFlywheelProfile.values();
        var out=new End[profiles.length][2];
        for(var profile:profiles){
            out[profile.ordinal()][0]=makeEnd(STEEL,false,profile);
            out[profile.ordinal()][1]=makeEnd(GRAY,true,profile);
        }
        return out;
    }

    private static End makeEnd(Metal m,boolean gray,PressFlywheelProfile profile){
        double r=profile.radius(),h=profile.halfThickness(),ratio=r/PressFlywheelProfile.STANDARD.radius();
        boolean standard=profile==PressFlywheelProfile.STANDARD;
        boolean art=profile==PressFlywheelProfile.THICK_CAST;
        double collar=standard?h+.039:Math.min(h+.039,profile.visibleEnd()),hubScale=1+(ratio-1)*.38;
        var b=new Builder();
        // A deep casting with true through-windows. The lighter steel at
        // its wearing edge outlines the disc from the ordinary 2.5D angle.
        // Warm metal is reserved for the loaded key and thrust bearing.
        var rim=b.part("c_press_heavy_flywheel_rim",Layer.WORKING);
        steppedRing(rim,m.shell(),art?m.iron():m.wear(),m.deep(),r,h,profile.rimDepth(),standard?24:32,art);
        rim.finish();
        var hub=b.part("c_press_broached_hub",Layer.WORKING);
        hub.tube(m.deep(),x(-h*.89),x(art?h-.061:h*.92),.194*hubScale,.069,16,true,true)
            .tube(m.iron(),x(-h),x(-h*.75),.167*hubScale,.069,16,true,true);
        if(art){
            // The bowl is hollow geometry, leaving both the real shaft and
            // a dark annulus visible around its nose. No bronze boss in
            // front of the near spokes.
            recessedHub(hub,m,h,hubScale);
            hub.tube(m.brown(),x(h-.054),x(h-.037),.101*hubScale,.069,16,true,true)
                .tube(m.wear(),x(h-.039),x(h-.031),.091,.069,16,true,true);
        }else{
            hub.tube(m.wear(),x(h*.68),x(h),.151*hubScale,.069,16,true,true)
                .tube(m.brown(),x(h+.003),x(collar),.104*hubScale,.066,12,true,true)
                .box(m.copper(),h-.010,.066,-.020,Math.min(h+.035,collar),.109*hubScale,.020);
        }
        hub.finish();
        var ribs=b.part("c_press_cast_radial_spokes",Layer.WORKING);
        int spokes=standard?5:6;
        for(int i=0;i<spokes;i++){
            double a=Math.TAU*i/spokes;
            // Heavy spokes narrow at the rim instead of a spoked gear decal.
            web(ribs,m.deep(),a,.135*hubScale,.253*hubScale,-.013,-.026,.081*hubScale,.061,-.079,.080);
            web(ribs,m.iron(),a,.246*hubScale,r-profile.rimDepth()+.014,-.026,.026,.062,.046,-.065,.058);
            web(ribs,m.wear(),a,.247*hubScale,r-profile.rimDepth()+.016,-.017,.021,.027,.017,.058,.078);
        }
        ribs.finish();
        if(art){
            // One real balancing slug straddles one spoke root at the
            // INNER edge of the rim. It is part of this moving plan, not
            // an illuminated ticker or a second independently spun mesh.
            var slug=b.part("c_press_single_rim_balance_mass",Layer.WORKING);
            double at=Math.TAU/6, inner=r-profile.rimDepth();
            int trim=gray?0xff929292:m.copper();
            web(slug,m.brown(),at,inner-.081,inner+.025,-.003,.013,.069,.062,-h+.031,h-.012);
            web(slug,trim,at,inner-.066,inner+.031,-.006,.010,.055,.048,h-.021,h-.004);
            slug.finish();
        }
        double mount=profile.outward();
        b.part("c_press_crown_through_journal",Layer.WORKING)
            .tube(m.iron(),x(-mount-.593),x(.50-mount),.066,0,12,true,true)
            .tube(m.wear(),x(-mount-.591),x(-mount-.518),.088,.066,12,true,true).finish();

        // Maintain a true gap off the inboard rotating face even when the
        // art sample carries the wider rim. Only the spindle crosses it.
        double fixedEnd=-h-.005;
        var fixed=new Builder();
        var side=fixed.part("c_press_split_outboard_bearing",Layer.FRAME);
        // The inboard register meets the actual end one block back. It
        // stays collinear with the turning spindle through a real bore.
        // No broad shroud cuts off the upper wheel or disguises the crank.
        side.tube(m.shell(),x(-mount-.572),x(-.341),.123,.071,12,true,true)
            .tube(m.iron(),x(-mount-.572),x(-mount-.497),.151,.073,12,true,true)
            .tube(m.iron(),x(-.356),x(fixedEnd-.024),.174,.070,12,true,true)
            .tube(m.brown(),x(fixedEnd-.025),x(fixedEnd),.138,.071,12,true,true)
            .box(m.shell(),-.484,-.179,-.196,-.294,-.119,.196)
            .box(m.deep(),-.506,-.118,-.272,-.355,.094,-.154)
            .box(m.deep(),-.506,-.118,.154,-.355,.094,.272)
            .box(m.iron(),-.536,.082,-.150,-.242,.157,.150)
            .box(m.wear(),-.301,.152,-.116,-.268,.168,.116).finish();
        var oil=fixed.detail("c_press_fixed_bearing_oiler",Layer.FRAME);
        oil.box(m.brown(),-.342,.153,-.030,-.296,.201,.030)
            .box(m.copper(),-.351,.200,-.036,-.290,.220,.036).finish();
        var plan=b.build();
        var wheel=finish(plan,gray);
        // Keep the same spindle, open windows and maximum swept radius as A.
        // Only the machined rim gets its own continuous, low-contrast unwrap.
        return new End(finish(fixed.build(),gray),art&&!gray?turnedWheel(wheel,r,h,profile.rimDepth()):wheel);
    }

    /// A cast wheel is turned on a lathe: its grain runs around the axle,
    /// not across each of the 32 individual mesh sectors like a tyre tread.
    /// Bake the ordinary parts untouched; reuse the existing press atlas.
    /// The only polished strip is the short bevel on the outboard face.
    private static Plan turnedWheel(Plan painted,double radius,double half,double depth){
        var b=new Builder();
        for(var part:painted.fragments()){
            boolean rim=part.name().equals("c_press_heavy_flywheel_rim");
            var texture=rim?PortalPressFinish.ART_SHEET:part.sheet();
            var dest=part.detail()?b.detail(part.name(),part.layer(),texture):b.part(part.name(),part.layer(),texture);
            for(int f=0;f<part.faces();f++){
                var pts=new Point[4];
                var tex=new UV[4];
                double minX=Double.POSITIVE_INFINITY,maxX=-minX,minR=radius,maxR=0;
                for(int v=0;v<4;v++){
                    var p=new Point(part.position(f,v,0),part.position(f,v,1),part.position(f,v,2));
                    pts[v]=p;tex[v]=new UV(part.u(f,v),part.v(f,v));
                    if(rim){
                        double r=Math.hypot(p.y(),p.z());
                        minX=Math.min(minX,p.x());maxX=Math.max(maxX,p.x());
                        minR=Math.min(minR,r);maxR=Math.max(maxR,r);
                    }
                }
                if(rim){
                    boolean bevel=minX>=half-.0131&&maxX-minX>.010&&minR>=radius-.029;
                    boolean bore=maxR<radius-depth+.001;
                    boolean cheek=maxR-minR>.09;
                    // Source swatches: quiet cast iron, worked steel, dark bore.
                    int row=bevel?8:bore?12:0;
                    for(int v=0;v<4;v++){
                        var p=pts[v];double r=Math.hypot(p.y(),p.z());
                        double t=cheek?(r-radius+depth)/depth:(p.x()+half)/(2*half);
                        // Both coordinates agree on a shared edge including
                        // the seam at 2pi. Brightness does not reset per quad.
                        tex[v]=new UV((float)((2+1.48*p.y()/r)/16),
                            (float)((row+.5+3*Math.clamp(t,0,1))/16));
                    }
                }
                dest.quad(part.color(f),pts[0],pts[1],pts[2],pts[3],new FaceUV(tex[0],tex[1],tex[2],tex[3]));
            }
            dest.finish();
        }
        return b.build();
    }

    private static Plan[] makeCams(Metal m,boolean gray){
        return new Plan[]{cam(PortalPressMotion.radius(2),m,gray),cam(PortalPressMotion.radius(3),m,gray),
            cam(PortalPressMotion.radius(4),m,gray)};
    }

    private static Plan cam(double r,Metal m,boolean gray){
        return cam(r,m,gray,false);
    }

    private static Plan cam(double r,Metal m,boolean gray,boolean art){
        var b=new Builder();
        var weld=b.part("c_press_trued_crank_webs",Layer.WORKING);
        for(var side:new int[]{-1,1}){
            double lo=side<0?-.141:.097,hi=side<0?-.097:.141;
            weld.tube(m.deep(),x(lo),x(hi),.139,.069,16,true,true);
            web(weld,m.iron(),0,.037,r-.019,0,0,.066,.052,lo,hi);
            weld.tube(m.wear(),new Point(lo,r,0),new Point(hi,r,0),.072,.042,14,true,true);
            var back=new Point(lo,-.076,0);
            weld.tube(m.shell(),back,new Point(hi,-.076,0),.096,.022,12,true,true);
        }
        weld.finish();
        var pin=b.part("c_press_visible_loaded_crank_pin",Layer.WORKING)
            .tube(m.brown(),new Point(-.164,r,0),new Point(.164,r,0),.041,0,14,true,true)
            .tube(m.copper(),new Point(art?-.161:-.165,r,0),new Point(-.136,r,0),.062,.015,12,true,true)
            .tube(m.copper(),new Point(.136,r,0),new Point(art?.161:.165,r,0),.062,.015,12,true,true);
        if(!art)pin.box(m.wear(),.144,r-.014,-.011,.165,r+.014,.011);
        if(art)pin.tube(m.burnished(),new Point(-.165,r,0),new Point(-.160,r,0),.047,.017,16,true,false)
            .tube(m.burnished(),new Point(.160,r,0),new Point(.165,r,0),.047,.017,16,false,true);
        pin.finish();
        return finish(b.build(),gray);
    }

    /// A single continuous stepped surface. The bore is a real aperture;
    /// the octagonal-looking worn shoulder is not an opaque solid wheel.
    private static void steppedRing(Part p,int cast,int worn,int bore,double r,double half,double depth,int sides,
                                    boolean art){
        double[][] profile=art?new double[][]{{-half,r-.033},{-half+.018,r-.007},{-half+.046,r},{half-.046,r},
            {half-.013,r-.005},{half,r-.028},{half,r-depth},{-half,r-depth}}
            :new double[][]{{-half,r-.046},{-half+.023,r-.009},{-half+.062,r},{half-.061,r},
            {half-.021,r-.008},{half,r-.040},{half,r-depth},{-half,r-depth}};
        // A narrow, non-emissive machined bevel, not bright paint around
        // the full wheel face. The wider outer land stays as cast metal.
        ringProfile(p,profile,new int[]{art?cast:worn,cast,cast,cast,worn,cast,bore,cast},sides);
    }

    private static void recessedHub(Part p,Metal m,double h,double scale){
        double[][] profile={{h-.061,.195*scale},{h-.008,.178*scale},{h-.005,.158*scale},
            {h-.034,.119*scale},{h-.054,.104*scale},{h-.056,.069},{h-.065,.069},{h-.065,.195*scale}};
        ringProfile(p,profile,new int[]{m.iron(),m.wear(),m.iron(),m.shell(),m.deep(),m.deep(),m.deep(),m.shell()},24);
    }

    private static void ringProfile(Part p,double[][] profile,int[] paint,int sides){
        for(int i=0;i<sides;i++){
            double a=Math.TAU*i/sides,z=Math.TAU*(i+1)/sides;
            for(int j=0;j<profile.length;j++){
                var first=profile[j];var next=profile[(j+1)%profile.length];
                p.quad(paint[j],polar(first[0],first[1],0,a),polar(first[0],first[1],0,z),
                    polar(next[0],next[1],0,z),polar(next[0],next[1],0,a));
            }
        }
    }

    private static void web(Part p,int color,double a,double r0,double r1,double c0,double c1,
                            double t0,double t1,double x0,double x1){
        var u=polar(x0,r0,c0-t0,a);var v=polar(x1,r0,c0-t0,a);
        var w=polar(x1,r0,c0+t0,a);var z=polar(x0,r0,c0+t0,a);
        var U=polar(x0,r1,c1-t1,a);var V=polar(x1,r1,c1-t1,a);
        var W=polar(x1,r1,c1+t1,a);var Z=polar(x0,r1,c1+t1,a);
        p.quad(color,u,v,w,z).quad(color,U,Z,W,V)
            .quad(color,u,U,V,v).quad(color,v,V,W,w)
            .quad(color,w,W,Z,z).quad(color,z,Z,U,u);
    }

    private static Plan finish(Plan plan,boolean gray){return gray?plan:PortalPressFinish.bake(plan);}
    private static Point x(double v){return new Point(v,0,0);}
    private static Point polar(double x,double r,double t,double a){
        return new Point(x,r*Math.cos(a)-t*Math.sin(a),r*Math.sin(a)+t*Math.cos(a));
    }
}
