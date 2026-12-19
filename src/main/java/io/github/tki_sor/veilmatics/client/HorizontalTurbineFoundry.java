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
            double across=SIDE[ring]*(SIDE[ring]<0?d.b():d.a());
            double up=HIGH[ring]*(HIGH[ring]<0?d.underside():d.cap());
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
            if(i==1||i==n||hp(i,n)!=hp(i-1,n)){
                var join=b.part("bolted-cover-joint-"+i,COVER);
                double hi=d.cap(), w=min(.43,d.a()*.22);
                f.box(join,WEB,i-.06,i+.087,hi-.17,hi-.02,-w,w);
                for(int k:new int[]{-1,1}){
                    var c=f.at(i+.027,hi-.04,k*.22);
                    join.tube(WEB,c.minus(f.side.times(.032)),c.plus(f.side.times(.032)),.115,.067,10,true,true);
                }
                join.finish();
            }
        }
        casework.finish();seals.finish();
        var nose=b.part("split-thrust-bearing-plinth",FRAME);
        f.box(nose,SOLE,n+.58,n+1.43,-1.47,-.94,-.63,.63);
        f.box(nose,WEB,n+.72,n+1.35,-.99,-.19,-.37,.37);
        nose.tube(WEB,f.at(n+.66,0,0),f.at(n+1.31,0,0),.387,.104,12,true,true);
        nose.tube(STEEL,f.at(n+1.29,0,0),f.at(n+1.38,0,0),.32,.102,12,true,true);
        // Short recess. No spanning roof across the rotating coupling.
        nose.tube(PAINT,f.at(.22,0,0),f.at(.33,0,0),.343,.116,12,true,true);
        nose.tube(PAINT,f.at(.63,0,0),f.at(.77,0,0),.338,.117,12,true,true);
        f.box(nose,WEB,.16,.31,-.97,-.18,-.34,.34);
        f.box(nose,WEB,.61,.80,-1.01,-.17,-.35,.35);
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
            int c=sy>.75?DOME:sy>.19?PAINT:sy>-.35?WEB:SOLE;
            face(p,c,f.sample(x,a,i),f.sample(x,a,j),f.sample(z,b,j),f.sample(z,b,i),Y.times(sy).plus(f.side.times(sz)));
        }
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
        p.beam(PAINT,f.at(a,y,s*(w+.012)),f.at(b,y,s*(z+.012)),.13,.095);
        p.beam(STEEL,f.at(a,y+.05,s*(w+.022)),f.at(b,y+.05,s*(z+.022)),.075,.037);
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
            for(int k:new int[]{-1,1}){
                var across=min(k>0?d.a():d.b(),1.93);
                f.box(p,SOLE,i-.40,i+.40,-1.47,-1.18,k*.39,k*(across+.11));
                f.box(p,WEB,i-.30,i+.31,-1.19,-.94,k*.53,k*across);
                p.beam(WEB,f.at(i,-1.15,k*(across-.08)),f.at(i,-.27,k*(across*.77)),.30,.37);
                p.beam(PAINT,f.at(i+.18,-1.12,k*(across-.12)),f.at(i+.18,-.22,k*(across*.78)),.11,.26);
                var stud=f.at(i+.28,-1.18,k*across);
                p.tube(STEEL,stud,stud.plus(Y.times(.084)),.051,0,8,true,true);
            }
        }
        for(int k=0;k<=fields;k++){
            double x=-k;
            f.box(p,SOLE,x-.43,x+.43,-1.47,-1.19,-1.08,1.08);
            f.box(p,WEB,x-.25,x+.25,-1.19,-.74,-.86,.86);
        }
        p.finish();
    }
    private static void alternator(Builder b,Builder lamp,Axial f,int fields){
        double end=-fields-.47, a=.19, h=fields>1?SteamTrainFootprint.WIDE_ALTERNATOR_TOP:SteamTrainFootprint.BASE_ALTERNATOR_TOP,
                w=fields>1?SteamTrainFootprint.WIDE_ALTERNATOR_HALF:SteamTrainFootprint.BASE_ALTERNATOR_HALF;
        var p=b.part("square-shouldered-alternator-and-ventilation",COVER);
        double[] ys={-.91,-.62,.57,h-.27,h,h,h-.27,.57,-.62,-.91};
        double[] zs={-.50,-.68,-1,-.96,-.72,.72,.96,1,.68,.50};
        for(int i=0;i<ys.length;i++){
            int j=(i+1)%ys.length;
            var q=f.at(end+.13,ys[i],zs[i]*w);var v=f.at(end+.13,ys[j],zs[j]*w);
            face(p,i==4?PAINT:i==3||i==5?DOME:WEB,q,v,f.at(a,ys[j],zs[j]*w),f.at(a,ys[i],zs[i]*w),
                 Y.times((ys[i]+ys[j])*.5).plus(f.side.times((zs[i]+zs[j])*.5)));
            var c=f.at(end+.13,0,0);face(p,PAINT,q,v,c,c,f.line.times(-1));
            c=f.at(a,0,0);face(p,WEB,f.at(a,ys[i],zs[i]*w),f.at(a,ys[j],zs[j]*w),c,c,f.line);
        }
        for(int block=1;block<=max(1,fields);block++){
            double x=-fields+(block-1)*.94, z=min(a-.16,x+.79);
            if(z-x<.2)continue;
            for(int s:new int[]{-1,1}){
                f.box(p,SOLE,x,z,-.22,.56,s*(w-.009),s*(w+.024));
                for(int k=0;k<5;k++){
                    double y=-.165+k*.138;
                    f.box(p,k==4?STEEL:PAINT,x+.028,z-.025,y,y+.059,s*(w+.020),s*(w+.115));
                }
            }
        }
        p.tube(WEB,f.at(end+.12,0,0),f.at(end+.039,0,0),.66,0,12,true,true);
        p.tube(CHAR,f.at(end+.04,0,0),f.at(end+.019,0,0),.49,0,12,true,true);
        p.tube(STEEL,f.at(end+.019,0,0),f.at(end+.012,0,0),.47,.42,12,true,true);
        p.tube(RUST,f.at(end+.02,0,0),f.at(end,0,0),.23,.16,10,true,true);
        double t=-fields+.20;
        f.box(p,WEB,t-.24,t+.29,h-.04,h+.225,.21,.84);
        f.box(p,PAINT,t-.26,t+.32,h+.219,h+.276,.19,.86);
        for(int j=0;j<2;j++){
            var u=f.at(t+.01,h+.275,.35+j*.27);
            p.tube(CHAR,u,u.plus(Y.times(.094)),.101,0,10,true,true);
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
        f.box(p,SOLE,t-.15,t+.16,h+.058,h+.131,.832,.856);
        p.finish();
        var active=lamp.part("loaded-alternator-indicator",SERVICES);
        f.box(active,LIVE,t-.11,t+.12,h+.077,h+.112,.849,.865);active.finish();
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
        var gauge=o.plus(radial.times(.346)).plus(Y.times(.05));
        valve.tube(SOLE,gauge,gauge.plus(radial.times(.115)),.156,0,12,true,true);
        valve.tube(PORCELAIN,gauge.plus(radial.times(.115)),gauge.plus(radial.times(.147)),.120,0,12,true,true);
        valve.beam(WEB,port.minus(Y.times(1.43)),o.minus(Y.times(.23)),.39,.32);
        valve.tube(WEB,routeRoot,routeRoot.plus(Y.times(.12)),.265,.15,12,true,true);
        valve.finish();
        var v=motion.part("sliding-raised-valve-stem",SERVICES);
        var handle=o.plus(radial.times(.20));
        v.tube(RIM,handle.plus(Y.times(.14)),handle.plus(Y.times(.46)),.051,0,8,true,true);
        v.tube(COPPER,handle.plus(Y.times(.421)),handle.plus(Y.times(.476)),.168,.131,12,true,true);
        v.beam(RIM,handle.plus(Y.times(.452)).minus(radial.times(.14)),handle.plus(Y.times(.452)).plus(radial.times(.14)),.038,.04);
        v.finish();
    }

    private HorizontalTurbineFoundry(){}
}
