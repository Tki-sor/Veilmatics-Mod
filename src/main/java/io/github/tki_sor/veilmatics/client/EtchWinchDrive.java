package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.resources.Identifier;

/// The head truck is one pale, offset casting. The open front of the C-shaped
/// bridge exposes a separate line drum. Only its two axles and drum rotate.
final class EtchWinchDrive {
    private static final int PALE=0xff9cb1b3, TOE=0xff475f68, SHADE=0xff253c44, WHEEL=0xff374b51,
            COPPER=0xffbc895e, RIM=0xff718387, POLISH=0xffc3ccbd;
    private static final Identifier SKIN=Identifier.fromNamespaceAndPath("veilmatics","textures/entity/machinery/etch_winch_cast.png");
    private static final Plan HEAD=head(),AXLE=axle(),SPOOL=spool(),WINDOW=window(),FALLS=falls(),PIVOT=pivot();
    private static final float DRUM_Z=.074f, DRUM_Y=.088f, DRUM_R=.052f;
    private EtchWinchDrive() {}

    static void draw(PoseStack p,SubmitNodeCollector o,int light,float cut,boolean detail,float headY,float payloadY,
                     float yaw,float roll,boolean running){
        float travel=headY-payloadY;
        p.pushPose();p.rotateDegrees(Axis.YP,yaw);
        p.pushPose();p.translate(0,travel,0);
        MachineAssemblyView.world(p,o,HEAD,Mode.FORMED,detail,cut-headY,light);
        if(running)MachineAssemblyView.world(p,o,WINDOW,Mode.FORMED,detail,cut-headY,light);
        for(int sign=-1;sign<=1;sign+=2){
            float z=sign*.121f;
            p.pushPose();p.translate(0,.009,z);if(!WorkshopMotion.reduced())p.rotateDegrees(Axis.XP,roll);
            if(headY+.055<cut)MachineAssemblyView.world(p,o,AXLE,Mode.FORMED,detail,Float.POSITIVE_INFINITY,light);
            p.popPose();
        }
        p.pushPose();p.translate(0,DRUM_Y,DRUM_Z);
        // Radius is constant at the rope pitch circle. Translation on a vertical
        // rail does not pay out line; only the actual free fall length does.
        if(!WorkshopMotion.reduced())p.rotateDegrees(Axis.XP,(float)(travel*180/(Math.PI*DRUM_R))%360f);
        if(headY+DRUM_Y+DRUM_R<cut)MachineAssemblyView.world(p,o,SPOOL,Mode.FORMED,detail,Float.POSITIVE_INFINITY,light);
        p.popPose();p.popPose();
        float span=travel+DRUM_Y-.075f;
        if(span>.002f){
            p.pushPose();p.translate(0,.075,0);p.scale(1,span,1);
            MachineAssemblyView.world(p,o,FALLS,Mode.FORMED,detail,(cut-payloadY-.075f)/span,light);p.popPose();
        }
        // A swivelling equalizer allows the winch to index at a corner without
        // swinging the wafer into a bath wall. Its central pin carries the fork.
        MachineAssemblyView.world(p,o,PIVOT,Mode.FORMED,detail,cut-payloadY,light);
        p.popPose();
    }
    private static Plan head(){
        var b=new Builder();var a=b.part("open_throat_winch",Layer.WORKING);
        a.box(TOE,-.210,.043,-.139,.210,.086,-.073);
        for(int side=-1;side<=1;side+=2){
            double c=side*EtchGantryBody.RUNWAY_GAUGE;
            a.box(TOE,c-.025,.031,-.145,c+.025,.066,.149)
             .box(PALE,c-.022,.063,-.119,c+.022,.095,.126);
            double cheek=side*.122;
            a.box(TOE,cheek-.011,.049,-.083,cheek+.011,.093,.103)
             .tube(RIM,pt(cheek-.017,DRUM_Y,DRUM_Z),pt(cheek+.017,DRUM_Y,DRUM_Z),.037,0,10,true,true);
        }
        // One high coaming at the rear, no broad silver plate over the load.
        a.box(SHADE,-.173,.079,-.145,.179,.106,-.043)
         .box(TOE,-.168,.100,-.142,.174,.144,-.045)
         .box(PALE,.069,.084,-.069,.150,.120,.013)
         .tube(COPPER,pt(.132,DRUM_Y,DRUM_Z),pt(.150,DRUM_Y,DRUM_Z),.025,0,10,true,true)
         .box(SHADE,-.134,.147,-.118,-.036,.151,-.079);
        a.finish();
        var lid=b.part("machined_winch_lid",Layer.WORKING,SKIN);
        Point ll=pt(-.167,.142,-.142),lr=pt(.174,.142,-.142),b0=pt(-.155,.150,-.130),b1=pt(.162,.150,-.130),
                f0=pt(-.155,.150,-.057),f1=pt(.162,.150,-.057),al=pt(-.167,.142,-.045),ar=pt(.174,.142,-.045);
        metricTop(lid,0xffd2e1dc,b0,f0,f1,b1);metricTop(lid,0xffe1e5d6,ll,b0,b1,lr);
        metricTop(lid,0xff9dacac,ll,al,f0,b0);metricTop(lid,0xff96aaa9,al,ar,f1,f0);metricTop(lid,0xffc1d0c8,lr,b1,f1,ar);
        lid.finish();return b.build();
    }
    private static void metricTop(Part a,int tint,Point n,Point q,Point r,Point s){
        a.quad(tint,n,q,r,s,new FaceUV(uv(n),uv(q),uv(r),uv(s)));
    }
    // One UV unit is a block on the 16 texel cast-metal swatch.
    private static UV uv(Point a){return new UV((float)(.5+a.x()),(float)(.5+a.z()));}
    private static Plan axle(){
        var b=new Builder();var a=b.part("flanged_rail_axle",Layer.WORKING);
        a.tube(SHADE,pt(-.179,0,0),pt(.179,0,0),.014,0,8,false,false);
        for(int side=-1;side<=1;side+=2){
            double x=side*EtchGantryBody.RUNWAY_GAUGE,lip=x+side*.030,rim=x+side*.039;
            a.tube(WHEEL,pt(x-.027,0,0),pt(x+.027,0,0),.043,0,12,true,true)
             .tube(RIM,pt(lip,0,0),pt(rim,0,0),.048,0,12,true,true)
             .tube(TOE,pt(rim,0,0),pt(rim+side*.008,0,0),.023,0,8,true,true);
            var mark=b.detail("axle_witness_"+side,Layer.WORKING);
            mark.beam(POLISH,pt(rim+side*.009,0,.013),pt(rim+side*.009,0,.040),.008,.006).finish();
        }
        a.finish();return b.build();
    }
    private static Plan spool(){
        var b=new Builder();var a=b.part("wound_hoisting_drum",Layer.WORKING);
        a.tube(0xff61747a,pt(-.109,0,0),pt(.109,0,0),DRUM_R,0,12,true,true);
        for(int side=-1;side<=1;side+=2){
            double x=side*.106;
            a.tube(COPPER,pt(x-.010,0,0),pt(x+.010,0,0),.060,0,12,true,true);
        }
        // Two opposing witness straps mark real line winding. The broad dark
        // gap between the wraps stays legible even when the glints disappear.
        for(int side=-1;side<=1;side+=2){
            double x=side*.047;
            a.beam(0xffa9b9b6,pt(x-.022,.048,-.021),pt(x+.022,.050,.011),.010,.006);
        }
        a.finish();return b.build();
    }
    private static Plan window(){
        var b=new Builder();b.part("hoist_drive_contact",Layer.SERVICES)
         .box(0xff7fb1a8,-.125,.151,-.113,-.059,.154,-.083).finish();return b.build();
    }
    private static Plan falls(){
        var b=new Builder();var a=b.part("two_steel_falls",Layer.WORKING);
        for(double x:new double[]{-.084,.084})a.box(0xffa5b3b1,x-.009,0,.014,x+.009,1,.032);
        a.finish();return b.build();
    }
    private static Plan pivot(){
        var b=new Builder();var a=b.part("swivelling_equalizer",Layer.WORKING);
        a.box(TOE,-.100,.067,.012,.100,.084,.035)
         .tube(RIM,pt(0,.041,.013),pt(0,.076,.013),.022,0,10,true,true);
        a.finish();return b.build();
    }
    private static Point pt(double x,double y,double z){return new Point(x,y,z);}
}
