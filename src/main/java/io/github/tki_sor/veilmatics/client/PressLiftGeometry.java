package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Builder;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Part;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/// Local front is north; the carriage slides on the two real rear rails.
/// Movement and supported extensions are inputs from the press controller.
/// No work is inferred from animation, rendering time, or installed stock.
public final class PressLiftGeometry {
    public static final double DRUM_Y=.65, DRUM_Z=.62, DRUM_RADIUS=.22;
    public static final double ROPE_X=.5,ROPE_Z=DRUM_Z-DRUM_RADIUS;
    public static final double PLATFORM_Y=7/16., CARRIER_EYE=.628;
    public static final double DRUM_TANGENT_Y=DRUM_Y;
    private static final int STEEL=0xff455c66, HULL=0xff293f4a, EDGE=0xff70888c, VOID=0xff152630,
            ROLLER=0xff8ca0a0, PIN=0xff966643, COPPER=0xffbf8e63, BRASS=0xffe3bd85;
    private static final int MAX_BRANCH=4,MAX_GUIDE_RUN=32;
    private static final Plan OPEN=tray(false),LOADED=tray(true),LINE=cable(),OUTPUT_WAIT=blockedOutput();
    private static final ConcurrentHashMap<HeadKey,Head> WOUND=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer,Plan> GUIDES=new ConcurrentHashMap<>();

    public enum Feed { NONE, WEST, EAST, REAR, TOP, FRONT }
    private record HeadKey(int west,int east,Feed feed) {}

    /// fixed is expressed in head-block space. drum is the other half of the
    /// same assembly, expressed around shaft Y=Z=0 so its X-axis is the pivot.
    public record Head(Plan fixed,Plan drum,int left,int right) {}

    public static Head head(int westExtra,int eastExtra){return head(westExtra,eastExtra,Feed.NONE);}

    public static Head head(int westExtra,int eastExtra,Feed feed){
        if(westExtra<0||eastExtra<0||westExtra>MAX_BRANCH||eastExtra>MAX_BRANCH)
            throw new IllegalArgumentException("Unsupported lift drive span");
        return WOUND.computeIfAbsent(new HeadKey(westExtra,eastExtra,Objects.requireNonNull(feed)),PressLiftGeometry::makeHead);
    }

    private static Head makeHead(HeadKey spec){
        double left=-spec.west,right=1+spec.east;
        var shell=new Builder();
        var bed=shell.part("hoist_bearing_saddle",Layer.FRAME);
        bed.box(HULL,.035,.080,.347,.962,.177,.895)
           .box(STEEL,.047,.177,.358,.952,.258,.876)
           .box(EDGE,.032,.235,.357,.965,.276,.389)
           .box(HULL,.042,.239,.796,.957,.277,.876).finish();
        boolean onRight=spec.feed==Feed.EAST;
        support(shell,.176,!onRight);
        support(shell,onRight?.834:.847,onRight);
        if(spec.west>0)wing(shell,left,.105,true);
        if(spec.east>0)wing(shell,.895,right,false);
        socket(shell,spec.feed);

        // The central throat remains visible from above. There is no opaque
        // lid over the wound drum, nor a bearing wall through its rope track.
        var sheave=shell.part("hoist_rope_fairlead",Layer.WORKING);
        sheave.box(HULL,.367,.256,.411,.414,.48,.568)
              .box(HULL,.586,.256,.411,.633,.48,.568)
              .box(STEEL,.393,.319,.495,.607,.436,.553)
              .tube(COPPER,new Point(.422,.418,.478),new Point(.577,.418,.478),.070,.025,12,true,true)
              .tube(EDGE,new Point(.435,.418,.478),new Point(.563,.418,.478),.079,.033,12,false,false)
              .tube(PIN,new Point(.390,.418,.478),new Point(.609,.418,.478),.020,0,10,true,true).finish();
        fairleadScrews(shell);

        // A rib on the far side is a reinforcing shoe, not a duplicate
        // motor box for each extra slot.
        var rib=shell.part("hoist_back_reaction_bar",Layer.FRAME);
        rib.box(STEEL,.10,.388,.841,.893,.506,.911)
           .box(EDGE,.102,.503,.840,.891,.533,.904).finish();

        var winding=new Builder();
        var core=winding.part("hoist_grooved_drum",Layer.WORKING);
        double a=.273,b=.737;
        // A full-sized drum belongs to the installed head. Its narrower
        // core shaft extends over actual support wings, along the collision
        // profile of the existing crown rather than through the open aisle.
        core.tube(VOID,new Point(left+.12,0,0),new Point(right-.095,0,0),.059,.0,12,true,true)
            .tube(STEEL,new Point(a,0,0),new Point(b,0,0),.189,.0,16,false,false);
        rim(core,a-.042,a+.022);
        rim(core,b-.022,b+.042);
        int grooves=Math.max(5,(int)Math.floor((b-a)/.074));
        for(int i=0;i<grooves;i++){
            double x=a+.018+(b-a-.036)*(i+.5)/grooves;
            double half=(b-a-.036)*.27/grooves;
            core.tube(i%4==0?EDGE:HULL,new Point(x-half,0,0),new Point(x+half,0,0),
                    DRUM_RADIUS,.196,16,true,true);
        }
        core.finish();
        var marks=winding.part("hoist_drum_index_marks",Layer.WORKING);
        for(double at:new double[]{a+.041,b-.041}){
            marks.box(COPPER,at-.018,.201,-.081,at+.018,.235,.081)
                 .box(BRASS,at-.017,-.084,.201,at+.017,.084,.235);
        }
        marks.finish();
        return new Head(shell.build(),winding.build(),spec.west,spec.east);
    }

    /// A wing is carried by the connected crown, not a long copied drive box.
    /// Its flanges and take-up bracket stay inside the real 6..14/16 crown
    /// height and 4.25..11.75/16 cross section.
    private static void wing(Builder casting,double a,double b,boolean west){
        var member=casting.part(west?"west_hoist_crown_tie":"east_hoist_crown_tie",Layer.FRAME);
        double from=a+(west?.175:0),to=b-(west?0:.175);
        member.box(HULL,from,.399,.302,to,.481,.692)
              .box(STEEL,from,.48,.460,to,.799,.528)
              .box(EDGE,from,.797,.294,to,.864,.711)
              .box(COPPER,from,.479,.299,to,.516,.334)
              .box(STEEL,from,.570,.674,to,.718,.724).finish();
        double x=west?a+.189:b-.189;
        var end=casting.part(west?"west_unscaled_journal":"east_unscaled_journal",Layer.FRAME);
        end.box(HULL,x-.090,.392,.283,x+.09,.867,.721)
           .tube(COPPER,new Point(x-.097,DRUM_Y,DRUM_Z),new Point(x+.097,DRUM_Y,DRUM_Z),.092,.050,12,true,true)
           .box(EDGE,x-.101,.827,.296,x+.101,.869,.702).finish();
    }

    private static void socket(Builder b,Feed inlet){
        if(inlet==Feed.NONE)return;
        var p=b.part("actual_hoist_power_inlet",Layer.SERVICES);
        switch(inlet){
            case WEST -> p.tube(COPPER,new Point(0,.5,.5),new Point(.128,.5,.5),.085,.030,12,false,true);
            case EAST -> p.tube(COPPER,new Point(.872,.5,.5),new Point(1,.5,.5),.085,.030,12,true,false);
            case REAR -> p.tube(COPPER,new Point(.5,.5,.836),new Point(.5,.5,1),.089,.032,12,true,false);
            case TOP -> p.tube(COPPER,new Point(.5,.902,.5),new Point(.5,1,.5),.081,.032,12,true,false);
            case FRONT -> {
                // An exposed face may be wired even above the pickup side.
                // Fix the socket in the center of that face and turn the
                // lead below, and well to one side of, the true rope groove.
                p.tube(COPPER,new Point(.5,.5,0),new Point(.5,.5,.107),.081,.033,12,false,true)
                 .tube(PIN,new Point(.5,.5,.094),new Point(.5,.5,.163),.044,0,10,true,true)
                 .tube(STEEL,new Point(.5,.5,.154),new Point(.255,.5,.154),.033,0,10,true,true)
                 .tube(PIN,new Point(.259,.5,.154),new Point(.197,.537,.334),.034,0,10,true,true)
                 .box(COPPER,.219,.461,.114,.280,.538,.194);
            }
            default -> {}
        }
        p.finish();
    }

    private static void rim(Part drum,double from,double to){
        var a=new Point(from,0,0);var b=new Point(to,0,0);
        drum.tube(HULL,a,b,.268,.173,16,true,true)
            .tube(COPPER,new Point(from+.012,0,0),new Point(to-.009,0,0),.273,.255,16,true,true);
    }

    private static void support(Builder b,double x,boolean power){
        var shoe=b.part(power?"drive_reduction_head":"free_shaft_bearing",Layer.FRAME);
        double width=power?.307:.272;
        shoe.box(HULL,x-width*.53,.249,.322,x+width*.53,.555,.897)
            .box(STEEL,x-width*.49,.512,.345,x+width*.49,.842,.886)
            .box(STEEL,x-width*.42,.819,.382,x+width*.42,.922,.845)
            .box(EDGE,x-width*.33,.914,.423,x+width*.34,.974,.789)
            .box(VOID,x-width*.45,.368,.284,x+width*.40,.687,.348)
            .box(STEEL,x-width*.45,.499,.301,x+width*.40,.536,.349)
            .tube(COPPER,new Point(x-width*.51,DRUM_Y,DRUM_Z),new Point(x+width*.51,DRUM_Y,DRUM_Z),
                    .123,.054,12,true,true).finish();
        if(power){
            var reducer=b.part("hoist_compound_reducer_ratio_case",Layer.WORKING);
            double a=x-width*.43, e=x+width*.43;
            reducer.tube(COPPER,new Point(a,.667,.348),new Point(e,.667,.348),.098,.036,12,true,true)
                   .box(PIN,x-width*.39,.595,.323,x+width*.40,.805,.387)
                   .box(BRASS,x-width*.31,.749,.307,x+width*.32,.792,.342).finish();
        }
        var fasten=b.detail("hoist_casting_end_fasteners",Layer.FRAME);
        for(double fore:new double[]{.371,.836})for(double offset:new double[]{-.088,.088})
            fasten.box(COPPER,x+offset-.023,.872,fore-.025,x+offset+.023,.917,fore+.025);
        fasten.finish();
    }

    private static void fairleadScrews(Builder b){
        var decor=b.detail("hoist_rope_eye_retaining_lugs",Layer.FRAME);
        decor.box(BRASS,.354,.461,.468,.388,.486,.514)
             .box(BRASS,.612,.461,.468,.646,.486,.514).finish();
    }

    /// Platform top, roller crest and actual carried sample align at y=7/16.
    /// The side shoes remain fixed to the rear guides as the whole assembly
    /// changes level; only the load gates close when a real piece is present.
    public static Plan carrier(boolean loaded){return loaded?LOADED:OPEN;}

    /// A small raised mechanical witness on the outer cheek of a north-facing
    /// terminal. Only its actual blocked state supplies the world placement.
    /// It is neither an obstruction in the stock path nor an emissive light.
    public static Plan outputWaiting(){return OUTPUT_WAIT;}

    private static Plan blockedOutput(){
        var b=new Builder();
        b.part("press_dock_wait_witness",Layer.WORKING)
            .box(HULL,.807,.340,.118,.927,.415,.241)
            .box(PIN,.833,.406,.155,.903,.591,.205)
            .box(COPPER,.821,.548,.145,.915,.628,.215)
            .box(BRASS,.818,.606,.137,.920,.642,.222).finish();
        return b.build();
    }

    private static Plan tray(boolean loaded){
        var b=new Builder();
        var chassis=b.part("press_lift_low_bolster",Layer.FRAME);
        chassis.box(HULL,.142,.226,.122,.858,.322,.787)
               .box(STEEL,.175,.320,.083,.825,.379,.804)
               .box(COPPER,.196,.359,.041,.804,.399,.124)
               .box(EDGE,.184,.378,.134,.237,.441,.743)
               .box(EDGE,.763,.378,.134,.816,.441,.743)
               .box(STEEL,.209,.296,.755,.791,.461,.828)
               .box(HULL,.194,.284,.737,.806,.367,.885).finish();

        var bed=b.part("press_lift_open_roller_deck",Layer.WORKING);
        for(double z:new double[]{.134,.258,.382,.506,.630,.742}){
            bed.tube(ROLLER,new Point(.232,PLATFORM_Y-.045,z),new Point(.768,PLATFORM_Y-.045,z),.045,.011,12,true,true)
               .tube(PIN,new Point(.163,PLATFORM_Y-.045,z),new Point(.837,PLATFORM_Y-.045,z),.013,0,8,true,true);
        }
        bed.finish();
        var shoes=b.part("press_lift_real_guide_shoes",Layer.FRAME);
        for(double x:new double[]{.144,.856}){
            shoes.box(STEEL,x-.068,.222,.693,x+.068,.481,.828)
                 .box(HULL,x-.082,.173,.781,x+.082,.543,.929)
                 .box(EDGE,x-.075,.192,.887,x-.025,.506,.963)
                 .box(EDGE,x+.025,.192,.887,x+.075,.506,.963)
                 .box(PIN,x-.061,.475,.764,x+.061,.510,.888);
            shoes.tube(COPPER,new Point(x-.069,.314,.897),new Point(x+.069,.314,.897),.049,.016,10,true,true);
        }
        shoes.finish();

        // Front is left open for true roller transfer. The lift eye ties
        // into the back of the deck and suspends it on the actual midline.
        var lift=b.part("press_lift_eye_and_stirrups",Layer.FRAME);
        lift.beam(HULL,new Point(.151,.341,.773),new Point(.381,.585,.615),.086,.063)
            .beam(HULL,new Point(.849,.341,.773),new Point(.619,.585,.615),.086,.063)
            .box(STEEL,.376,.565,.569,.624,.614,.642)
            .beam(COPPER,new Point(.439,.592,.612),new Point(.485,CARRIER_EYE,.420),.057,.049)
            .beam(COPPER,new Point(.561,.592,.612),new Point(.515,CARRIER_EYE,.420),.057,.049)
            .tube(PIN,new Point(.456,CARRIER_EYE,ROPE_Z),new Point(.544,CARRIER_EYE,ROPE_Z),.043,.019,10,true,true).finish();

        var keep=b.part(loaded?"closed_retaining_jaws":"open_retaining_jaws",Layer.WORKING);
        for(double x:new double[]{loaded?.245:.201,loaded?.755:.799}){
            double near=loaded?.28:.19,far=loaded?.62:.70;
            keep.box(loaded?COPPER:PIN,x-.033,.389,near,x+.033,.514,far)
                .box(STEEL,x-.039,.398,near+.031,x+.039,.455,far-.031);
        }
        keep.finish();
        return b.build();
    }

    /// One pair of continuous open channels for a literal consecutive rail
    /// column. Its sole is at the origin block; no floor or unused landing
    /// is added by the view. Small rear ties stay inside actual rail voxels.
    public static Plan guide(int runLength){
        if(runLength<1||runLength>MAX_GUIDE_RUN)throw new IllegalArgumentException("Unsupported lift rail length");
        return GUIDES.computeIfAbsent(runLength,PressLiftGeometry::makeGuide);
    }

    private static Plan makeGuide(int height){
        var b=new Builder();
        var main=b.part("continuous_hoist_slide_channels",Layer.FRAME);
        for(double x:new double[]{.15625,.84375}){
            double start=x-.04375,end=x+.04375;
            boolean left=x<.5;
            double w0=left?start:end-.023,w1=left?start+.023:end;
            main.box(HULL,w0,0,.725,w1,height,.9465)
                .box(STEEL,start,0,.725,end,height,.749)
                .box(EDGE,start,0,.922,end,height,.9465)
                .box(EDGE,left?start+.035:end-.052,0,.751,left?start+.052:end-.035,height,.766);
        }
        main.finish();
        var collar=b.part("hoist_end_shoes",Layer.FRAME);
        for(double x:new double[]{.15625,.84375})
            for(double y:new double[]{.022,height-.128}){
                collar.box(COPPER,x-.043,y,.728,x+.043,y+.103,.752)
                      .box(PIN,x-.043,y,.924,x+.043,y+.103,.946);
            }
        collar.finish();
        var straps=b.part("spaced_back_cross_ties",Layer.FRAME);
        for(int i=0;i<height;i++){
            if(i!=0&&i!=height-1&&i%4!=0)continue;
            straps.box(HULL,.1126,i+.170,.923,.8874,i+.274,.988)
                  .box(STEEL,.134,i+.273,.927,.866,i+.294,.988);
        }
        straps.finish();return b.build();
    }

    /// Draw downward from the drum tangent. Multiply only local Y by the
    /// committed shaft position difference; cable diameter is not stretched.
    public static Plan rope(){return LINE;}

    private static Plan cable(){
        var d=new Builder();var line=d.part("press_lift_suspended_steel_line",Layer.WORKING);
        line.tube(0xff314650,new Point(ROPE_X,0,ROPE_Z),new Point(ROPE_X,-1,ROPE_Z),.023,0,8,true,true)
            .tube(0xff9fa29a,new Point(ROPE_X-.010,0,ROPE_Z-.012),new Point(ROPE_X-.010,-1,ROPE_Z-.012),.0065,0,6,false,false).finish();
        return d.build();
    }

    private PressLiftGeometry(){}
}
