package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Builder;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Part;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import io.github.tki_sor.veilmatics.server.PortalPressFrameProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.AABB;

/// Continuous native silhouettes for a formed portal press. X follows the
/// actual crown from its left to its right column, Z crosses the die bed,
/// and Y is up. Fixed meshes use the measured positions; the single slide
/// is translated by the controller's real paid lower edge for the stroke.
///
/// Nothing here discovers blocks, counts badges or chooses a recipe. The
/// accepted die pair list may be empty, off-center or anywhere on the bed.
public final class PortalPressRamGeometry {
    private PortalPressRamGeometry() {}

    public static final double POST_INNER=.25, SHOE_CLEARANCE=1/64., SLIDE_HEIGHT=.625;
    public static final double PIN_Y=.547, CONTACT_Y=1.15, DIE_REACH=.72, BED_ROLL_Y=7/16.;
    private static final double HALF_DEPTH=11/32.;
    private static final double GUIDE_RAIL_END=.10;

    public enum Tool { FLAT, CROWN }

    /// Both pieces of an accepted pair are aligned to the same real point.
    /// An unmatched upper tool or an empty extension is not a seat.
    public record Die(double x,double z,Tool tool) {
        public Die {
            if(!Double.isFinite(x)||!Double.isFinite(z)||tool==null)throw new IllegalArgumentException("Invalid press die");
        }
    }

    /// Retained temporarily while the old call site moves to the same
    /// per-station survey. The actual pin shape now follows every real die.
    @Deprecated(forRemoval=true)
    public record RodPin(double x,double z) {}

    public record Survey(double leftPost,double rightPost,double bedY,double crownY,double axisZ,
                         List<Die> dies,List<Double> journals) {
        public Survey(double leftPost,double rightPost,double bedY,double crownY,double axisZ,List<Die> dies){
            this(leftPost,rightPost,bedY,crownY,axisZ,dies,List.of());
        }
        @Deprecated(forRemoval=true)
        public Survey(double leftPost,double rightPost,double bedY,double crownY,double axisZ,List<Die> dies,RodPin unused){
            this(leftPost,rightPost,bedY,crownY,axisZ,dies,List.of());
        }
        public Survey {
            if(!Double.isFinite(leftPost)||!Double.isFinite(rightPost)||!Double.isFinite(bedY)
                    ||!Double.isFinite(crownY)||!Double.isFinite(axisZ)
                    ||rightPost-leftPost<1.5||crownY-bedY<3)
                throw new IllegalArgumentException("A press needs separated real columns and a usable stroke");
            dies=dies.stream().distinct().sorted(Comparator.comparingDouble(Die::x).thenComparingDouble(Die::z)).toList();
            journals=journals.stream().distinct().sorted().toList();
        }
        public double leftShoe(){return leftPost+POST_INNER+SHOE_CLEARANCE;}
        public double rightShoe(){return rightPost-POST_INNER-SHOE_CLEARANCE;}
        public double contactY(){return bedY+CONTACT_Y;}
    }

    public record Forms(Plan foundation,Plan crown,Plan guides,Plan lowerTools,Plan slider,Plan upperTools) {}

    private record Metals(int black,int shadow,int iron,int worn,int edge,int bronze,int bronzeDark,int punch) {}
    private static final Metals PRODUCTION=new Metals(0xff1b2e36,0xff29414b,0xff48616b,
            0xff607a81,0xff8ca0a1,0xffb4784c,0xff805d46,0xffa7b6b6);
    private static final Metals GRAY=new Metals(0xff272a2a,0xff404747,0xff576363,
            0xff707779,0xffa0a7a7,0xff8f8c85,0xff696561,0xffbbc3c2);

    public static Forms build(Survey shape){return build(shape,false);}
    public static Forms build(Survey s,boolean grey){
        var pal=grey?GRAY:PRODUCTION;
        var base=new Builder();var crown=new Builder();var guide=new Builder();
        var diesLower=new Builder();var slider=new Builder();var diesUpper=new Builder();
        foundation(s,base,pal);
        crown(s,crown,pal);
        for(boolean right:new boolean[]{false,true}){
            upright(s,guide,pal,right);
            guide(s,guide,pal,right);
        }
        slide(s,slider,pal);
        for(var die:s.dies()){
            dieLower(s,diesLower,pal,die);
            dieUpper(diesUpper,pal,die);
        }
        return new Forms(finish(base,grey),finish(crown,grey),finish(guide,grey),
            finish(diesLower,grey),finish(slider,grey),finish(diesUpper,grey));
    }

    private static Plan finish(Builder source,boolean grey){
        var body=source.build();
        return grey?body:PortalPressFinish.bake(body);
    }

    private static void foundation(Survey s,Builder b,Metals c){
        double x0=s.leftPost()-.38,x1=s.rightPost()+.38,z=s.axisZ(),y=s.bedY()-1;
        // One cast reaction span, with a low relieved apron. The feed runs
        // above these pressure flanges; no cap across an open work opening.
        var bed=b.part("portal_press_continuous_bed",Layer.FRAME);
        sectionX(bed,c.shadow,c.iron,x0,x1,y,z,new double[][]{
            {.051,-.364},{.136,-.403},{.733,-.403},{.842,-.365},{.842,.365},
            {.733,.403},{.136,.403},{.051,.364}
        });
        bed.box(c.black,x0+.015,y+.213,z-.406,x1-.015,y+.644,z-.389)
           .box(c.black,x0+.015,y+.213,z+.389,x1-.015,y+.644,z+.406)
           .box(c.iron,x0+.025,y+.815,z-.399,x1-.025,y+.988,z+.399)
           .box(c.worn,x0+.025,y+.962,z-.403,x1-.025,y+.995,z-.370)
           .box(c.worn,x0+.025,y+.962,z+.370,x1-.025,y+.995,z+.403).finish();

        for(double x:new double[]{s.leftPost(),s.rightPost()}){
            var pad=b.part("portal_press_load_foot",Layer.FRAME);
            pad.box(c.black,x-.400,y+.047,z-.406,x+.400,y+.234,z+.406)
               .box(c.iron,x-.366,y+.217,z-.390,x+.366,y+.736,z+.390)
               .box(c.shadow,x-.314,y+.704,z-.374,x+.314,y+.994,z+.374)
               .box(c.worn,x-.354,y+.715,z-.403,x+.354,y+.761,z-.354).finish();
            var screw=b.detail("portal_press_foundation_studs",Layer.FRAME);
            for(double dx:new double[]{-.258,.258})for(double dz:new double[]{-.355,.355})
                screw.tube(c.bronzeDark,new Point(x+dx,y+.746,z+dz),new Point(x+dx,y+.793,z+dz),.029,0,8,true,true);
            screw.finish();
        }
    }

    private static void crown(Survey s,Builder b,Metals c){
        double x0=s.leftPost()-.395,x1=s.rightPost()+.395,z=s.axisZ(),y=s.crownY();
        // The continuous outer flanges and local open crank windows use
        // the very same cast profile as server collision and placement.
        var windows=new ArrayList<Double>(s.dies().size()+1);
        windows.add(0d); // The existing main link's physical service window.
        for(var die:s.dies())windows.add(die.x());
        var bridge=b.part("portal_press_split_crown",Layer.FRAME);
        for(var chord:PortalPressFrameProfile.chords(x0,x1,y,z,windows)){
            int metal=switch(chord.metal()){
                case SHADOW -> c.shadow;
                case STEEL -> c.iron;
                case EDGE -> c.worn;
            };
            box(bridge,metal,chord.box());
        }
        bridge.finish();
        for(double x:s.journals()){
            var journal=b.part("portal_press_intermediate_shaft_bearing",Layer.FRAME);
            for(var brace:PortalPressFrameProfile.journalCradle(x,y,z))box(journal,c.iron,brace);
            double half=PortalPressFrameProfile.JOURNAL_WIDTH; // Bearing profile takes the half-width.
            double outer=PortalPressFrameProfile.JOURNAL_OUTER,inner=PortalPressFrameProfile.JOURNAL_HOLE;
            journal.tube(c.worn,new Point(x-half,y+.50,z),new Point(x+half,y+.50,z),outer,inner,12,true,true);
            journal.finish();
        }
        for(double x:new double[]{s.leftPost(),s.rightPost()}){
            var end=b.part("portal_press_crown_reaction_shoe",Layer.FRAME);
            end.box(c.black,x-.355,y+.237,z-.402,x+.355,y+.383,z+.402)
               .box(c.iron,x-.305,y+.380,z-.299,x+.305,y+.747,z-.170)
               .box(c.iron,x-.305,y+.380,z+.170,x+.305,y+.747,z+.299)
               .box(c.worn,x-.369,y+.738,z-.427,x+.369,y+.877,z+.427)
               .tube(c.bronzeDark,new Point(x-.322,y+.50,z),new Point(x+.322,y+.50,z),.165,.091,12,true,true)
               .tube(c.worn,new Point(x-.338,y+.50,z),new Point(x-.317,y+.50,z),.171,.091,12,true,true)
               .tube(c.worn,new Point(x+.317,y+.50,z),new Point(x+.338,y+.50,z),.171,.091,12,true,true);
            end.finish();
            var nuts=b.detail("portal_press_crown_end_fastenings",Layer.FRAME);
            for(double dx:new double[]{-.241,.241})for(double dz:new double[]{-.306,.306})
                nuts.tube(c.bronzeDark,new Point(x+dx,y+.875,z+dz),new Point(x+dx,y+.901,z+dz),.038,0,8,true,true);
            nuts.finish();
        }
    }

    private static void box(Part part,int metal,AABB a){
        part.box(metal,a.minX,a.minY,a.minZ,a.maxX,a.maxY,a.maxZ);
    }

    private static void upright(Survey s,Builder b,Metals c,boolean right){
        double x=right?s.rightPost():s.leftPost(),z=s.axisZ(),y0=s.bedY()-.01,y1=s.crownY()+.262;
        var post=b.part(right?"portal_press_right_reaction_post":"portal_press_left_reaction_post",Layer.FRAME);
        post.box(c.shadow,x-.243,y0,z-.283,x-.157,y1,z+.283)
            .box(c.shadow,x+.157,y0,z-.283,x+.243,y1,z+.283)
            .box(c.iron,x-.223,y0+.096,z-.104,x+.223,y1-.099,z+.104)
            .box(c.black,x-.239,y0+.165,z-.109,x+.239,y1-.173,z-.067)
            .box(c.worn,x-.238,y0+.101,z-.283,x-.198,y1-.109,z-.260)
            .box(c.worn,x+.198,y0+.101,z-.283,x+.238,y1-.109,z-.260)
            .box(c.iron,x-.245,y0,z-.310,x+.245,y0+.217,z+.310)
            .box(c.worn,x-.245,y0+.177,z-.306,x+.245,y0+.224,z+.306)
            .box(c.black,x-.248,y1-.188,z-.313,x+.248,y1,z+.313)
            .box(c.worn,x-.247,y1-.073,z-.310,x+.247,y1-.023,z+.310).finish();
        // A quiet diagonal gusset touches each true load path, without
        // filling the middle opening or obscuring the real stock thread.
        var load=b.part("portal_press_end_knees",Layer.FRAME);
        for(double face:new double[]{-.188,.188}){
            load.beam(c.iron,new Point(x-.141,y0+.129,z+face),new Point(x+.105,y0+.504,z+face),.085,.058)
                .beam(c.iron,new Point(x-.141,y1-.129,z+face),new Point(x+.105,y1-.504,z+face),.085,.058);
        }
        load.finish();
    }

    private static void guide(Survey s,Builder b,Metals c,boolean right){
        double x=right?s.rightPost()-POST_INNER:s.leftPost()+POST_INNER;
        double a=right?x+.001:x-.097,d=right?x+.097:x-.001;
        double low=s.bedY()+.43,high=s.crownY()+GUIDE_RAIL_END,z=s.axisZ();
        var m=b.part(right?"portal_press_right_guide":"portal_press_left_guide",Layer.FRAME);
        for(double edge:new double[]{-.254,.254}){
            double w=z+edge;
            m.box(c.shadow,a,low,w-.062,d,high,w+.062);
            double wearA=right?x+.001:x-.035,wearB=right?x+.035:x-.001;
            m.box(c.worn,wearA+.001,low+.012,w-.035,wearB+.001,high-.012,w+.035);
            m.box(c.iron,a,low,w-.073,d,low+.151,w+.073)
             .box(c.iron,a,high-.140,w-.073,d,high,w+.073);
        }
        m.finish();
    }

    private static void slide(Survey s,Builder b,Metals c){
        double x0=s.leftShoe(),x1=s.rightShoe(),z=s.axisZ();
        double a0=x0+.10,a1=x1-.10;
        var head=b.part("portal_press_one_shared_slide",Layer.WORKING);
        // Solid underside and a tall enclosed front/rear. Only the top
        // plate is relieved around each actual connecting pin's bushing.
        sectionX(head,c.iron,c.shadow,a0,a1,0,z,new double[][]{
            {.00,-.283},{.058,-.326},{.125,-HALF_DEPTH},{.430,-HALF_DEPTH},
            {.462,-.315},{.462,.315},{.430,HALF_DEPTH},{.125,HALF_DEPTH},
            {.058,.326},{.00,.283}
        });
        for(int sign:new int[]{-1,1}){
            double inner=sign<0?z-.337:z+.151,edge=sign<0?z-.151:z+.337;
            double lipLo=sign<0?z-.336:z+.276,lipHi=sign<0?z-.276:z+.336;
            double darkLo=sign<0?z-.343:z+.323,darkHi=sign<0?z-.323:z+.343;
            head.box(c.shadow,a0,.390,inner,a1,.562,edge)
                .box(c.iron,a0,.550,inner,a1,.604,edge)
                .box(c.worn,a0,.590,lipLo,a1,SLIDE_HEIGHT,lipHi)
                .box(c.black,a0+.015,.118,darkLo,a1-.015,.207,darkHi)
                .box(c.iron,a0+.024,.451,darkLo,a1-.024,.532,darkHi);
        }
        double last=a0;
        for(var die:s.dies()){
            // This short top slot exposes the actual lower link eye. Blank
            // span remains one continuous cover rather than a row of holes.
            double start=Math.clamp(die.x()-.237,a0,a1);
            double end=Math.clamp(die.x()+.237,a0,a1);
            headCap(head,c,last,start,z);
            last=Math.max(last,end);
        }
        headCap(head,c,last,a1,z);
        head.finish();

        for(boolean right:new boolean[]{false,true}){
            double a=right?x1-.231:x0,d=right?x1:x0+.231;
            var shoes=b.part(right?"portal_press_right_slider_shoe":"portal_press_left_slider_shoe",Layer.WORKING);
            for(double side:new double[]{-.248,.248}){
                double edge=z+side,lo=edge-.079,hi=edge+.079;
                shoes.box(c.black,a,.070,lo,d,.559,hi)
                    .box(c.iron,a+.009,.040,lo+.008,d-.009,.597,hi-.008)
                    .box(c.shadow,a+.014,.128,lo+.005,d-.014,.500,lo+.023)
                    .box(c.shadow,a+.014,.128,hi-.023,d-.014,.500,hi-.005)
                    .box(c.worn,a+.006,.053,lo+.006,d-.006,.121,hi-.006)
                    .box(c.worn,a+.006,.537,lo+.006,d-.006,.619,hi-.006);
            }
            shoes.finish();
        }

        for(var die:s.dies())lowerPinSeat(b,c,die);
    }

    private static void headCap(Part m,Metals c,double from,double to,double z){
        if(to<=from+.001)return;
        m.box(c.shadow,from,.455,z-.158,to,.557,z+.158)
         .box(c.iron,from,.550,z-.163,to,.605,z+.163);
    }

    /// One forged saddle at each installed die, not at the assembly center.
    /// The two real bores leave the separate rigid linkage and pin visible.
    private static void lowerPinSeat(Builder b,Metals c,Die die){
        double x=die.x(),z=die.z();
        var seat=b.part("portal_press_rod_clevis",Layer.WORKING);
        seat.box(c.black,x-.221,.428,z-.155,x+.221,.474,z+.155);
        for(int hand:new int[]{-1,1}){
            double a=x+(hand<0?-.193:.122),d=x+(hand<0?-.122:.193);
            seat.box(c.iron,a,.455,z-.118,d,.539,z-.054)
                .box(c.iron,a,.455,z+.054,d,.539,z+.118)
                .tube(c.worn,new Point(a,PIN_Y,z),new Point(d,PIN_Y,z),.071,.037,12,true,true)
                .tube(c.bronzeDark,new Point(hand<0?a-.010:d,PIN_Y,z),
                    new Point(hand<0?a:d+.010,PIN_Y,z),.058,.038,12,true,true);
        }
        seat.finish();
    }

    private static void dieLower(Survey s,Builder b,Metals c,Die d){
        double x=d.x(),z=d.z(),y=s.bedY();
        var mount=b.part("portal_press_lower_die_mount",Layer.WORKING);
        // One unbroken pressure saddle sits on the heavy bed at each true
        // station. Its face is below the unchanged 7/16 transport plane.
        // Do not generate a second saddle where there is only spare beam.
        mount.box(c.black,x-.437,y-.105,z-.403,x+.437,y+.082,z+.403)
             .box(c.shadow,x-.389,y+.061,z-.348,x+.389,y+.261,z+.348)
             .box(c.iron,x-.389,y+.122,z-.366,x+.389,y+.248,z+.366)
             .box(c.worn,x-.425,y+.049,z-.372,x+.425,y+.095,z+.372)
             .box(c.black,x-.348,y+.249,z-.348,x+.348,y+.348,z+.348)
             .box(c.iron,x-.340,y+.340,z-.339,x+.340,y+.373,z+.339)
             .box(c.bronzeDark,x-.348,y+.349,z-.178,x-.305,y+.391,z+.178)
             .box(c.bronzeDark,x+.305,y+.349,z-.178,x+.348,y+.391,z+.178).finish();
        var die=b.part(d.tool()==Tool.CROWN?"portal_press_lower_channel_die":"portal_press_lower_flat_die",Layer.WORKING);
        if(d.tool()==Tool.CROWN){
            die.box(c.black,x-.295,y+.368,z-.307,x+.295,y+.382,z+.307)
               .box(c.punch,x-.286,y+.374,z-.305,x-.215,y+.40,z+.305)
               .box(c.punch,x+.215,y+.374,z-.305,x+.286,y+.40,z+.305);
        }else{
            die.box(c.worn,x-.284,y+.367,z-.306,x+.284,y+.397,z+.306)
               .box(c.punch,x-.267,y+.395,z-.285,x+.267,y+.40,z+.285);
        }
        die.finish();
        var bolts=b.detail("portal_press_die_shoe_bolts",Layer.WORKING);
        for(double dx:new double[]{-.316,.316})for(double dz:new double[]{-.263,.263})
            bolts.tube(c.bronze,new Point(x+dx,y+.344,z+dz),new Point(x+dx,y+.381,z+dz),.022,0,8,true,true);
        bolts.finish();
    }

    private static void dieUpper(Builder b,Metals c,Die d){
        double x=d.x(),z=d.z();
        // Exactly the press plan's two swept widths. Keep every moving
        // bevel and its fastenings inside the corresponding real tool prism.
        double q=(d.tool()==Tool.CROWN?7/16.:.25)/.348;
        var die=b.part(d.tool()==Tool.CROWN?"portal_press_upper_channel_tool":"portal_press_upper_flat_tool",Layer.WORKING);
        // A wide stepped tool carrier and its real changeable punch. The tip
        // reaches -0.72 only at the accepted station, mating at bed+0.43.
        die.box(c.black,x-.344*q,-.127,z-.317*q,x+.344*q,.006,z+.317*q)
           .box(c.iron,x-.305*q,-.315,z-.279*q,x+.305*q,-.097,z+.279*q)
           .box(c.shadow,x-.274*q,-.522,z-.259*q,x+.274*q,-.261,z+.259*q)
           .box(c.worn,x-.300*q,-.604,z-.282*q,x+.300*q,-.481,z+.282*q)
           .box(c.bronzeDark,x-.299*q,-.519,z-.301*q,x+.299*q,-.456,z-.273*q);
        if(d.tool()==Tool.CROWN){
            die.box(c.iron,x-.234*q,-DIE_REACH,z-.235*q,x+.234*q,-.585,z+.235*q)
               .box(c.punch,x-.198*q,-DIE_REACH,z-.235*q,x+.198*q,-.684,z+.235*q);
        }else{
            die.box(c.iron,x-.249*q,-.689,z-.250*q,x+.249*q,-.587,z+.250*q)
               .box(c.punch,x-.263*q,-DIE_REACH,z-.265*q,x+.263*q,-.665,z+.265*q);
        }
        die.finish();
        var bolts=b.detail("portal_press_upper_tool_locknuts",Layer.WORKING);
        for(double dx:new double[]{-.256,.256})
            bolts.tube(c.bronze,new Point(x+dx*q,-.136,z-.328*q),new Point(x+dx*q,-.136,z-.286*q),.036*q,0,8,true,true);
        bolts.finish();
    }

    /// Extrude a closed nonrepeating load-bearing casting along the true X
    /// span. The counter-clockwise profile is expressed in (Y,Z) pairs.
    private static void sectionX(Part m,int color,int ends,double x0,double x1,double y,double z,double[][] profile){
        int n=profile.length;
        for(int k=0;k<n;k++){
            var a=profile[k];var d=profile[(k+1)%n];
            m.quad(color,point(x0,y,z,a),point(x0,y,z,d),point(x1,y,z,d),point(x1,y,z,a));
        }
        var root=profile[0];
        for(int k=1;k<n-1;k++){
            var a=profile[k];var d=profile[k+1];
            m.quad(ends,point(x0,y,z,root),point(x0,y,z,d),point(x0,y,z,a),point(x0,y,z,a));
            m.quad(ends,point(x1,y,z,root),point(x1,y,z,a),point(x1,y,z,d),point(x1,y,z,d));
        }
    }
    private static Point point(double x,double y,double z,double[] v){return new Point(x,y+v[0],z+v[1]);}
}
