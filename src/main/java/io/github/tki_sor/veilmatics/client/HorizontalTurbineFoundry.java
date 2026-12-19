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
    private static final double[] SIDE={0,.49,.74,.94,1,1,.82,.58,-.58,-.82,-1,-1,-.94,-.74,-.49};
    private static final double[] HIGH={1,.965,.79,.50,.21,-.24,-.58,-.73,-.73,-.58,-.24,.21,.50,.79,.965};
    private record Axial(Point line,Point side) {
        Point at(double x,double y,double z){return HUB.plus(line.times(x)).plus(Y.times(y)).plus(side.times(z));}
        void box(Part p,int tint,double a,double b,double low,double high,double left,double right){
            var one=at(a,low,left);var two=at(b,high,right);
            p.box(tint,min(one.x(),two.x()),one.y(),min(one.z(),two.z()),max(one.x(),two.x()),two.y(),max(one.z(),two.z()));
        }
        Point sample(double at,Section d,int ring){
            double across=SIDE[ring]*.932*(SIDE[ring]<0?d.b():d.a());
            double up=HIGH[ring]*(HIGH[ring]<0?d.underside():d.cap()*.923);
            return at(at,up,across);
        }
    }
    static void staticGeometry(Builder b,Builder lamp,Direction toward,Point axis,int[] data,int fields){
        var f=new Axial(axis,CompoundTurbineModel.vector(SteamTrainFootprint.side(toward)));
        int n=data.length;
        stand(b,f,toward,data,fields);
        alternator(b,lamp,f,fields);
        var casework=b.part("high-and-low-pressure-split-casings",COVER);
        var seals=b.part("machined-horizontal-split-flanges",COVER);
        for(int i=1;i<=n;i++){
            var d=section(data,toward,i);var prev=i>1?section(data,toward,i-1):d;var next=i<n?section(data,toward,i+1):d;
            double x=i==1?.77:i-.5, z=i==n?n+.43:i+.5;
            // The two end rings converge, so a wider support meeting a
            // narrower casting carries one stepped flange, not a floating seam.
            var a=combine(d,prev,i==1?.73:1.0);var e=combine(d,next,i==n?.80:1.0);
            shell(f,casework,x,a,x+.15,d);shell(f,casework,x+.15,d,z-.15,d);shell(f,casework,z-.15,d,z,e);
            if(i==1)cap(f,casework,x,a,false);
            if(i==n)cap(f,casework,z,e,true);
            double seam=.13;
            for(int k:new int[]{-1,1}){
                double q=k<0?d.b():d.a(),qa=k<0?a.b():a.a(),qe=k<0?e.b():e.a();
                flange(f,seals,x,x+.15,qa,q,k,seam);flange(f,seals,x+.15,z-.15,q,q,k,seam);flange(f,seals,z-.15,z,q,qe,k,seam);
                var stop=f.at(i+.27,seam+.05,k*(q-.03));
                seals.tube(STEEL,stop,stop.plus(Y.times(.066)),.047,0,6,true,true);
                if(i==1||i==n||hp(i,n)!=hp(i-1,n)){
                    var bolt=f.at(i-.18,seam+.05,k*(q-.034));
                    seals.tube(STEEL,bolt,bolt.plus(Y.times(.066)),.047,0,6,true,true);
                }
            }
            boolean boundary=i==1||i==n||hp(i,n)!=hp(i-1,n);
            boolean panel=boundary||i==(n+1)/2||(n>=6&&(i&3)==0);
            if(panel) inspectionCover(b,f,i,d, i!=1&&i!=n);
            if(i==1||hp(i,n)!=hp(i+1,n)||d.cap()>prev.cap()+.18||d.cap()>next.cap()+.18)
                buttress(b,f,i,d,x,z);
        }
        casework.finish();seals.finish();
        var nose=b.part("split-thrust-bearing-plinth",FRAME);
        f.box(nose,SOLE,n+.58,n+1.43,-1.47,-.94,-.63,.63);
        f.box(nose,WEB,n+.72,n+1.35,-.99,-.19,-.37,.37);
        nose.tube(WEB,f.at(n+.66,0,0),f.at(n+1.31,0,0),.387,.104,12,true,true);
        nose.tube(STEEL,f.at(n+1.29,0,0),f.at(n+1.38,0,0),.32,.102,12,true,true);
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
            nose.beam(BONNET_FLANK,f.at(.15,-.17,z),f.at(.28,-.33,z),.052,.058);
            nose.beam(BONNET_FLANK,f.at(.62,-.33,z),f.at(.74,-.17,z),.052,.058);
        }
        nose.finish();
    }

    private static boolean hp(int i,int n){return i>n-max(1,n/2);}
    private static Section section(int[] codes,Direction dir,int i){
        return SteamTrainFootprint.dimensions(codes[codes.length-i],dir,!hp(i,codes.length));
    }
    private static Section combine(Section d,Section mate,double shrink){
        return new Section(min(d.a(),mate.a())*shrink,min(d.b(),mate.b())*shrink,
                min(d.cap(),mate.cap())*(shrink<1?.87:1),min(d.underside(),mate.underside()),d.shoulders());
    }
    private static void shell(Axial f,Part p,double x,Section a,double z,Section b){
        for(int i=0;i<SIDE.length;i++){
            int j=(i+1)%SIDE.length;double sy=(HIGH[i]+HIGH[j])*.5,sz=(SIDE[i]+SIDE[j])*.5;
            int c=sy>.76?BONNET_TOP:sy>.30?BONNET_FLANK:sy>.06?BONNET_LOW:sy>-.35?WEB:SOLE;
            face(p,c,f.sample(x,a,i),f.sample(x,a,j),f.sample(z,b,j),f.sample(z,b,i),Y.times(sy).plus(f.side.times(sz)));
        }
    }
    // Material IDs also select authored texels from the machinery palette.
    static final int BONNET_TOP=0xff88989b,BONNET_FLANK=0xff788d90,BONNET_LOW=0xff60767a,FIN=0xffa8b5af;
    private static void inspectionCover(Builder b,Axial f,int i,Section d,boolean shortPlate){
        var p=b.part("arched-service-door-"+i,COVER);
        double hi=d.cap()*.923, w=min(d.a(),d.b())*.24, x=i+(i==1?.11:0);
        double reach=shortPlate?.316:.24;
        // Cast, narrow inspection boss sits into the pressure dome; its step is
        // visible against the dome from above, without wrapping it in hoops.
        f.box(p,BONNET_LOW,x-reach-.055,x+reach+.055,hi-.064,hi+.022,-w-.06,w+.06);
        f.box(p,BONNET_TOP,x-reach,x+reach,hi+.018,hi+.066,-w,w);
        for(int s:new int[]{-1,1}){
            f.box(p,WEB,x-reach*.54,x+reach*.54,hi-.001,hi+.042,s*(w-.055),s*(w+.076));
            var ear=f.at(x-.033,hi+.070,s*(w-.078));
            p.tube(WEB,ear.minus(f.line.times(.044)),ear.plus(f.line.times(.044)),.112,.064,12,true,true);
        }
        p.finish();
    }
    private static void buttress(Builder b,Axial f,int i,Section d,double x,double end){
        var p=b.part("waisted-casting-webs-"+i,COVER);
        // Two tapered cast-in ribs: broad and flush at the load-bearing
        // joint, thinning before the crown. No top bands or repeated end caps.
        double at=min(end-.16,max(x+.16,i+.05));
        for(int s:new int[]{-1,1}){
            double q=s<0?d.b():d.a(),h=d.cap()*.923;
            double[] yy={.16,h*.48,h*.765,h*.89};
            double[] zz={q*.976,q*.912,q*.737,q*.525};
            double[] half={.158,.120,.078,.035};
            for(int k=1;k<yy.length;k++){
                var a=f.at(at-half[k-1],yy[k-1],s*zz[k-1]);var e=f.at(at+half[k-1],yy[k-1],s*zz[k-1]);
                var g=f.at(at+half[k],yy[k],s*zz[k]);var j=f.at(at-half[k],yy[k],s*zz[k]);
                face(p,BONNET_FLANK,a,e,g,j,f.side.times(s).plus(Y));
                var inset=f.side.times(-s*.08);
                face(p,WEB,a,a.plus(inset),j.plus(inset),j,f.line.times(-1));
                face(p,BONNET_LOW,e,g,g.plus(inset),e.plus(inset),f.line);
            }
        }
        p.finish();
    }
    private static void cap(Axial f,Part p,double x,Section d,boolean front){
        var hub=f.at(x,0,0);
        for(int i=0;i<SIDE.length;i++){
            int j=(i+1)%SIDE.length;
            var a=f.sample(x,d,i);var e=f.sample(x,d,j);
            face(p,HIGH[i]>.0?PAINT:WEB,a,e,hub,hub,f.line.times(front?1:-1));
        }
    }
    private static void flange(Axial f,Part p,double a,double b,double w,double z,int s,double y){
        for(int i=0;i<3;i++){
            double low=i==0?y-.112:i==1?y-.037:y-.015;
            double high=i==0?y-.037:i==1?y-.015:y+.070;
            double over=i==1?.018:.047;
            var p0=f.at(a,low,s*(w+over));var p1=f.at(b,low,s*(z+over));
            var p2=f.at(b,high,s*(z+over));var p3=f.at(a,high,s*(w+over));
            int paint=i==0?WEB:i==1?CHAR:BONNET_FLANK;
            face(p,paint,p0,p1,p2,p3,f.side.times(s));
            face(p,i==2?FIN:paint,p3,p2,f.at(b,high,s*z*.91),f.at(a,high,s*w*.91),Y);
            face(p,WEB,p1,p0,f.at(a,low,s*w*.91),f.at(b,low,s*z*.91),Y.times(-1));
        }
    }
    private static void face(Part p,int color,Point a,Point b,Point c,Point d,Point outward){
        var t=b.minus(a);var u=c.minus(a);
        var n=new Point(t.y()*u.z()-t.z()*u.y(),t.z()*u.x()-t.x()*u.z(),t.x()*u.y()-t.y()*u.x());
        if(n.x()*outward.x()+n.y()*outward.y()+n.z()*outward.z()>0)p.quad(color,a,b,c,d);
        else p.quad(color,b,a,d,c);
    }
    private static void stand(Builder b,Axial f,Direction dir,int[] data,int fields){
        var p=b.part("recessed-longitudinal-rails-and-cast-shoes",FRAME);int n=data.length;
        for(int k:new int[]{-1,1}){
            f.box(p,SOLE,-fields-.47,n+1.42,-1.38,-1.19,k*.37,k*.62);
            f.box(p,WEB,-fields-.46,n+1.40,-1.22,-1.06,k*.405,k*.564);
        }
        for(int i=1;i<=n;i++){
            var d=section(data,dir,i);var code=data[n-i];
            if(!d.shoulders())continue;
            boolean primary=i==1||i==n||hp(i,n)!=hp(i-1,n);
            if(!primary&&i%3!=0)continue;
            for(int k:new int[]{-1,1}){
                var across=min(k>0?d.a():d.b(),1.93);
                f.box(p,FIN,i-.39,i+.39,-1.47,-1.425,k*.48,k*(across+.102));
                f.box(p,SOLE,i-.40,i+.40,-1.425,-1.18,k*.39,k*(across+.11));
                f.box(p,WEB,i-.30,i+.31,-1.19,-.94,k*.53,k*across);
                p.beam(WEB,f.at(i,-1.15,k*(across-.08)),f.at(i,-.27,k*(across*.77)),.30,.37);
                p.beam(PAINT,f.at(i+.18,-1.12,k*(across-.12)),f.at(i+.18,-.22,k*(across*.78)),.11,.26);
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
    private static void alternator(Builder b,Builder lamp,Axial f,int fields){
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
                for(int k=0;k<3;k++)f.box(p,WEB,x+.02,z-.02,-.235+k*.155,-.174+k*.155,s*.973*w,s*w);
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
        // Vertical slit on the real junction box: the lit area scales upwards
        // from its fixed baseline as the measured field power increases.
        f.box(p,CHAR,t-.08,t+.10,h+.026,h+.191,.832,.855);
        p.finish();
        var active=lamp.part("loaded-alternator-indicator",SERVICES);
        f.box(active,LIVE,t-.050,t+.067,h+.033,h+.178,.853,.860);active.finish();
    }

    static void raisedAdmission(Builder b,Builder motion,Point spindle,Point port,Direction face,Point routeRoot){
        var valve=b.part("high-level-admission-elbow-and-steel-chest",SERVICES);
        var facing=CompoundTurbineModel.vector(face);
        var shift=port.minus(spindle);
        var radial=new Point(shift.x(),0,shift.z());
        if(radial.lengthSquared()<.03)radial=facing.y()==0?facing:new Point(0,0,1);
        radial=radial.times(1.0/sqrt(radial.lengthSquared()));
        var shoulder=spindle.plus(radial.times(.49));var elbow=port.plus(Y.times(1.87));
        var neck=shoulder.plus(Y.times(1.87));var l=port.plus(Y.times(1.11));
        valve.tube(WEB,port.plus(facing.times(.18)),port.plus(facing.times(.455)),.277,.141,12,true,true);
        valve.tube(COPPER,port.plus(Y.times(.08)),elbow,.237,.167,16,true,true);
        valve.tube(COPPER,elbow,neck,.237,.167,16,true,true);
        valve.tube(COPPER,neck,shoulder.plus(Y.times(1.20)),.237,.167,16,true,true);
        valve.tube(RIM,l.minus(Y.times(.087)),l.plus(Y.times(.074)),.281,.183,16,true,true);
        valve.tube(RIM,neck.minus(Y.times(.308)),neck.minus(Y.times(.191)),.28,.182,12,true,true);
        var o=port.plus(Y.times(.74));
        valve.box(WEB,o.x()-.36,o.y()-.27,o.z()-.35,o.x()+.36,o.y()+.22,o.z()+.35);
        valve.box(SOLE,o.x()-.40,o.y()-.29,o.z()-.40,o.x()+.40,o.y()-.216,o.z()+.4);
        var side=new Point(radial.z(),0,-radial.x());
        for(int s:new int[]{-1,1}){
            var lower=o.plus(side.times(s*.28)).minus(Y.times(.20));
            valve.beam(WEB,lower,lower.minus(radial.times(.26)).minus(Y.times(.27)),.12,.15);
        }
        var gauge=o.plus(radial.times(.352)).plus(Y.times(.07));
        var normal=radial.times(.84).plus(Y.times(.54));
        valve.tube(RUST,gauge,gauge.plus(normal.times(.145)),.165,0,12,true,true);
        var dial=gauge.plus(normal.times(.16));
        valve.tube(PORCELAIN,gauge.plus(normal.times(.142)),dial,.134,0,12,true,true);
        // Fixed scale for the mechanically linked valve-travel indicator.
        for(int k=-1;k<=1;k++){
            var tick=dial.plus(normal.times(.008)).plus(side.times(k*.073)).plus(Y.times(k==0?.09:.057));
            valve.beam(CHAR,tick,tick.minus(Y.times(.024)),.014,.014);
        }
        valve.beam(WEB,port.minus(Y.times(1.43)),o.minus(Y.times(.23)),.39,.32);
        valve.tube(WEB,routeRoot,routeRoot.plus(Y.times(.12)),.265,.15,12,true,true);
        valve.finish();
        var v=motion.part("sliding-raised-valve-stem",SERVICES);
        var handle=o.plus(radial.times(.20));
        v.tube(RIM,handle.plus(Y.times(.14)),handle.plus(Y.times(.46)),.051,0,8,true,true);
        v.tube(COPPER,handle.plus(Y.times(.421)),handle.plus(Y.times(.476)),.168,.131,12,true,true);
        v.beam(RIM,handle.plus(Y.times(.452)).minus(radial.times(.14)),handle.plus(Y.times(.452)).plus(radial.times(.14)),.038,.04);
        var index=dial.plus(normal.times(.017)).minus(Y.times(.062));
        v.beam(CHAR,index.minus(side.times(.069)),index.plus(side.times(.062)),.022,.020);
        v.finish();
    }

    private HorizontalTurbineFoundry(){}
}
