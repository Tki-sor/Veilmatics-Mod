package io.github.tki_sor.veilmatics.client;

import java.util.List;
import java.util.function.DoubleFunction;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import io.github.tki_sor.veilmatics.client.HorizontalTurbineFoundry.Axial;
import io.github.tki_sor.veilmatics.client.HorizontalTurbineCasing.Cross;
import io.github.tki_sor.veilmatics.client.HorizontalTurbineCasing.Profile;
import io.github.tki_sor.veilmatics.client.HorizontalTurbineCasing.Span;
import io.github.tki_sor.veilmatics.client.TurbineCastSurface.Corner;
import io.github.tki_sor.veilmatics.server.SteamTrainFootprint.Section;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.COVER;
import static io.github.tki_sor.veilmatics.client.TurbineCastSurface.*;
import static java.lang.Math.*;

/// Static joinery follows the actual cast section. Only the casing owns the
/// pressure shell; these parts remain independently hideable in cutaways.
final class HorizontalTurbineJoinery {
    private static final Point UP=new Point(0,1,0);
    private static final double SPLIT=.13;
    private static final int POCKET=0xff39484d, GASKET=0xff3b4c52, FLANK=0xff566b71,
            SHOULDER=0xff667e83, LID_CAST=0xff71878b, SPLIT_LIP=0xff819499,
            DRESSED=0xff95a6a7, STUD=0xffa4aeae;
    private HorizontalTurbineJoinery() {}

    static void details(Builder b,Axial f,List<Span> spans,int stages){
        details(b,f,spans,stages,0);
    }

    static void details(Builder b,Axial f,List<Span> spans,int stages,int pipingSide,Direction toward,int[] codes){
        details(b,f,spans,stages,pipingSide,
                x->HorizontalTurbineCasing.section(codes,toward,(int)clamp(floor(x+.5),1,stages)));
    }

    static void details(Builder b,Axial f,List<Span> spans,int stages,int pipingSide){
        details(b,f,spans,stages,pipingSide,x->null);
    }

    private static void details(Builder b,Axial f,List<Span> spans,int stages,int pipingSide,DoubleFunction<Section> limits){
        if(stages<1||spans.isEmpty())return;
        var flange=b.part("three-piece-machined-split-joint",COVER,SHEET);
        for(var s:spans)for(int sign:new int[]{-1,1})
            flange(flange,f,s,sign,s==spans.getFirst()||s==spans.getLast());
        for(int sign:new int[]{-1,1}){
            endFlange(flange,f,spans.getFirst().start(),spans.getFirst().from(),sign,false);
            endFlange(flange,f,spans.getLast().end(),spans.getLast().to(),sign,true);
        }
        flange.finish();

        var bay=bay(spans);
        if(bay==null)return;
        rib(b,f,spans,bay.ribA,bay.half,limits);
        if(bay.ribB-bay.ribA>.32)rib(b,f,spans,bay.ribB,bay.half,limits);
        lid(b,f,spans,bay.first,bay.last,bay.ribA+bay.half,bay.ribB-bay.half,pipingSide);
    }

    // Share load positions with the underframe; neither side needs to infer
    // where the other one bolted its structural supports.
    record Bay(double first,double last,double ribA,double ribB,double half){}
    static Bay bay(List<Span> spans){
        if(spans.isEmpty())return null;
        int begin=0,end=0,group=0;
        double best=0;
        for(int i=0;i<spans.size();i++){
            var s=spans.get(i);
            if(!s.mainPressure()){group=i+1;continue;}
            double width=s.end()-spans.get(group).start();
            if(width>best){best=width;begin=group;end=i;}
        }
        if(best<.90){
            // Some minimal foundry layouts have only a short broad part.
            // Use the longest physical section instead of a decoration in air.
            for(int i=0;i<spans.size();i++){
                var s=spans.get(i);
                if(s.end()-s.start()>best){best=s.end()-s.start();begin=end=i;}
            }
        }
        if(best<.81)return null;
        double first=spans.get(begin).start(),last=spans.get(end).end();
        double ribA=first+min(.34,best*.22),ribB=last-min(.34,best*.22);
        return new Bay(first,last,ribA,ribB,min(.107,best*.091));
    }
    private static Profile profile(List<Span> list,double x){
        for(var s:list)if(x<=s.end())return s.at(max(s.start(),x));
        return list.getLast().to();
    }
    private static double width(Profile p,int s){return s>0?p.a():p.b();}
    private static double lipInset(int band){return switch(band){case 0 -> .096;case 1 -> .059;default -> .115;};}
    private static void flange(Part p,Axial f,Span s,int side,boolean endSeat){
        double a=s.start(),b=s.end();
        double aw=width(s.from(),side),bw=width(s.to(),side);
        double ua=a,ub=ua+hypot(b-a,bw-aw);
        for(int i=0;i<3;i++){
            double lo=lipY(i),hi=lipY(i+1),over=lipInset(i);
            double va=side*(aw+over),vb=side*(bw+over);
            int c=i==0?FLANK:i==1?GASKET:SHOULDER;
            Point p0=f.at(a,lo,va),p1=f.at(b,lo,vb),p2=f.at(b,hi,vb),p3=f.at(a,hi,va);
            face(p,c,f.side().times(side),new Corner(p0,ua,lo),new Corner(p1,ub,lo),new Corner(p2,ub,hi),new Corner(p3,ua,hi));
            // No duplicate faces occur where the stacked widths overlap. The
            // exposed gasket step is formed by the unequal profiles.
            double undersideInner=i==2?lipInset(1):i==0?-.045:over;
            if(undersideInner<over)edge(p,f,a,b,aw,bw,side,lo,over,undersideInner,POCKET,false);
            double inner=i==0?lipInset(1):i==2?-.046:over;
            if(i==2){
                edge(p,f,a,b,aw,bw,side,hi,over,over-.043,SPLIT_LIP,true);
                if(endSeat)endSeat(p,f,a,b,aw,bw,side,hi,over-.043,inner);
                else edge(p,f,a,b,aw,bw,side,hi,over-.043,inner,SHOULDER,true);
            }else if(inner<over)edge(p,f,a,b,aw,bw,side,hi,over,inner,c,true);
        }
    }
    private static double lipY(int i){return switch(i){
        case 0 -> SPLIT-.134;case 1 -> SPLIT-.022;case 2 -> SPLIT+.013;default -> SPLIT+.074;
    };}
    private static void endFlange(Part p,Axial f,double x,Profile profile,int s,boolean front){
        double w=width(profile,s);
        for(int i=0;i<3;i++){
            double left=s*w,right=s*(w+lipInset(i)),lo=lipY(i),hi=lipY(i+1);
            face(p,i==1?GASKET:FLANK,f.line().times(front?1:-1),
                    new Corner(f.at(x,lo,left),left,lo),new Corner(f.at(x,lo,right),right,lo),
                    new Corner(f.at(x,hi,right),right,hi),new Corner(f.at(x,hi,left),left,hi));
        }
    }
    private static void edge(Part p,Axial f,double a,double b,double wa,double wb,int s,double y,
                             double edge,double seat,int c,boolean top){
        double u=a+hypot(b-a,wb-wa);
        face(p,c,UP.times(top?1:-1),
                new Corner(f.at(a,y,s*(wa+edge)),a,edge),new Corner(f.at(b,y,s*(wb+edge)),u,edge),
                new Corner(f.at(b,y,s*(wb+seat)),u,seat),new Corner(f.at(a,y,s*(wa+seat)),a,seat));
    }

    // Paint a single fastening on each exposed terminal flange. All patches
    // lie in the original top plane, replacing it rather than overlaying it.
    private static void endSeat(Part p,Axial f,double a,double b,double wa,double wb,int s,double y,
                                double outer,double inner){
        double m=(a+b)*.5,half=min(.043,(b-a)*.24);
        double l=m-half,r=m+half;
        double wl=wa+(wb-wa)*(l-a)/(b-a),wr=wa+(wb-wa)*(r-a)/(b-a);
        double cut=(outer+inner)*.5,w=min(.039,(outer-inner)*.32);
        edge(p,f,a,l,wa,wl,s,y,outer,inner,SHOULDER,true);
        edge(p,f,r,b,wr,wb,s,y,outer,inner,SHOULDER,true);
        edge(p,f,l,r,wl,wr,s,y,outer,cut+w,SHOULDER,true);
        edge(p,f,l,r,wl,wr,s,y,cut+w,cut-w*.40,STUD,true);
        edge(p,f,l,r,wl,wr,s,y,cut-w*.40,cut-w,FLANK,true);
        edge(p,f,l,r,wl,wr,s,y,cut-w,inner,SHOULDER,true);
    }

    // A web is part of the casting, not a separate dark strip. Sample the
    // same iron as its tread or riser; light the exposed ridge and shade only
    // the termination at the split. No additional geometry or geometry scan.
    private static int castLight(int base,int delta){
        return 0xff000000|((base>>16&255)+delta)<<16|((base>>8&255)+delta)<<8|(base&255)+delta;
    }

    // These one-texel returns are the rolled edges of a cast web. A hard
    // 90-degree face normal made them black even after matching the paint.
    // Blend the light direction around that edge, retaining a hard shadow
    // at the little turning corners and at the foot where it meets the split.
    private static Point fillet(Point sectionNormal,Point axial,double amount){
        Point m=sectionNormal.times(amount/sqrt(sectionNormal.lengthSquared())).plus(axial.times(1-amount));
        return m.times(1/sqrt(m.lengthSquared()));
    }

    private static void rib(Builder b,Axial f,List<Span> spans,double x,double half,DoubleFunction<Section> limits){
        var left=profile(spans,x-half);var right=profile(spans,x+half);
        var leftLimit=limits.apply(x-half);var rightLimit=limits.apply(x+half);
        var p=b.part("cast-load-bridge-at-"+x,COVER,SHEET);
        Cross[] a=left.loop(),z=right.loop();
        Point[] leftLip=new Point[a.length],rightLip=new Point[z.length];
        for(int j=0;j<a.length;j++){
            leftLip[j]=miter(f,x-half,a,j,leftLimit);rightLip[j]=miter(f,x+half,z,j,rightLimit);
        }
        double[] lv=shoulder(leftLip),rv=shoulder(rightLip);
        for(int j=0;j<a.length;j++){
            int k=(j+1)%a.length;
            Cross la=a[j],lb=a[k],ra=z[j],rb=z[k];
            if(min(min(la.rise(),lb.rise()),min(ra.rise(),rb.rise()))<SPLIT-.004)continue;
            double v0=lv[j],v1=rv[j],l1=lv[k],r1=rv[k];
            Point al=leftLip[j],bl=leftLip[k],ar=rightLip[j],br=rightLip[k];
            // Vertices depend on ordered contour edges, not height lookup:
            // real horizontal ledges retain their own outward-facing strips.
            Point n=f.side().times(la.rise()-lb.rise()).plus(UP.times(lb.across()-la.across()));
            double up=n.y()/max(1e-6,sqrt(n.lengthSquared()));
            double rise=(la.rise()+lb.rise()+ra.rise()+rb.rise())*.25;
            var iron=pressureInk(rise,(left.cap()+right.cap())*.5,up);
            boolean foot=min(min(la.rise(),lb.rise()),min(ra.rise(),rb.rise()))<=SPLIT+.008;
            int crest=castLight(iron,up>.85?9:up>.32?13:6);
            // The short axial cheeks inherit their own shoulder tone. They
            // used to be pocket-black from the crown all the way to the foot.
            int cheek=castLight(iron,foot?-2:up>.32?5:2);
            double softened=foot?.38:up>.85?.91:up>.32?.45:.80;
            face(p,crest,n,new Corner(al,x-half,v0),
                    new Corner(ar,x+half,v1),new Corner(br,x+half,r1),new Corner(bl,x-half,l1));
            Point el=f.at(x-half,la.rise(),la.across()),fl=f.at(x-half,lb.rise(),lb.across());
            Point er=f.at(x+half,ra.rise(),ra.across()),fr=f.at(x+half,rb.rise(),rb.across());
            double lDepth=span(al,el),rDepth=span(ar,er);
            face(p,cheek,f.line().times(-1),new Corner(el,0,v0),new Corner(al,lDepth,v0),new Corner(bl,span(bl,fl),l1),new Corner(fl,0,l1),fillet(n,f.line().times(-1),softened));
            face(p,cheek,f.line(),new Corner(er,0,v1),new Corner(ar,rDepth,v1),new Corner(br,span(br,fr),r1),new Corner(fr,0,r1),fillet(n,f.line(),softened));
        }
        p.finish();

        var studs=b.part("clamps-at-cast-web-"+x,COVER);
        for(int side:new int[]{-1,1})for(double offset:new double[]{-.164,.164}){
            // Two narrow square washers sit on each machined joint lip, with
            // conventional dark seats and one small bright stud face each.
            double mount=x+offset,z0=side*(width(profile(spans,mount),side)+.054);
            f.box(studs,POCKET,mount-.044,mount+.044,SPLIT+.070,SPLIT+.089,z0-.038,z0+.038);
            var from=f.at(mount,SPLIT+.087,z0);
            studs.tube(STUD,from,from.plus(UP.times(.031)),.033,0,6,true,true);
        }
        studs.finish();
    }

    private static Point miter(Axial f,double x,Cross[] loop,int i,Section limit){
        int n=loop.length;
        Cross p=loop[(i+n-1)%n],q=loop[i],r=loop[(i+1)%n];
        double dx=q.across()-p.across(),dy=q.rise()-p.rise(),ex=r.across()-q.across(),ey=r.rise()-q.rise();
        double dl=max(1e-6,hypot(dx,dy)),el=max(1e-6,hypot(ex,ey));
        double s=-dy/dl-ey/el,y=dx/dl+ex/el;
        double shoe=q.rise()<=SPLIT+.006?.060:.078;
        // Offset in the roof plane only. The shared vertex makes both
        // perpendicular tread faces meet even at a concave shoulder.
        double inv=shoe/max(.76,1+(dx*ex+dy*ey)/(dl*el));
        double shift=clamp(s*inv,-.091,.091), lift=clamp(y*inv,0,.092);
        double gain=1;
        if(limit!=null&&!fits(limit,q.across()+shift,q.rise()+lift)){
            double lower=0,upper=1;
            for(int k=0;k<12;k++){
                double t=(lower+upper)*.5;
                if(fits(limit,q.across()+shift*t,q.rise()+lift*t))lower=t;else upper=t;
            }
            gain=lower;
        }
        return f.at(x,q.rise()+lift*gain,q.across()+shift*gain);
    }

    /// Same occupied shoulder tiers as SteamTrainCastingSpace; the ribs do
    /// not reserve new air cells when their cast step sits just under a tread.
    private static boolean fits(Section limit,double z,double y){
        double half=z<0?limit.b():limit.a(),h=limit.cap();
        double allowed=y<.258?half+.06:y<h*.51-.002?half*.93:y<h*.79-.002?half*.77:half*.49;
        return y<h-.002&&abs(z)<allowed-.002;
    }

    private static void lid(Builder b,Axial f,List<Span> spans,double a,double z,double lo,double hi,int pipingSide) {
        double length=min(z-a,(hi-lo))*.84;
        if(length<.28)return;
        double mid=(lo+hi)*.5;
        Profile center=profile(spans,mid);double top=center.cap();
        if(abs(profile(spans,mid-length*.5).cap()-top)>.036||
                abs(profile(spans,mid+length*.5).cap()-top)>.036){
            // Keep an access hatch on one true top instead of spanning two
            // asymmetric roofs or bridging above a deliberately empty cell.
            double best=0;
            for(var s:spans){
                double u=max(lo,s.start()),v=min(hi,s.end());
                if(v-u>best&&abs(s.to().cap()-s.from().cap())<.012){best=v-u;mid=(u+v)*.5;top=s.at(mid).cap();}
            }
            length=best*.85;if(length<.24)return;
        }
        double start=mid-length*.5,end=mid+length*.5;
        var floor=profile(spans,mid);
        double wa=min(roofWidth(profile(spans,start),1),min(roofWidth(floor,1),roofWidth(profile(spans,end),1)));
        double wb=min(roofWidth(profile(spans,start),-1),min(roofWidth(floor,-1),roofWidth(profile(spans,end),-1)));
        double shift=(pipingSide==0?-.045:-pipingSide*.058);
        double left=max(-wb+.031,shift-.31),right=min(wa-.031,shift+.31);
        if(right-left<.20)return;
        var box=b.part("inset-inspection-cover-gasket-and-ear-bases",COVER);
        f.box(box,POCKET,start-.018,end+.018,top-.021,top+.014,left-.014,right+.014);
        box.finish();
        var panel=b.part("one-recessed-dressed-inspection-cover",COVER,SHEET);
        double y=top+.039,h=top+.012,trim=min(.046,(right-left)*.19);
        // The gasket is a closed contour at this actual lid, never a stripe
        // repeated on the casing sheet. Pick out only short dressed lands.
        double shortEdge=min((right-left)*.24,.125);
        top(panel,f,SPLIT_LIP,start,start+trim,left,right-shortEdge,y);
        top(panel,f,DRESSED,start,start+trim,right-shortEdge,right,y);
        top(panel,f,FLANK,end-trim,end,left,right,y);
        double l=start+trim,r=end-trim,glint=min((r-l)*.29,.18);
        top(panel,f,DRESSED,l,l+glint,left,left+trim,y);
        top(panel,f,SPLIT_LIP,l+glint,r,left,left+trim,y);
        top(panel,f,SHOULDER,l,r,right-trim,right,y);
        top(panel,f,LID_CAST,start+trim,end-trim,left+trim,right-trim,y);
        for(int s:new int[]{-1,1}){
            double e=s<0?start:end,t=s<0?left:right;
            face(panel,POCKET,f.line().times(s),new Corner(f.at(e,h,left),left,0),new Corner(f.at(e,h,right),right,0),
                    new Corner(f.at(e,y,right),right,y-h),new Corner(f.at(e,y,left),left,y-h));
            face(panel,POCKET,f.side().times(s),new Corner(f.at(start,h,t),start,0),new Corner(f.at(end,h,t),end,0),
                    new Corner(f.at(end,y,t),end,y-h),new Corner(f.at(start,y,t),start,y-h));
        }
        panel.finish();

        // One ear at each axial end; their holes let daylight through.
        if(length>=.42 && top>=.93){
            var ears=b.part("paired-inspection-lift-eyes",COVER);
            double along=(right+left)*.5;
            for(double x:new double[]{start+length*.22,end-length*.22}){
                f.box(ears,POCKET,x-.080,x+.080,y-.003,y+.025,along-.062,along+.062);
                Point toward=f.side().times(.030),p=f.at(x,y+.077,along);
                ears.tube(STUD,p.minus(toward),p.plus(toward),.065,.037,10,true,true);
            }
            ears.finish();
        }
    }
    private static double roofWidth(Profile p,int s){
        double edge=0;
        for(var q:p.loop())
            if(abs(q.rise()-p.cap())<.002)edge=max(edge,s*q.across());
        return edge;
    }
    private static void top(Part p,Axial f,int c,double a,double b,double lo,double hi,double y){
        face(p,c,UP,new Corner(f.at(a,y,lo),a,lo),new Corner(f.at(b,y,lo),b,lo),
                new Corner(f.at(b,y,hi),b,hi),new Corner(f.at(a,y,hi),a,hi));
    }
}
