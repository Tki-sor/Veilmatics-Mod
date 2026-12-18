package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.*;
import static java.lang.Math.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import io.github.tki_sor.veilmatics.simulation.SteamTrainCycle;
import java.util.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// The static steel and the rotating spindle share one assembly coordinate
/// system. Hidden construction cells provide the real stations and bores;
/// the outline is not another model glued onto each block.
public final class CompoundTurbineModel {
    private static final Point HUB=new Point(.5,.5,.5);
    private static final WeakHashMap<int[],Scene> CACHE=new WeakHashMap<>();
    private static final int IRON=0xff273c43, COVER_TOP=0xff58747a, COVER_BELT=0xff415c64;
    private static final int EDGE=0xff739299, DARK=0xff19292f, COPPER=0xffa8734f;
    private static final int PIN=0xffce945f, BLADE=0xff506f79, EDGE_BLADE=0xff8ca2a1;
    private static final int OXIDE=0xff677b73, WARM=0xff7e5843;
    private CompoundTurbineModel(){}

    public record Scene(Plan skin,Plan rotor,Plan coupling,Plan valve,Direction axis,double pressureHullTop) {
        /// An elevated service pipe is not the top of the pressure vessel itself.
        Mode view(double layer,boolean inspect) {
            return inspect||layer+1.0e-6<pressureHullTop?Mode.SECTION:Mode.FORMED;
        }
    }
    private record Terminal(Point p,Direction outside,List<Point> tube){}

    public static @Nullable Scene read(int[] data){
        if(data.length<10)return null;
        synchronized(CACHE){
            try { return CACHE.computeIfAbsent(data,CompoundTurbineModel::construct); }
            catch(IndexOutOfBoundsException|IllegalArgumentException invalid){ return null; }
        }
    }

    private static Scene construct(int[] data){
        var c=new Cursor(data);
        var direction=c.direction();
        var axis=vector(direction);
        int bands=c.take();
        if(bands<1||bands>SteamTrainCycle.MAX_STAGES)throw new IllegalArgumentException("Bad turbine stage count");
        int[] stages=new int[bands];
        for(int i=0;i<bands;i++)stages[i]=c.take();
        var counterpart=c.point();
        var inlet=c.port();
        var exhaust=c.take()==1?c.port():null;
        var coolers=new ArrayList<Point>();
        var coilPipes=new ArrayList<RisingPath>();
        if(c.i<data.length){
            int n=c.take();if(n<0||n>512)throw new IllegalArgumentException("Condenser area outside the formed plant");
            while(n-->0)coolers.add(c.point());
        }
        if(c.i<data.length){
            int n=c.take();if(n<0||n>512)throw new IllegalArgumentException("Exhaust manifold outside the formed plant");
            while(n-->0)coilPipes.add(new RisingPath(c.point(),c.point(),c.take()==1));
        }
        int fields=c.i<data.length?c.take():0;
        if(fields<0||fields>SteamTrainCycle.MAX_STAGES)throw new IllegalArgumentException("Field row outside assembly");
        var build=new Builder();var turn=new Builder();var spin=new Builder();var motion=new Builder();
        var basis=perpendicular(direction);
        var cross=right(axis,basis);
        // Cast only the outer ends. A field extends the enclosed winding
        // barrel, never the coupling or the castings on the turbine side.
        alternator(build,axis,basis,cross,fields);
        pressureCasing(build,axis,basis,cross,stages);
        endJournal(build,counterpart,axis,basis,cross);
        widenDiffusers(build,axis,direction,stages);
        mount(build,direction,axis,basis,cross,bands,fields);
        inletChest(build,motion,at(axis,bands),inlet,axis);
        if(exhaust!=null){
            var lastDisc=at(axis,1);
            // The outlet is a broad casting at the final pressure wheel, not
            // another inlet-sized hose. Follow its first real chest/port toward
            // wherever the player put the return; do not invent a second outlet.
            exhaustHood(build,lastDisc,axis,exhaust);
            service(build,"return-steam",lastDisc,exhaust,OXIDE);
        }
        condenserTail(build,coolers,coilPipes);

        var shaft=turn.part("continuous-spindle",WORKING);
        shaft.tube(EDGE,at(axis,-fields-.38),at(axis,bands+1.36),.073,0,12,true,true);
        shaft.tube(DARK,at(axis,-fields-.34),at(axis,.27),.181,.073,12,true,true);
        // The exposed coupling is a separately cached mesh. A sound pressure
        // vessel occludes every stage, so thousands of foil faces need not be
        // submitted just to show that the shaft is working in the normal view.
        var coupling=spin.part("visible-drive-coupling",WORKING);
        coupling.tube(EDGE,at(axis,.23),at(axis,.70),.075,0,12,true,true);
        // Two hubs joined by a single bolted disk; only this spindle and
        // its one copper timing key rotate. Both bearing caps stay fixed.
        coupling.tube(IRON,at(axis,.292),at(axis,.39),.132,.067,12,true,true);
        coupling.tube(EDGE,at(axis,.379),at(axis,.432),.163,.066,12,true,true);
        coupling.tube(DARK,at(axis,.429),at(axis,.493),.168,.069,12,true,true);
        coupling.tube(EDGE,at(axis,.487),at(axis,.525),.162,.066,12,true,true);
        coupling.tube(IRON,at(axis,.518),at(axis,.614),.122,.065,12,true,true);
        for(int i=0;i<4;i++){
            double t=TAU*i/4;var off=cross.times(cos(t)*.121).plus(basis.times(sin(t)*.121));
            coupling.tube(EDGE,at(axis,.363).plus(off),at(axis,.535).plus(off),.020,0,6,true,true);
        }
        var edge=basis.times(.165);
        coupling.beam(PIN,at(axis,.391).plus(edge),at(axis,.515).plus(edge),.054,.021).finish();
        for(int i=1;i<=bands;i++){
            int grade=stages[bands-i]&1;boolean hp=grade==0;
            var center=at(axis,i);
            double wheel=hp?.262:.334;
            shaft.tube(EDGE_BLADE,center.minus(axis.times(.13)),center.plus(axis.times(.16)),.135,.058,12,true,true);
            int vanes=hp?8:11;
            for(int j=0;j<vanes;j++){
                double angle=j*TAU/vanes;
                blade(shaft,center,axis,basis,cross,angle,wheel,hp);
            }
            shaft.tube(hp?IRON:WARM,center.minus(axis.times(.01)),center.plus(axis.times(.067)),wheel+.013,wheel-.035,12,true,true);
        }
        var mark=at(axis,bands+1.45).plus(basis.times(.116));
        shaft.box(COPPER,mark.x()-.032,mark.y()-.031,mark.z()-.030,
                   mark.x()+.032,mark.y()+.031,mark.z()+.030);
        shaft.finish();
        var skin=build.build();
        double top=skin.fragments().stream().filter(part->part.layer()==COVER)
                .mapToDouble(part->part.bounds().max().y()).max().orElse(Double.NEGATIVE_INFINITY);
        return new Scene(skin,turn.build(),spin.build(),motion.build(),direction,top);
    }
    /// A blade is a twisted foil with a broad root and a swept tip, rather than
    /// a rectangular wire spoke. The two pressure stages still use six quads
    /// per blade; moving mesh size, shaft speed and all server data are unchanged.
    private static void blade(Part p,Point center,Point axis,Point u,Point v,double a,double rim,boolean impulse){
        double sweep=impulse?.23:.43;
        var r0=u.times(cos(a)).plus(v.times(sin(a)));
        var r1=u.times(cos(a+sweep)).plus(v.times(sin(a+sweep)));
        var t0=v.times(cos(a)).minus(u.times(sin(a)));
        var t1=v.times(cos(a+sweep)).minus(u.times(sin(a+sweep)));
        var root=center.plus(r0.times(.112));var tip=center.plus(r1.times(rim-.005));
        var rLead=root.minus(axis.times(.124)).minus(t0.times(.047));
        var rTail=root.plus(axis.times(.105)).plus(t0.times(.072));
        var tLead=tip.minus(axis.times(impulse?.096:.086)).minus(t1.times(impulse?.043:.073));
        var tTail=tip.plus(axis.times(impulse?.119:.105)).plus(t1.times(impulse?.052:.088));
        var rootThickness=t0.times(.023);var tipThickness=t1.times(.012);
        var rl=rLead.plus(rootThickness);var rt=rTail.plus(rootThickness);
        var tl=tLead.plus(tipThickness);var tt=tTail.plus(tipThickness);
        int face=impulse?BLADE:EDGE_BLADE;
        p.quad(face,rLead,tLead,tTail,rTail).quad(COVER_BELT,rt,tt,tl,rl)
         .quad(EDGE_BLADE,rl,tl,tLead,rLead).quad(IRON,rTail,tTail,tt,rt)
         .quad(IRON,rLead,rTail,rt,rl).quad(EDGE,tl,tt,tTail,tLead);
    }
    private static void alternator(Builder build,Point axis,Point up,Point side,int fields){
        var p=build.part("alternator-body",COVER);
        double rear=-fields-.435,nose=.215;
        // The blunt end bell closes the actual last winding, not each input cell.
        shell(p,at(axis,rear+.065),at(axis,nose-.08),axis,up,side,.350,.350,12);
        shell(p,at(axis,rear),at(axis,rear+.066),axis,up,side,.295,.350,12);
        shell(p,at(axis,nose-.08),at(axis,nose),axis,up,side,.350,.286,12);
        p.tube(COVER_BELT,at(axis,rear-.015),at(axis,rear+.014),.302,.096,12,true,true);
        p.tube(IRON,at(axis,nose-.015),at(axis,nose+.022),.288,.104,12,true,true);
        // Long, deep longitudinal fins. Do not draw alternating ring bands.
        for(int i=0;i<12;i++){
            double a=i*TAU/12;var normal=up.times(cos(a)).plus(side.times(sin(a)));
            if(normal.y()<-.55)continue;
            var root=normal.times(.368);
            p.beam(DARK,at(axis,rear+.105).plus(root),at(axis,nose-.095).plus(root),.064,.085);
            var crest=normal.times(.401);
            p.beam(i%3==0?EDGE:COVER_TOP,at(axis,rear+.117).plus(crest),at(axis,nose-.105).plus(crest),.039,.031);
        }
        var last=at(axis,-fields);
        var cap=last.minus(axis.times(.410));var end=last.minus(axis.times(.499));
        p.tube(DARK,cap,end,.148,.085,8,true,true);
        p.tube(COPPER,end.plus(axis.times(.039)),end,.092,.052,8,true,true);
        // A stepped terminal box and short enclosed conduit sit on the
        // actual electrical end; neither claims cells beside the generator.
        var top=last.minus(axis.times(.16)).plus(up.times(.348)).plus(side.times(.095));
        oriented(p,IRON,top,axis,up,side,.156,.073,.135);
        oriented(p,EDGE,top.plus(up.times(.075)),axis,up,side,.165,.023,.142);
        if(fields>0){
            var radial=axis.y()!=0?new Point(1,0,0):new Point(0,1,0);
            p.tube(IRON,last.plus(radial.times(.358)),last.plus(radial.times(.461)),.103,.055,8,true,true);
            p.tube(COPPER,last.plus(radial.times(.46)),last.plus(radial.times(.498)),.086,.045,8,true,true);
        }
        p.finish();
    }
    private static void pressureCasing(Builder build,Point axis,Point up,Point side,int[] stages){
        final int n=stages.length;
        var p=build.part("steam-vessel",COVER);
        // These are cast pressure banks, not one collar per placed rotor.
        // Looking from the admission chest towards the coupling: a compact
        // inlet, a rising waist, then a single broad low-pressure shoulder.
        double start=.655,end=n+.435,length=end-start;
        double[] x={start,start+length*.065,start+length*.30,start+length*.40,
            start+length*.57,start+length*.68,start+length*.88,end};
        int first=stages[0]&1,last=stages[n-1]&1;
        double inlet=first==0?.289:.356;
        double exhaust=last==1?.460:.442;
        double[] r={exhaust*.93,exhaust,exhaust,exhaust*.862,exhaust*.846,
            max(inlet+.032,exhaust*.736),inlet+.012,inlet};
        for(int k=0;k+1<x.length;k++){
            shell(p,at(axis,x[k]),at(axis,x[k+1]),axis,up,side,r[k],r[k+1],16);
            for(int sign:new int[]{-1,1}){
                // The flange actually follows the split casting profile.
                var a=at(axis,x[k]).plus(side.times(sign*(r[k]-.004)));
                var b=at(axis,x[k+1]).plus(side.times(sign*(r[k+1]-.004)));
                var low=up.times(-.029);
                p.beam(IRON,a.plus(low),b.plus(low),.064,.035);
                p.beam(COVER_TOP,a,b,.071,.036);
            }
        }
        p.tube(IRON,at(axis,start),at(axis,start+.03),r[0],.128,16,true,true);
        p.tube(COVER_BELT,at(axis,end-.038),at(axis,end),inlet,.109,16,true,true);
        // Small service covers on the broad shoulder and inlet, not another
        // bright hoop around every blade. The narrow crown stays visible.
        for(double d:new double[]{.19,.83}){
            double t=start+length*d,rad=profileAt(x,r,t);
            var seat=at(axis,t).plus(up.times(rad-.014));
            oriented(p,IRON,seat,axis,up,side,min(length*.083,.145),.027,.106);
            oriented(p,COVER_TOP,seat.plus(up.times(.027)),axis,up,side,min(length*.074,.131),.016,.09);
        }
        for(double d:new double[]{.09,.28,.58,.86})for(int sign:new int[]{-1,1}){
            double t=start+length*d,rad=profileAt(x,r,t);
            var foot=at(axis,t).plus(side.times(sign*(rad-.003)));
            p.tube(EDGE,foot.plus(up.times(.017)),foot.plus(up.times(.048)),.026,.006,6,true,true);
        }
        p.finish();
    }
    private static double profileAt(double[] x,double[] r,double t){
        for(int i=0;i+1<x.length;i++)if(t<=x[i+1])return r[i]+(r[i+1]-r[i])*(t-x[i])/(x[i+1]-x[i]);
        return r[r.length-1];
    }
    /// All three basis vectors are signed Minecraft axes, including upright builds.
    private static void oriented(Part p,int color,Point c,Point axis,Point up,Point side,double halfA,double halfU,double halfS){
        double dx=abs(axis.x())*halfA+abs(up.x())*halfU+abs(side.x())*halfS;
        double dy=abs(axis.y())*halfA+abs(up.y())*halfU+abs(side.y())*halfS;
        double dz=abs(axis.z())*halfA+abs(up.z())*halfU+abs(side.z())*halfS;
        p.box(color,c.x()-dx,c.y()-dy,c.z()-dz,c.x()+dx,c.y()+dy,c.z()+dz);
    }
    private static void endJournal(Builder build,Point end,Point axis,Point up,Point side){
        var p=build.part("split-journal-and-admission-support",FRAME);
        for(int k=0;k<2;k++){
            var c=k==0?at(axis,.272):end.minus(axis.times(.10));
            double w=k==0?.133:.20;
            p.tube(IRON,c.minus(axis.times(.05)),c.plus(axis.times(.05)),w,.081,12,true,true);
            var foot=c.minus(up.times(w*.70));
            oriented(p,COVER_BELT,foot,axis,up,side,.054,.057,w);
            for(int sign:new int[]{-1,1}){
                var ear=c.plus(side.times(sign*w*.89));
                oriented(p,EDGE,ear,axis,up,side,.064,.027,.033);
            }
        }
        // Where the real end bearing occupies a full cell, its casting
        // carries the inlet, rather than exposing a cell-long black shaft.
        p.tube(IRON,end.minus(axis.times(.345)),end.plus(axis.times(.245)),.138,.071,12,true,true);
        p.tube(EDGE,end.plus(axis.times(.242)),end.plus(axis.times(.335)),.161,.085,12,true,true);
        p.finish();
    }
    private static void inletChest(Builder build,Builder motion,Point wheel,Terminal term,Point shaft){
        var y=new Point(0,1,0);var normal=vector(term.outside);
        var chest=build.part("live-steam-valve-chest",SERVICES);
        var at=term.p;
        if(abs(normal.y())<.01){
            // Enter the external flange on its true centre line. Turn the
            // last portion into the valve chest, before it goes to the wheel.
            chest.tube(IRON,at.plus(normal.times(.395)),at.plus(normal.times(.489)),.216,.120,12,true,true);
            chest.tube(COPPER,at.plus(normal.times(.166)),at.plus(normal.times(.394)),.165,.116,12,false,false);
            chest.tube(IRON,at.plus(normal.times(.121)),at.plus(normal.times(.173)),.200,.106,12,true,true);
        }
        chest.box(COVER_BELT,at.x()-.173,at.y()-.119,at.z()-.164,at.x()+.173,at.y()+.168,at.z()+.164);
        var stop=at.plus(y.times(.214));
        chest.tube(IRON,at.plus(y.times(.143)),stop,.129,.043,10,true,true);
        // Open yoke: its two standing legs remain still while the copper
        // spindle lifts. They are not two more decorative pressure rings.
        for(int sign:new int[]{-1,1}){
            var leg=at.plus(new Point(sign*.108,0,0));
            chest.beam(IRON,leg.plus(y.times(.183)),leg.plus(y.times(.36)),.044,.046);
        }
        chest.beam(EDGE,at.plus(new Point(-.125,.359,0)),at.plus(new Point(.125,.359,0)),.052,.048).finish();
        var gate=motion.part("live-admission-valve",SERVICES);
        gate.tube(PIN,at.plus(y.times(.17)),at.plus(y.times(.322)),.035,0,8,true,true);
        gate.tube(COPPER,at.plus(y.times(.30)),at.plus(y.times(.341)),.093,.023,10,true,true).finish();
        // In the three-part starter the external admission nozzle is coaxial
        // with the journal. The live manifold must bend into the upper chest,
        // not appear to pressurise the rotating shaft itself. Only offset the
        // pipe within the cells actually traversed by the service branch.
        var rise=(abs(shaft.y())<.5?y:new Point(1,0,0)).times(.179);
        var route=build.part("pressurized-steam",SERVICES);
        var points=new ArrayList<Point>();
        points.add(wheel.plus(rise));for(var node:term.tube)points.add(node.plus(rise));
        points.add(at.plus(rise));points.add(at);
        for(int i=0;i+1<points.size();i++){
            var from=points.get(i);var to=points.get(i+1);
            if(from.minus(to).lengthSquared()<.000001)continue;
            route.tube(COPPER,from,to,.135,.089,12,false,false);
            if(i==0){var outward=to.minus(from);var rim=from.plus(outward.times(.33));
                route.tube(IRON,rim,rim.plus(outward.times(.039)),.162,.094,12,true,true);}
        }
        route.finish();
    }
    private static Point at(Point axis,double s){return HUB.plus(axis.times(s));}
    private static Point vector(Direction d){return new Point(d.getStepX(),d.getStepY(),d.getStepZ());}
    private static Point perpendicular(Direction side){return side.getAxis().isVertical()?new Point(1,0,0):new Point(0,1,0);}
    private static Point right(Point a,Point b){return new Point(a.y()*b.z()-a.z()*b.y(),a.z()*b.x()-a.x()*b.z(),a.x()*b.y()-a.y()*b.x());}

    private static void shell(Part part,Point a,Point b,Point axis,Point u,Point v,double r1,double r2,int sides){
        // Continuous shell, with faceted alloy panels and no checkered voxel seams.
        for(int i=0;i<sides;i++){
            double low=i*TAU/sides,high=(i+1)*TAU/sides;
            var start=u.times(cos(low)).plus(v.times(sin(low)));
            var end=u.times(cos(high)).plus(v.times(sin(high)));
            double up=(start.y()+end.y())*.5;
            int color=axis.y()!=0?(i%6==2?COVER_TOP:COVER_BELT):up>.38?COVER_TOP:up<-.38?IRON:COVER_BELT;
            part.quad(color,a.plus(start.times(r1)),a.plus(end.times(r1)),b.plus(end.times(r2)),b.plus(start.times(r2)));
        }
    }
    /// Adjacent fitted stators make one widened expansion gallery. The broad
    /// contour only exists on an axis that actually has two paid cells.
    private static void widenDiffusers(Builder b,Point shaft,Direction axis,int[] pressureOrder) {
        int n=pressureOrder.length;
        for(int i=1;i<=n;i++){
            int radial=(pressureOrder[n-i]>>1)-1;
            if(radial<0||radial>=Direction.Axis.values().length)continue;
            var transverse=Direction.Axis.values()[radial];
            if(transverse==axis.getAxis())continue;
            int end=i;
            while(end<n&&(pressureOrder[n-end-1]>>1)-1==radial)end++;
            var wide=vector(Direction.fromAxisAndDirection(transverse,Direction.AxisDirection.POSITIVE));
            var thin=right(shaft,wide);
            var space=b.part("diffuser-gallery-"+i,COVER);
            var nose=at(shaft,i-.445);var tail=at(shaft,end+.445);
            var bevelFront=at(shaft,i-.275);var bevelRear=at(shaft,end+.275);
            ellipse(space,nose,bevelFront,wide,thin,.417,.855,.39);
            ellipse(space,bevelFront,bevelRear,wide,thin,.855,.855,.39);
            ellipse(space,bevelRear,tail,wide,thin,.855,.417,.39);
            space.beam(EDGE,bevelFront.plus(wide.times(.766)).plus(thin.times(.141)),
                bevelRear.plus(wide.times(.766)).plus(thin.times(.141)),.041,.032);
            space.beam(EDGE,bevelFront.minus(wide.times(.766)).plus(thin.times(.141)),
                bevelRear.minus(wide.times(.766)).plus(thin.times(.141)),.041,.032);
            space.finish();
            // Inner guide saddles physically present with the covers hidden.
            var guide=b.part("opposed-guide-vanes-"+i,WORKING);
            for(int j=i;j<=end;j++)for(int side:new int[]{-1,1}){
                var c=at(shaft,j).plus(wide.times(side*.42));
                guide.beam(DARK,c,c.plus(wide.times(side*.332)),.183,.21);
                guide.beam(COPPER,c.plus(wide.times(side*.264)).plus(thin.times(.085)),
                    at(shaft,j+.08).plus(wide.times(side*.39)).plus(thin.times(.19)),.068,.056);
            }
            guide.finish();i=end;
        }
    }
    private static void ellipse(Part part,Point a,Point b,Point u,Point v,
                                double x1,double x2,double y){
        for(int side=0;side<16;side++){
            double t=side*TAU/16, q=(side+1)*TAU/16;
            var p=u.times(cos(t));var r=u.times(cos(q));var j=v.times(y*sin(t));var k=v.times(y*sin(q));
            part.quad(side%8==1?EDGE:side%4==2?COVER_TOP:COVER_BELT,
                a.plus(p.times(x1)).plus(j),a.plus(r.times(x1)).plus(k),
                b.plus(r.times(x2)).plus(k),b.plus(p.times(x2)).plus(j));
        }
    }

    private static void mount(Builder build,Direction toward,Point axis,Point up,Point side,int span,int fields){
        var base=build.part("steel-cradle",FRAME);
        if(toward.getAxis().isHorizontal()){
            for(int sign:new int[]{-1,1}){
                var pad=side.times(sign*.297).plus(new Point(0,-.407,0));
                var left=at(axis,-fields-.477).plus(pad);var right=at(axis,span+1.465).plus(pad);
                base.beam(IRON,left,right,.075,.125);
                base.beam(DARK,left.plus(up.times(-.048)),right.plus(up.times(-.048)),.148,.034);
                base.beam(COVER_TOP,left.plus(up.times(.059)),right.plus(up.times(.059)),.136,.032);
                // Broad saddles transfer the LP drum and small HP chest
                // into the runner; a split journal supports the coupling.
                for(double station:new double[]{.78,span+.20, -.115}){
                    var from=at(axis,station).plus(pad).plus(up.times(.042));
                    var to=at(axis,station).plus(side.times(sign*.195)).minus(up.times(.218));
                    base.beam(IRON,from,to,.14,.157);
                }
                for(double step:new double[]{-fields,span+1}){
                    var from=at(axis,step).plus(pad);
                    var to=at(axis,step).plus(side.times(sign*.15)).plus(new Point(0,-.22,0));
                    base.beam(IRON,from,to,.113,.14);
                }
            }
            for(double step:new double[]{-fields,span+1}){
                var point=at(axis,step);
                base.box(IRON,point.x()-.43,.012,point.z()-.43,point.x()+.43,.074,point.z()+.43);
                var caps=build.detail("anchor-bolts-"+step,FRAME);
                for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                    double x=point.x()+sx*.347,z=point.z()+sz*.347;
                    caps.box(PIN,x-.033,.072,z-.034,x+.033,.103,z+.034);
                }
                caps.finish();
            }
        } else {
            var p=at(axis,toward.getStepY()>0?0:span+1);
            base.box(IRON,.06,p.y()-.488,.06,.94,p.y()-.353,.94);
            base.tube(EDGE,p.plus(new Point(0,-.36,0)),p.plus(new Point(0,-.06,0)),.328,.132,12,true,true);
        }
        base.finish();
    }

    private record RisingPath(Point from,Point to,boolean wet){}
    private static void condenserTail(Builder b,List<Point> fins,List<RisingPath> paths){
        if(fins.isEmpty())return;
        var pressure=b.part("internal-vapor-and-return-manifolds",SERVICES);
        for(var pipe:paths)pressure.tube(pipe.wet?WARM:OXIDE,pipe.from,pipe.to,pipe.wet?.189:.117,.074,10,false,false);
        pressure.finish();
        // Sweep complete connected rows of fins; side-elbows remain separate
        // rows and don't block the void beneath a cantilevered cooler.
        var positions=new LinkedHashSet<>(fins);
        var axes=List.of(new Point(0,1,0),new Point(1,0,0),new Point(0,0,1));
        int row=0;
        while(!positions.isEmpty()){
            var center=positions.getFirst();
            Point left=center,right=center,bearing=axes.getFirst();int length=1;
            for(var axis:axes){
                var begin=center;var end=center;int n=1;
                while(positions.contains(begin.minus(axis))){begin=begin.minus(axis);n++;}
                while(positions.contains(end.plus(axis))){end=end.plus(axis);n++;}
                if(n>length){length=n;left=begin;right=end;bearing=axis;}
            }
            for(var p=left;positions.contains(p);p=p.plus(bearing)){positions.remove(p);if(p.equals(right))break;}
            var root=left;var n=right;var axis=bearing;
            var u=axis.y()!=0?new Point(1,0,0):new Point(0,1,0);
            var v=right(axis,u);
            var housing=b.part("radiator-finned-body-"+row,FRAME);
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                var inset=u.times(.346*sx).plus(v.times(.335*sz));
                housing.beam(IRON,root.minus(axis.times(.43)).plus(inset),n.plus(axis.times(.43)).plus(inset),.117,.108);
            }
            housing.finish();
            var cooling=b.detail("water-coil-and-open-louvers-"+row,WORKING);
            for(int blade=-4;blade<=4;blade++){
                var over=u.times(blade*.069);
                cooling.beam(blade%3==0?COPPER:EDGE,root.minus(axis.times(.33)).plus(over).plus(v.times(.13)),
                        n.plus(axis.times(.33)).plus(over).plus(v.times(.13)),.029,.14);
                cooling.beam(OXIDE,root.minus(axis.times(.33)).plus(over).minus(v.times(.13)),
                        n.plus(axis.times(.33)).plus(over).minus(v.times(.13)),.029,.14);
            }
            cooling.finish();
            var headers=b.part("condenser-seats-"+row++,SERVICES);
            for(var p:List.of(root.minus(axis.times(.405)),n.plus(axis.times(.405))))
                headers.tube(COPPER,p.minus(axis.times(.06)),p.plus(axis.times(.06)),.329,.229,12,true,true);
            headers.finish();
        }
    }

    private static void exhaustHood(Builder build,Point disc,Point shaft,Terminal outlet) {
        var mouth=outlet.tube.isEmpty()?outlet.p:outlet.tube.getFirst();
        var flow=mouth.minus(disc);
        if(abs(flow.lengthSquared()-1)>.001)return;
        // Usually transverse; on an axial outlet use the alternate section basis.
        var side=right(shaft,flow);
        if(side.lengthSquared()<.1)side=flow.y()!=0?new Point(1,0,0):new Point(0,1,0);
        var across=right(flow,side);
        var mount=disc.plus(flow.times(.214));var knee=disc.plus(flow.times(.445));
        var throat=disc.plus(flow.times(.694));var hood=build.part("formed-lp-exhaust-hood",COVER);
        for(int i=0;i<10;i++){
            double a=TAU*i/10,b=TAU*(i+1)/10;
            var aw=side.times(cos(a));var bw=side.times(cos(b));
            var ah=across.times(sin(a));var bh=across.times(sin(b));
            var aa=mount.plus(aw.times(.393)).plus(ah.times(.344));
            var ab=mount.plus(bw.times(.393)).plus(bh.times(.344));
            var ka=knee.plus(aw.times(.287)).plus(ah.times(.226));
            var kb=knee.plus(bw.times(.287)).plus(bh.times(.226));
            var ta=throat.plus(aw.plus(ah).times(.176));var tb=throat.plus(bw.plus(bh).times(.176));
            int paint=aw.plus(ah).y()>.25?COVER_TOP:aw.plus(ah).y()<-.25?IRON:COVER_BELT;
            hood.quad(paint,aa,ab,kb,ka);hood.quad(paint,ka,kb,tb,ta);
        }
        hood.tube(IRON,throat.minus(flow.times(.018)),throat.plus(flow.times(.044)),.191,.153,10,true,true).finish();
    }

    private static void service(Builder b,String name,Point first,Terminal term,int color){
        var trunk=new ArrayList<Point>();
        trunk.add(first);trunk.addAll(term.tube);trunk.add(term.p);
        var route=b.part(name,SERVICES);
        for(int i=0;i+1<trunk.size();i++){
            var a=trunk.get(i);var z=trunk.get(i+1);
            route.tube(color,a,z,.173,.119,10,false,false);
            if(i>0){
                var back=a.minus(trunk.get(i-1));var forth=z.minus(a);
                if(!back.equals(forth)) {
                    route.tube(IRON,a.minus(back.times(.05)),a.plus(back.times(.13)),.208,.12,10,true,true);
                    route.tube(color,a,a.plus(forth.times(.117)),.181,.12,10,true,true);
                }
            }
        }
        route.finish();
    }

    private static final class Cursor {
        int i;final int[] v;
        Cursor(int[] source){v=source;}
        int take(){return v[i++];}
        Point point(){return new Point(take()+.5,take()+.5,take()+.5);}
        Direction direction(){return Direction.from3DDataValue(take());}
        Terminal port(){
            var at=point();var face=direction();var n=take();
            if(n<0||n>v.length)throw new IllegalArgumentException("Steam chamber path too long");
            var path=new ArrayList<Point>();
            while(n-->0)path.add(point());
            return new Terminal(at,face,List.copyOf(path));
        }
    }

    public static void submit(Scene shape,Mode mode,boolean detail,double ceiling,int light,double turns,float valveLift,
                              PoseStack pose,SubmitNodeCollector out){
        TurbineAlloyView.world(pose,out,shape.skin,mode,detail,ceiling,light);
        if(mode==Mode.RAW)return;
        pose.pushPose();pose.translate(0,.108*Math.clamp(valveLift,0,1),0);
        TurbineAlloyView.world(pose,out,shape.valve,mode,detail,ceiling,light);pose.popPose();
        pose.pushPose();
        var axis=shape.axis;
        pose.translate(.5,.5,.5);
        pose.last().rotateDegrees(switch(axis.getAxis()){case X->Axis.XP;case Y->Axis.YP;case Z->Axis.ZP;},
                (float)(Math.IEEEremainder(turns,1.0)*360*axis.getAxisDirection().getStep()));
        pose.translate(-.5,-.5,-.5);
        TurbineAlloyView.world(pose,out,shape.coupling,mode,detail,ceiling,light);
        if(mode!=Mode.FORMED)TurbineAlloyView.world(pose,out,shape.rotor,mode,detail,ceiling,light);
        pose.popPose();
    }
}
