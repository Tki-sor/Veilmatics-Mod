package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.COVER;
import static io.github.tki_sor.veilmatics.client.TurbineFoundry.*;
import static java.lang.Math.*;

import java.util.ArrayList;
import java.util.List;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import io.github.tki_sor.veilmatics.client.HorizontalTurbineFoundry.Axial;
import io.github.tki_sor.veilmatics.server.SteamTrainFootprint;
import io.github.tki_sor.veilmatics.server.SteamTrainFootprint.Section;
import net.minecraft.core.Direction;

/// The pressure casting is one continuous folded skin. The model uses the
/// formed seats, not the preview sample dimensions or an enclosing cuboid.
final class HorizontalTurbineCasing {
    static final double SPLIT=.13;
    static final double FRONT=.85;
    private static final Point UP=new Point(0,1,0);
    record Cross(double across,double rise) {
        Cross toward(Cross next,double t){
            return new Cross(across+(next.across-across)*t,rise+(next.rise-rise)*t);
        }
    }
    // a and b are the actual half spans at the horizontal split; the cap
    // has already reserved clearance for the removable joinery above it.
    record Profile(Cross[] loop,double a,double b,double cap) {
        Profile toward(Profile next,double t){
            var ring=new Cross[loop.length];
            for(int i=0;i<ring.length;i++)ring[i]=loop[i].toward(next.loop[i],t);
            return new Profile(ring,a+(next.a-a)*t,b+(next.b-b)*t,cap+(next.cap-cap)*t);
        }
    }
    record Span(double start,double end,Profile from,Profile to,int stage,boolean mainPressure) {
        Profile at(double x){return from.toward(to,clamp((x-start)/(end-start),0,1));}
    }
    static Section section(int[] codes,Direction dir,int stage){
        int n=codes.length;
        return SteamTrainFootprint.dimensions(codes[n-stage],dir,stage<=n-max(1,n/2));
    }

    static List<Span> spans(int[] codes,Direction dir,int pipingSide){
        int n=codes.length;
        var run=new ArrayList<Span>(3*n);
        for(int i=1;i<=n;i++){
            var actual=section(codes,dir,i);
            var previous=i>1?section(codes,dir,i-1):actual;
            var next=i<n?section(codes,dir,i+1):actual;
            double start=i==1?FRONT:i-.5,end=i==n?n+.43:i+.5;
            var body=profile(actual,i==1?.79:i==n?.92:1,i==1?.73:i==n?.93:1,pipingSide);
            var entry=i==1?profile(actual,.68,.66,pipingSide)
                    :meeting(previous,actual,i-1,n,pipingSide);
            var exit=i==n?profile(actual,.77,.82,pipingSide)
                    :meeting(actual,next,i,n,pipingSide);
            // Keep the neck for most of the first seat. All other transitions
            // are short, meeting at exactly the same ring on a cell boundary.
            double lead=i==1?1.05:start+.16, tail=end-(i==1?.20:.16);
            if(tail<lead){var middle=(lead+tail)*.5;lead=middle-.025;tail=middle+.025;}
            boolean middle=i>1&&(i<n||n==2);
            run.add(new Span(start,lead,entry,body,i,middle));
            run.add(new Span(lead,tail,body,body,i,middle));
            run.add(new Span(tail,end,body,exit,i,middle));
        }
        return List.copyOf(run);
    }
    private static Profile meeting(Section a,Section b,int left,int n,int pipingSide){
        var minSeat=new Section(min(a.a(),b.a()),min(a.b(),b.b()),min(a.cap(),b.cap()),
                min(a.underside(),b.underside()),a.shoulders()&&b.shoulders());
        return profile(minSeat,left==1?.79:left==n-1?.92:1,left==1?.73:left==n-1?.93:1,pipingSide);
    }
    private static Profile profile(Section actual,double breadth,double height,int pipingSide){
        double a=.875*actual.a()*breadth,b=.875*actual.b()*breadth;
        double h=.835*actual.cap()*height;
        double bottom=actual.underside()*.675;
        double aa=min(a*(pipingSide>0?.480:.525),actual.a()*.49-.088);
        double bb=min(b*(pipingSide<0?.480:.525),actual.b()*.49-.088);
        var positive=side(a,min(.809*a,actual.a()*.77-.088),aa,h,bottom,1);
        var negative=side(b,min(.809*b,actual.b()*.77-.088),bb,h,bottom,-1);
        var ring=new Cross[positive.length+negative.length+2];
        ring[0]=new Cross(0,h);
        System.arraycopy(positive,0,ring,1,positive.length);
        ring[positive.length+1]=new Cross(0,-bottom);
        for(int i=0;i<negative.length;i++)ring[positive.length+2+i]=negative[negative.length-1-i];
        return new Profile(ring,a,b,h);
    }
    private static Cross[] side(double half,double flat,double ridge,double top,double bed,int sign){
        double first=(top-SPLIT)*.50+SPLIT, second=(top-SPLIT)*.76+SPLIT;
        double mid=.846*half;
        // Treads and risers are straight. The short bevels are measured in
        // blocks and do not spread across the whole shoulder on long models.
        double chamfer=min(.035,min(.043*half,(top-SPLIT)*.11));
        double c1=min(chamfer,(first-SPLIT)*.21);
        return new Cross[]{
                new Cross(sign*(ridge-chamfer),top),
                new Cross(sign*ridge,top-chamfer),
                new Cross(sign*ridge,second+chamfer),
                new Cross(sign*(ridge+chamfer),second),
                new Cross(sign*(flat-chamfer),second),
                new Cross(sign*flat,second-chamfer),
                new Cross(sign*flat,first+chamfer),
                new Cross(sign*(flat+chamfer),first),
                new Cross(sign*(half-c1),first),
                new Cross(sign*half,first-c1),
                new Cross(sign*half,SPLIT),
                new Cross(sign*half,-.222),
                new Cross(sign*(.925*half),-.25),
                new Cross(sign*mid,-.69*bed),
                new Cross(sign*(.62*half),-bed)
        };
    }

    static void add(Builder b,Axial frame,List<Span> spans){
        var skin=b.part("two-step-high-and-low-pressure-castings",COVER,TurbineCastSurface.SHEET);
        double[] distance=new double[spans.getFirst().from.loop.length];
        for(var span:spans) shell(frame,skin,distance,span);
        skin.finish();

        var ends=b.part("formed-pressure-end-plates",COVER,TurbineCastSurface.SHEET);
        var first=spans.getFirst();var last=spans.getLast();
        cap(frame,ends,first.start,first.from,.246,-1);
        cap(frame,ends,last.end,last.to,.284,1);
        ends.finish();

        var seal=b.part("fixed-labyrinth-and-pressed-shaft-collars",COVER);
        // Fixed seal, not part of either rotating coupling flange. Leave a
        // dark annular bore and a separate narrow steel ring at each end.
        seal.tube(WEB,frame.at(FRONT-.034,0,0),frame.at(FRONT+.018,0,0),.345,.132,16,true,true);
        seal.tube(CHAR,frame.at(FRONT-.050,0,0),frame.at(FRONT-.033,0,0),.251,.137,16,true,true);
        seal.tube(STEEL,frame.at(FRONT-.055,0,0),frame.at(FRONT-.049,0,0),.235,.195,16,true,true);
        seal.tube(CHAR,frame.at(FRONT-.044,0,0),frame.at(FRONT-.033,0,0),.191,.115,16,true,true);
        seal.tube(WEB,frame.at(last.end-.012,0,0),frame.at(last.end+.113,0,0),.306,.132,16,true,true);
        seal.tube(STEEL,frame.at(last.end+.087,0,0),frame.at(last.end+.119,0,0),.245,.192,16,true,true);
        seal.finish();
    }
    private static Point world(Axial frame,double x,Cross p){return frame.at(x,p.rise,p.across);}
    private static void shell(Axial frame,Part skin,double[] previous,Span span){
        var a=span.from.loop;var b=span.to.loop;int n=a.length;
        var p=new Point[n];var q=new Point[n];var next=new double[n];
        for(int i=0;i<n;i++){
            p[i]=world(frame,span.start,a[i]);q[i]=world(frame,span.end,b[i]);
            next[i]=previous[i]+TurbineCastSurface.span(p[i],q[i]);
        }
        double[] va=TurbineCastSurface.shoulder(p),vb=TurbineCastSurface.shoulder(q);
        for(int i=0;i<n;i++){
            int j=(i+1)%n;double ny=a[j].across-a[i].across,nz=a[i].rise-a[j].rise;
            var out=UP.times(ny).plus(frame.side().times(nz));
            double a1=i==n/2?va[i]+TurbineCastSurface.span(p[i],p[j]):va[j];
            double b1=i==n/2?vb[i]+TurbineCastSurface.span(q[i],q[j]):vb[j];
            int tint=TurbineCastSurface.pressureInk((a[i].rise+a[j].rise+b[i].rise+b[j].rise)*.25,
                    (span.from.cap+span.to.cap)*.5,ny/hypot(ny,nz));
            double a0=va[i],b0=vb[i];
            // Only the two exposed shelf lips pick up a machined edge. Sample short,
            // staggered wear marks at the same 16 px/block as the untouched casting,
            // using its existing bevel faces rather than an overlay or extra geometry.
            int facet=min(i,n-1-i);
            if(facet==5||facet==9){
                double mid=(facet==5?12.5:44.5)/16.0;
                double da=(a1-a0)*.5,db=(b1-b0)*.5;
                if(i>=n/2)mid+=2; // the reverse lip uses a different patch of paint
                a0=mid-da;a1=mid+da;
                b0=mid-db;b1=mid+db;
                tint=facet==5?0xff7b929c:0xff69828c;
            }
            TurbineCastSurface.face(skin,tint,out,
                    new TurbineCastSurface.Corner(p[i],previous[i],a0),
                    new TurbineCastSurface.Corner(p[j],previous[j],a1),
                    new TurbineCastSurface.Corner(q[j],next[j],b1),
                    new TurbineCastSurface.Corner(q[i],next[i],b0));
        }
        System.arraycopy(next,0,previous,0,n);
    }

    private static void cap(Axial frame,Part plate,double x,Profile p,double opening,int face){
        var loop=p.loop;var out=frame.line().times(face);
        for(int i=0;i<loop.length;i++){
            var a=loop[i];var b=loop[(i+1)%loop.length];
            // Use the same polygon at the mating ring. A well-defined
            // centreline makes the end face annular, not a solid shaft plug.
            var ia=inner(a,opening);var ib=inner(b,opening);
            double rise=(a.rise+b.rise)*.5;
            int tint=TurbineCastSurface.pressureInk(rise,p.cap,0);
            TurbineCastSurface.face(plate,tint,out,
                    capCorner(frame,x,a),capCorner(frame,x,b),
                    capCorner(frame,x,ib),capCorner(frame,x,ia));
        }
    }
    private static Cross inner(Cross p,double radius){
        double ratio=radius/hypot(p.across,p.rise);
        return new Cross(p.across*ratio,p.rise*ratio);
    }
    private static TurbineCastSurface.Corner capCorner(Axial f,double x,Cross p){
        return new TurbineCastSurface.Corner(world(f,x,p),p.across,p.rise);
    }
    private HorizontalTurbineCasing(){}
}
