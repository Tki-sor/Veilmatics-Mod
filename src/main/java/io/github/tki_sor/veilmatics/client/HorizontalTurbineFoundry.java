package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.*;
import static io.github.tki_sor.veilmatics.client.TurbineFoundry.*;
import static java.lang.Math.*;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import io.github.tki_sor.veilmatics.server.SteamTrainFootprint;
import io.github.tki_sor.veilmatics.server.SteamTrainFootprint.Section;
import net.minecraft.core.Direction;

/// Inlet chest, sectional pressure castings, access coupling and independent
/// stator are separate foundry parts. Dimensions follow installed radial seats.
final class HorizontalTurbineFoundry {
    private static final Point HUB=new Point(.5,.5,.5), Y=new Point(0,1,0);
    private static final int COPPER=0xffad7345, RIM=0xffc28e57;
    static final int METER_GLASS=0xff86e1d2;
    record Axial(Point line,Point side) {
        Point at(double x,double y,double z){return HUB.plus(line.times(x)).plus(Y.times(y)).plus(side.times(z));}
        void box(Part p,int tint,double a,double b,double low,double high,double left,double right){
            var one=at(a,low,left);var two=at(b,high,right);
            p.box(tint,min(one.x(),two.x()),one.y(),min(one.z(),two.z()),max(one.x(),two.x()),two.y(),max(one.z(),two.z()));
        }
    }
    static java.util.List<HorizontalTurbineCasing.Span> staticGeometry(Builder b,Builder lamp,Builder pilot,Direction toward,Point axis,int[] data,int fields,int pipingSide){
        var f=new Axial(axis,CompoundTurbineModel.vector(SteamTrainFootprint.side(toward)));
        int n=data.length;
        var profiles=HorizontalTurbineCasing.spans(data,toward,pipingSide);
        stand(b,f,toward,data,fields,profiles);
        alternator(b,lamp,pilot,f,fields);
        HorizontalTurbineCasing.add(b,f,profiles);
        HorizontalTurbineJoinery.details(b,f,profiles,n,pipingSide,toward,data);
        var nose=b.part("split-thrust-bearing-plinth",FRAME);
        f.box(nose,SOLE,n+.58,n+1.43,-1.47,-.94,-.63,.63);
        f.box(nose,WEB,n+.72,n+1.35,-.99,-.19,-.37,.37);
        nose.tube(WEB,f.at(n+.66,0,0),f.at(n+1.31,0,0),.387,.104,12,true,true);
        nose.tube(STEEL,f.at(n+1.29,0,0),f.at(n+1.38,0,0),.32,.102,12,true,true);
        // Feed a real bearing journal from the small oil cup on its
        // plinth. The pipe stays inside the end bearing's occupied seat.
        double bx=n+1.07;
        f.box(nose,WEB,bx-.096,bx+.096,-.57,-.43,.28,.53);
        var cup=f.at(bx,-.415,.48);
        nose.tube(WEB,cup.minus(Y.times(.051)),cup,.102,.042,10,true,true);
        nose.tube(RUST,cup,cup.plus(Y.times(.13)),.090,.031,10,true,true);
        nose.tube(BONNET_TOP,cup.plus(Y.times(.125)),cup.plus(Y.times(.159)),.10,0,10,true,true);
        var neck=f.at(bx,-.43,.48);var knee=f.at(bx+.14,-.34,.48);
        var elbow=f.at(bx+.14,.037,.48);var journal=f.at(bx+.14,.037,.363);
        nose.tube(COPPER,neck,knee,.035,0,8,true,true);
        nose.tube(COPPER,knee,elbow,.035,0,8,true,true);
        nose.tube(COPPER,elbow,journal,.035,0,8,true,true);
        nose.tube(WEB,f.at(bx+.14,-.205,.48),f.at(bx+.14,-.157,.48),.055,0,8,true,true);
        // Short recess. No spanning roof across the rotating coupling.
        nose.tube(PAINT,f.at(.11,0,0),f.at(.17,0,0),.327,.133,12,true,true);
        nose.tube(PAINT,f.at(.73,0,0),f.at(.79,0,0),.312,.133,12,true,true);
        f.box(nose,WEB,.05,.17,-.97,-.18,-.34,.34);
        f.box(nose,WEB,.71,.81,-1.01,-.17,-.35,.35);
        // Two lowered, fixed guard lips on either side of the rotating
        // joint. Their opening follows both shaft bearings and stays open
        // through the top half; no cover rotates with the coupling.
        for(int sign:new int[]{-1,1}){
            double z=sign*.35;
            f.box(nose,WEB,.15,.74,-.47,-.32,z-.039,z+.039);
            nose.beam(BONNET_FLANK,f.at(.15,-.23,z),f.at(.28,-.35,z),.052,.058);
            nose.beam(BONNET_FLANK,f.at(.62,-.35,z),f.at(.74,-.23,z),.052,.058);
        }
        nose.finish();
        return profiles;
    }

    private static boolean hp(int i,int n){return i>n-max(1,n/2);}
    // Material IDs also select authored texels from the machinery palette.
    static final int BONNET_TOP=0xff88989b,BONNET_FLANK=0xff788d90,BONNET_LOW=0xff60767a,FIN=0xffa8b5af;
    private static void face(Part p,int color,Point a,Point b,Point c,Point d,Point outward){
        var t=b.minus(a);var u=c.minus(a);
        var n=new Point(t.y()*u.z()-t.z()*u.y(),t.z()*u.x()-t.x()*u.z(),t.x()*u.y()-t.y()*u.x());
        if(n.x()*outward.x()+n.y()*outward.y()+n.z()*outward.z()>0)p.quad(color,a,b,c,d);
        else p.quad(color,b,a,d,c);
    }
    private static void stand(Builder b,Axial f,Direction dir,int[] data,int fields,
                              java.util.List<HorizontalTurbineCasing.Span> profiles){
        var p=b.part("recessed-longitudinal-rails-and-cast-shoes",FRAME);int n=data.length;
        var bay=HorizontalTurbineJoinery.bay(profiles);
        for(int k:new int[]{-1,1}){
            f.box(p,SOLE,-fields-.47,n+1.42,-1.38,-1.19,k*.37,k*.62);
            f.box(p,WEB,-fields-.46,n+1.40,-1.22,-1.06,k*.405,k*.564);
        }
        for(int i=1;i<=n;i++){
            var d=HorizontalTurbineCasing.section(data,dir,i);
            if(!d.shoulders())continue;
            double bearing=i;
            if(bay!=null){
                if(abs(bay.ribA()-i)<=.24)bearing=bay.ribA();
                else if(bay.ribB()-bay.ribA()>.32&&abs(bay.ribB()-i)<=.24)bearing=bay.ribB();
            }
            boolean primary=i==1||i==n||hp(i,n)!=hp(i-1,n);
            if(!primary&&i%3!=0&&bearing==i)continue;
            for(int k:new int[]{-1,1}){
                var across=min(k>0?d.a():d.b(),1.93);
                f.box(p,FIN,i-.39,i+.39,-1.47,-1.425,k*.48,k*(across+.102));
                f.box(p,SOLE,i-.40,i+.40,-1.425,-1.18,k*.39,k*(across+.11));
                f.box(p,WEB,i-.30,i+.31,-1.19,-.94,k*.53,k*across);
                double load=k*saddleSeat(profiles,bearing,k);
                // Keep the original paid earth pad, tilting the upper shoe
                // just enough to line up with the cross rib it supports.
                p.beam(WEB,f.at(i,-1.15,k*(across-.08)),f.at(bearing,-.27,load),.30,.37);
                p.beam(PAINT,f.at(i+.13,-1.12,k*(across-.12)),f.at(bearing+.07,-.22,load),.11,.26);
                p.beam(BONNET_LOW,f.at(bearing-.06,-.43,load*.96),f.at(i-.06,-.68,k*(across*.56)),.32,.157);
                f.box(p,WEB,i-.286,i+.265,-1.27,-1.13,k*(across-.12),k*(across+.058));
                var stud=f.at(i+.28,-1.18,k*across);
                p.tube(STEEL,stud,stud.plus(Y.times(.084)),.051,0,8,true,true);
            }
        }
        for(int k=0;k<=fields;k++){
            if(k!=0 && k!=fields && (k%3)!=0)continue;
            double x=-k;
            f.box(p,SOLE,x-.43,x+.43,-1.47,-1.19,-1.08,1.08);
            f.box(p,WEB,x-.25,x+.25,-1.19,-.74,-.86,.86);
        }
        p.finish();
    }
    private static double saddleSeat(java.util.List<HorizontalTurbineCasing.Span> profiles,double at,int side){
        for(var span:profiles)if(at<=span.end()){
            var profile=span.at(at);
            return .88*(side>0?profile.a():profile.b());
        }
        throw new IllegalArgumentException("Saddle lies beyond final occupied section");
    }
    private static void alternator(Builder b,Builder lamp,Builder pilot,Axial f,int fields){
        double end=-fields-.47, a=.105, h=fields>1?SteamTrainFootprint.WIDE_ALTERNATOR_TOP:SteamTrainFootprint.BASE_ALTERNATOR_TOP,
                w=fields>1?SteamTrainFootprint.WIDE_ALTERNATOR_HALF:SteamTrainFootprint.BASE_ALTERNATOR_HALF;
        var p=b.part("square-shouldered-alternator-and-ventilation",COVER);
        // Transverse section through a real open cooling saddle. The two
        // inclined shoulders fall into recessed air beds either side of a
        // narrow ridge. Banks of blades bridge those beds, not a solid roof.
        double[] ys={-.87,-.60,.38,h-.43,h-.26,h-.19,h,h,h-.19,h-.26,h-.43,.38,-.60,-.87};
        double[] zs={-.56,-.78,-.97,-.90,-.73,-.25,-.19,.19,.25,.73,.90,.97,.78,.56};
        // Recess the two upper generator shoulders towards the field row:
        // they previously hid the entire coupling from an inclined camera.
        for(int i=0;i<ys.length;i++){
            int j=(i+1)%ys.length;
            var q=f.at(end+.13,ys[i],zs[i]*w);var v=f.at(end+.13,ys[j],zs[j]*w);
            int c=i==4||i==8?CHAR:i==6?PAINT:i==2||i==10?BONNET_LOW:WEB;
            double ai=a-.41*Math.clamp((ys[i]+.19)/.66,0,1);
            double aj=a-.41*Math.clamp((ys[j]+.19)/.66,0,1);
            face(p,c,q,v,f.at(aj,ys[j],zs[j]*w),f.at(ai,ys[i],zs[i]*w),
                 Y.times((ys[i]+ys[j])*.5).plus(f.side.times((zs[i]+zs[j])*.5)));
            var center=f.at(end+.13,0,0);face(p,PAINT,q,v,center,center,f.line.times(-1));
            center=f.at(a-.12,0,0);face(p,WEB,f.at(ai,ys[i],zs[i]*w),f.at(aj,ys[j],zs[j]*w),center,center,f.line);
        }
        int banks=max(1,fields);
        for(int block=0;block<banks;block++){
            double x=end+.21+block*(a-end-.69)/banks,z=end+.10+(block+1)*(a-end-.69)/banks;
            for(int s:new int[]{-1,1}){
                // Separate louvres turn the corner. Daylight between each
                // rib reveals the dark bed and the lower intake grille.
                for(int k=0;k<4;k++){
                    double u=x+.07+(z-x-.14)*k/3;
                    p.beam(k==0||k==3?BONNET_FLANK:FIN,f.at(u,h-.045,s*.22*w),f.at(u,h-.082,s*.68*w),.080,.095);
                    p.beam(BONNET_FLANK,f.at(u,h-.082,s*.68*w),f.at(u,h-.423,s*.91*w),.085,.09);
                }
                // Inside the two face planes, so this grille has actual depth.
                f.box(p,CHAR,x,z,-.27,.26,s*.963*w,s*.981*w);
                for(int k=0;k<3;k++){
                    // Short copper end-turns behind the three teeth, never a
                    // painted stripe pretending to be an open winding window.
                    double u=x+.105+(z-x-.21)*k/2;
                    // Flat faces of the bent end-turns sit behind the grille.
                    // Their visible width increases without pushing a coil
                    // through the ventilation bars, even on a narrow stator.
                    double depth=s*.988*w;
                    var normal=f.side.times(s);
                    face(p,RUST,f.at(u-.084,-.207,depth),f.at(u+.022,-.207,depth),
                         f.at(u+.090,.176,depth),f.at(u-.016,.176,depth),normal);
                    face(p,COPPER,f.at(u+.022,-.207,depth),f.at(u+.041,-.207,depth),
                         f.at(u+.109,.176,depth),f.at(u+.090,.176,depth),normal);
                    // The raised end folds back into the winding slot.
                    // Two short returns give the flat copper bar depth in a
                    // side/top view rather than painting it onto the intake.
                    face(p,RUST,f.at(u-.016,.176,depth),f.at(u+.109,.176,depth),
                         f.at(u+.103,.207,s*.963*w),f.at(u-.022,.207,s*.963*w),Y);
                    face(p,RUST,f.at(u-.084,-.207,depth),f.at(u-.016,.176,depth),
                         f.at(u-.022,.207,s*.963*w),f.at(u-.088,-.188,s*.963*w),f.line.times(-1));
                    f.box(p,WEB,x+.02,z-.02,-.235+k*.155,-.173+k*.155,s*.991*w,s*1.012*w);
                }
            }
        }
        p.tube(WEB,f.at(end+.12,0,0),f.at(end+.039,0,0),.66,0,12,true,true);
        p.tube(CHAR,f.at(end+.04,0,0),f.at(end+.019,0,0),.49,0,12,true,true);
        p.tube(STEEL,f.at(end+.019,0,0),f.at(end+.012,0,0),.47,.42,12,true,true);
        p.tube(RUST,f.at(end+.02,0,0),f.at(end-.001,0,0),.308,.226,12,true,true);
        p.tube(WEB,f.at(end+.02,0,0),f.at(end-.008,0,0),.206,0,12,true,true);
        // The actual field block ends .5 from centre. The former .47 model
        // termination left daylight at the cable; seat the cable in this bush.
        p.tube(CHAR,f.at(end+.03,0,0),f.at(-fields-.5,0,0),.167,.084,12,true,true);
        double t=-fields+.20;
        for(int s=0;s<2;s++)f.box(p,WEB,t-.24+s*.42,t-.17+s*.42,h-.25,h+.025,.25,.79);
        f.box(p,WEB,t-.24,t+.29,h+.015,h+.205,.21,.84);
        f.box(p,PAINT,t-.26,t+.32,h+.201,h+.249,.19,.86);
        for(int j=0;j<2;j++){
            var u=f.at(t+.01,h+.247,.35+j*.27);
            p.tube(PORCELAIN,u,u.plus(Y.times(.099)),.101,0,10,true,true);
            p.tube(COPPER,u.plus(Y.times(.085)),u.plus(Y.times(.156)),.067,0,10,true,true);
        }
        if(fields>0){
            // The offset junction box has an actual connection to the paid
            // endpoint beside it, rather than trim around a false socket.
            var tap=f.at(-fields,.53,0);
            var rise=f.at(-fields,h+.10,0);
            p.tube(CHAR,tap,rise,.13,.082,10,true,true);
            p.tube(COPPER,rise,f.at(t,h+.10,.26),.084,.055,10,true,true);
            p.tube(PORCELAIN,rise.minus(Y.times(.11)),rise.plus(Y.times(.023)),.145,.084,10,true,true);
        }
        // The junction box extends onto the center saddle, between the two
        // ventilation rows. Its narrow bezel never covers the louver ends.
        f.box(p,WEB,t-.38,t+.26,h+.107,h+.195,.108,.271);
        f.box(p,SOLE,t-.577,t+.552,h-.007,h+.216,-.110,.151);
        f.box(p,PAINT,t-.581,t+.556,h+.211,h+.240,-.114,.153);
        f.box(p,CHAR,t-.561,t+.539,h+.234,h+.250,-.095,.135);
        double from=t-.443,to=t+.517,left=-.091,right=.131;
        // Inactive windows and the separator walls are built into the bezel;
        // only the band of lit glass changes length under the walls.
        f.box(p,WEB,from,to,h+.247,h+.251,left,right);
        for(int bay=1;bay<4;bay++){
            double rib=from+bay*(to-from)*.25;
            f.box(p,CHAR,rib-.010,rib+.010,h+.250,h+.268,-.095,.135);
        }
        f.box(p,CHAR,t-.538,t-.468,h+.249,h+.269,-.027,.065);
        p.finish();
        var active=lamp.part("alternator-load-four-bay-meter",SERVICES);
        f.box(active,METER_GLASS,from,to,h+.250,h+.262,left,right);
        active.finish();
        var on=pilot.part("alternator-output-pilot",SERVICES);
        f.box(on,LIVE,t-.534,t-.472,h+.268,h+.275,-.023,.061);
        on.finish();
    }

    private record ValveFrame(Point spindle,Point line,Point out) {
        Point at(double x,double y,double z){return spindle.plus(line.times(x)).plus(Y.times(y)).plus(out.times(z));}
        void box(Part p,int c,double a,double b,double lo,double hi,double in,double side){
            var q=at(a,lo,in);var r=at(b,hi,side);
            p.box(c,min(q.x(),r.x()),q.y(),min(q.z(),r.z()),max(q.x(),r.x()),r.y(),max(q.z(),r.z()));
        }
    }

    static void raisedAdmission(Builder b,Builder motion,Point spindle,Point shaft,Point port,Direction face,Section section,
                                java.util.List<HorizontalTurbineCasing.Span> shell,int pipingSide,int bands){
        // Called only for a transverse first port. Inline and top ports keep the
        // existing close-fitted chest rather than spuriously growing a lateral branch.
        var radial=port.minus(spindle);
        var f=new ValveFrame(spindle,shaft,radial);
        var valve=b.part("flanged-admission-chest-and-elbow",SERVICES);
        double deck=min(1.27,section.cap()*.84+.17);
        double elbowY=min(1.88,deck+.59), pipeR=.218;
        var outside=CompoundTurbineModel.vector(face);
        valve.tube(WEB,port.plus(outside.times(.16)),port.plus(outside.times(.40)),.266,.145,12,true,true);
        valve.tube(BONNET_LOW,port.plus(outside.times(.386)),port.plus(outside.times(.5)),.281,.151,12,true,true);
        valve.tube(CHAR,port.plus(outside.times(.465)),port.plus(outside.times(.5)),.236,.152,12,true,true);

        // A lower flange keys into the split line of the paid inlet section.
        // The two cast cheeks leave the opening below the chest legible.
        for(int side:new int[]{-1,1}){
            double a=side*.231;
            f.box(valve,SOLE,a-.082,a+.082,.147,.253,.51,.793);
            valve.beam(WEB,f.at(a,.212,.68),f.at(a,.62,.82),.154,.189);
            f.box(valve,PAINT,a-.080,a+.080,.517,.610,.668,.921);
        }
        f.box(valve,SOLE,-.346,.459,.586,.659,.32,1.073);
        chestCasting(valve,f,deck);
        f.box(valve,CHAR,-.331,.435,deck+.004,deck+.017,.341,1.053);
        f.box(valve,PAINT,-.326,.435,deck+.013,deck+.032,.349,1.046);
        // Quiet, inset parting edge. Only the service face fasteners are bright.
        for(double side:new double[]{-.261,.370})for(double az:new double[]{.424,1.016}){
            var q=f.at(side,deck+.029,az);
            valve.tube(STEEL,q,q.plus(Y.times(.029)),.041,0,8,true,true);
        }

        // Purchased copper elbow mates two separate flange joints. Its lower
        // branch goes to the player's first real inlet; the return drops into
        // the raised bonnet rather than stopping above the casting.
        var head=f.at(0,elbowY,1);
        var end=f.at(0,elbowY,.345);
        var run=radial.times(-1);
        double bend=.209;var y=Y.times(bend);
        var root=f.at(0,.043,1);var seat=f.at(0,deck+.065,.345);
        formedTube(valve,COPPER,pipeR,shaft,new Point[]{root,head.minus(y),
                head.plus(run.times(bend*.293)).minus(y.times(.293)),head.plus(run.times(bend)),
                end.minus(run.times(bend)),end.minus(run.times(bend*.293)).minus(y.times(.293)),
                end.minus(y),seat},16);
        valve.tube(WEB,f.at(0,deck-.021,.345),f.at(0,deck+.077,.345),.283,.153,14,true,true);
        valve.tube(CHAR,f.at(0,deck+.066,.345),f.at(0,deck+.091,.345),.282,.178,14,true,true);
        valve.tube(RUST,f.at(0,deck+.085,.345),f.at(0,deck+.159,.345),.267,.178,14,true,true);
        valve.tube(RUST,f.at(0,deck-.205,1),f.at(0,deck-.125,1),.263,.177,14,true,true);

        // One impulse line: tap the connected pressure casting, run along
        // its service shoulder, then enter the stationary actuator sleeve.
        if(section.cap()>1.1)controlLine(valve,f,deck,shell,pipingSide,bands);

        // Open U-guide on the end side of the elbow: there is clear daylight
        // behind the copper crosshead, including at the real .108 maximum lift.
        double rod=.315,reach=.920;
        valve.tube(WEB,f.at(rod,deck-.007,reach),f.at(rod,deck+.111,reach),.133,.058,12,true,true);
        valve.tube(STEEL,f.at(rod,deck+.099,reach),f.at(rod,deck+.163,reach),.087,.050,10,true,true);
        for(double z:new double[]{.747,1.093}){
            f.box(valve,WEB,rod-.057,rod+.057,deck-.021,deck+.441,z-.043,z+.043);
            f.box(valve,BONNET_LOW,rod-.058,rod+.054,deck+.443,deck+.490,z-.055,z+.055);
        }
        f.box(valve,WEB,rod-.041,rod+.048,deck+.448,deck+.499,.747,1.093);
        valve.tube(CHAR,f.at(rod,deck+.450,reach),f.at(rod,deck+.507,reach),.067,.041,10,true,true);

        // A near-vertical outward dial is hung above the chest skirting,
        // outside the arc of the elbow. The moving index follows valve travel.
        var normal=radial.times(.983).plus(Y.times(.185));
        var gauge=f.at(.326,deck-.141,1.162);
        valve.beam(WEB,f.at(.343,deck-.192,1.037),gauge,.109,.093);
        valve.tube(WEB,gauge,gauge.plus(normal.times(.095)),.152,0,12,true,true);
        valve.tube(BONNET_FLANK,gauge.plus(normal.times(.085)),gauge.plus(normal.times(.115)),.143,.109,12,true,true);
        var dial=gauge.plus(normal.times(.104));
        valve.tube(PORCELAIN,dial.minus(normal.times(.019)),dial,.111,0,12,true,true);
        for(int k=0;k<3;k++){
            var u=dial.plus(normal.times(.005)).plus(shaft.times(-.058)).plus(Y.times(-.049+k*.052));
            valve.beam(CHAR,u,u.plus(shaft.times(k==1?.033:.024)),.012,.012);
        }
        // The genuine lower take-off enters the supporting frame; this is not
        // a new gameplay connection or an externally visible duplicate port.
        valve.beam(WEB,port.minus(Y.times(1.31)),f.at(0,.366,.91),.231,.236);
        valve.finish();

        var moving=motion.part("guided-inlet-crosshead-and-travel-index",SERVICES);
        moving.tube(FIN,f.at(rod,deck+.024,reach),f.at(rod,deck+.521,reach),.038,0,10,true,true);
        f.box(moving,COPPER,rod-.042,rod+.043,deck+.260,deck+.319,.800,1.040);
        f.box(moving,RIM,rod-.038,rod+.040,deck+.307,deck+.342,.811,1.029);
        moving.tube(RIM,f.at(rod,deck+.513,reach),f.at(rod,deck+.539,reach),.056,0,10,true,true);
        var index=dial.plus(normal.times(.024)).plus(Y.times(-.050));
        moving.beam(RUST,index.plus(shaft.times(-.037)),index.plus(shaft.times(.060)),.019,.022);
        moving.finish();
    }

    private static HorizontalTurbineCasing.Profile profileAt(java.util.List<HorizontalTurbineCasing.Span> shell,double x){
        for(var span:shell)if(x<=span.end())return span.at(x);
        return shell.getLast().to();
    }
    // Actual service-side wall at a given gauge elevation, including taper.
    private static double flank(HorizontalTurbineCasing.Profile shell,int side,double y){
        var ring=shell.loop();double outer=0;
        for(int i=0;i<11;i++){
            var a=ring[side>0?i:(ring.length-i)%ring.length];
            var b=ring[side>0?i+1:ring.length-i-1];
            if(y<min(a.rise(),b.rise())||y>max(a.rise(),b.rise()))continue;
            double dy=b.rise()-a.rise();
            if(abs(dy)<1e-8)outer=max(outer,max(abs(a.across()),abs(b.across())));
            else outer=max(outer,abs(a.across()+(b.across()-a.across())*(y-a.rise())/dy));
        }
        return outer;
    }
    private static void controlLine(Part p,ValveFrame f,double deck,java.util.List<HorizontalTurbineCasing.Span> shell,int side,int bands){
        var bay=HorizontalTurbineJoinery.bay(shell);
        double reach=bay==null?.57:clamp((bay.last()-bay.first())*.5+.26,.57,1.64);
        double tapX=max(shell.getFirst().start()+.10,bands-reach);
        if(bay!=null)for(double rib:new double[]{bay.ribA(),bay.ribB()})
            if(abs(tapX-rib)<bay.half()+.10)tapX=rib-bay.half()-.13;
        tapX=clamp(tapX,shell.getFirst().start()+.10,bands-.42);
        double x=tapX-bands;
        var tap=profileAt(shell,tapX);
        var ring=tap.loop();
        double y=(ring[side>0?6:ring.length-6].rise()+ring[side>0?7:ring.length-7].rise())*.5;
        double wall=flank(tap,side,y);
        // Keep clear of the finite ribs and of the existing large steam
        // elbow. If the casting narrows, dogleg in near the valve, not over
        // the inspection cover. All coordinates rotate/mirror with the inlet.
        double along=wall+.19;
        for(var span:shell)if(span.end()>=tapX&&span.start()<=bands-.39){
            for(double sample:new double[]{max(span.start(),tapX),min(span.end(),bands-.39)})
                along=max(along,flank(span.at(sample),side,y-.066)+.16);
        }
        // The inlet contracts below the broad pressure stage. Follow it down
        // instead of spanning the narrow shoulder at the broad section's height.
        double lead=min(-.43,x+.46),level=y,z0=along;
        if(lead<-.67){
            var c=profileAt(shell,bands+(lead-.39)*.5).loop();
            double shelf=(c[side>0?6:c.length-6].rise()+c[side>0?7:c.length-7].rise())*.5;
            double width=0;
            for(var s:shell)if(s.end()>=bands+lead&&s.start()<=bands-.39){
                for(double q:new double[]{max(s.start(),bands+lead),min(s.end(),bands-.39)})
                    width=max(width,flank(s.at(q),side,shelf-.066));
            }
            if(shelf<y-.075&&width+.158<along-.08){level=shelf;z0=width+.158;}
        }
        double around=max(1.319,z0);
        double rise=max(deck+.122,level+.065);
        var path=new Point[]{f.at(x,y,wall-.019),f.at(x,y,along-.079),
                f.at(x+.023,y,along-.023),f.at(x+.079,y,along),
                f.at(lead,level,z0),f.at(-.408,level,z0),
                f.at(-.346,level+(rise-level)*.11,z0+(around-z0)*.15),
                f.at(-.251,level+(rise-level)*.60,z0+(around-z0)*.73),
                f.at(-.158,rise,around),f.at(.378,rise,around),
                f.at(.449,rise,around-.021),f.at(.489,rise,around-.088),
                f.at(.489,deck+.087,.999),f.at(.483,deck+.076,.962),f.at(.417,deck+.068,.928)};
        formedTube(p,RUST,.061,Y,path,10,true);
        p.tube(RUST,f.at(x,y,wall-.022),f.at(x,y,wall+.058),.082,.059,10,true,true);
        // Find a real landing on the nearest shoulder of the same paid
        // casing. On steep reduced sections the flank may end *below* the
        // pipe; anchor the shoe on the terrace instead of dropping its clip.
        double begin=lead,end=-.438;
        if(begin>end){begin=x+.117;end=begin;}
        double cx=begin,fy=level,fz=z0,best=Double.MAX_VALUE;
        for(double t:new double[]{.48,.33,.66,.19,.08,0}){
            double at=begin+t*max(0,end-begin);
            var cross=profileAt(shell,bands+at).loop();
            for(int k=2;k<11;k++){
                var a=cross[side>0?k:cross.length-k];
                var h=cross[side>0?k+1:cross.length-k-1];
                double az=abs(a.across()),dz=abs(h.across())-az,dy=h.rise()-a.rise();
                double f0=clamp(((z0-az)*dz+(level-a.rise())*dy)/max(1e-9,dy*dy+dz*dz),0,1);
                double zz=az+dz*f0,yy=a.rise()+dy*f0;
                double score=hypot(zz-z0,yy-level)+abs(t-.48)*.11;
                if(score<best){best=score;cx=at;fz=zz;fy=yy;}
            }
        }
        var foot=f.at(cx,fy-.013,fz-.010);
        p.beam(WEB,foot,f.at(cx,level,z0),.069,.061);
        p.tube(WEB,f.at(cx-.043,level,z0),f.at(cx+.043,level,z0),.081,.059,10,true,true);
        // One fixed clip on the valve chest. It is independent of the rod.
        double z=1.043,near=min(around-.11,1.19);
        if(around-near<.31){
            f.box(p,WEB,.146,.207,deck+.016,rise-.034,z-.055,z);
            f.box(p,WEB,.146,.207,rise-.06,rise-.023,z-.009,near);
            f.box(p,WEB,.146,.207,rise-.060,rise-.023,near-.01,around);
            p.tube(WEB,f.at(.143,rise,around),f.at(.210,rise,around),.077,.059,10,true,true);
        }
    }

    private static void chestCasting(Part p,ValveFrame f,double deck){
        double[][] xy={{-.34,.359},{-.264,.282},{.367,.282},{.445,.359},{.445,1.027},{.377,1.105},{-.266,1.105},{-.34,1.028}};
        var normal=f.at(.05,0,.70);
        for(int k=0;k<xy.length;k++){
            var a=xy[k];var z=xy[(k+1)%xy.length];
            var q=f.at(a[0],.647,a[1]);var r=f.at(z[0],.647,z[1]);
            var u=f.at(a[0],deck-.059,a[1]);var v=f.at(z[0],deck-.059,z[1]);
            var hi=f.at(a[0]+(.05-a[0])*.058,deck+.005,a[1]+(.70-a[1])*.064);
            var hj=f.at(z[0]+(.05-z[0])*.058,deck+.005,z[1]+(.70-z[1])*.064);
            var out=q.plus(r).times(.5).minus(normal);out=new Point(out.x(),0,out.z());
            face(p,k==4?PAINT:WEB,q,r,v,u,out);
            face(p,BONNET_LOW,u,v,hj,hi,out.plus(Y));
            face(p,PAINT,hi,hj,f.at(.05,deck+.005,.70),f.at(.05,deck+.005,.70),Y);
        }
    }

    /// Shared mitred rings: no coincident caps or floating segments. Tangent
    /// averaging is local, so mirrored inlets keep the same seamless bends.
    private static void formedTube(Part p,int color,double radius,Point side,Point[] path,int sides){
        formedTube(p,color,radius,side,path,sides,false);
    }
    private static void formedTube(Part p,int color,double radius,Point side,Point[] path,int sides,boolean copperElbow){
        Point[] last=null;
        for(int i=0;i<path.length;i++){
            var ray=i==0?path[1].minus(path[0]):i+1==path.length?path[i].minus(path[i-1]):
                    unit(path[i].minus(path[i-1])).plus(unit(path[i+1].minus(path[i])));
            var forward=unit(ray);var up=unit(cross(forward,side));var across=unit(cross(up,forward));
            var ring=new Point[sides];
            for(int k=0;k<sides;k++){
                double theta=k*TAU/sides;
                ring[k]=path[i].plus(across.times(radius*cos(theta))).plus(up.times(radius*sin(theta)));
            }
            if(last!=null)for(int k=0;k<sides;k++){
                int j=(k+1)%sides;
                var normal=ring[k].minus(path[i]).plus(ring[j].minus(path[i]));
                int tint=copperElbow&&(i==2||i==3||i==path.length-4)&&normal.y()>radius*1.54?RIM:color;
                face(p,tint,last[k],last[j],ring[j],ring[k],normal);
            }
            last=ring;
        }
    }
    private static Point cross(Point a,Point b){
        return new Point(a.y()*b.z()-a.z()*b.y(),a.z()*b.x()-a.x()*b.z(),a.x()*b.y()-a.y()*b.x());
    }
    private static Point unit(Point a){return a.times(1.0/max(1e-9,sqrt(a.lengthSquared())));}

    private HorizontalTurbineFoundry(){}
}
