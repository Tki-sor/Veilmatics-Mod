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
    private static final double[] SIDE={0,.27,.49,.64,.77,.875,.951,.989,1,1,.82,.58,-.58,-.82,-1,-1,-.989,-.951,-.875,-.77,-.64,-.49,-.27};
    private static final double[] HIGH={1,.990,.950,.873,.756,.605,.448,.310,.210,-.24,-.58,-.73,-.73,-.58,-.24,.210,.310,.448,.605,.756,.873,.950,.990};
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
        var casework=b.part("high-and-low-pressure-split-casings",COVER,TurbineCastSurface.SHEET);
        var sectionEnds=b.part("cast-steel-pressure-end-faces",COVER);
        double[] railDistance=new double[SIDE.length];
        var seals=b.part("machined-horizontal-split-flanges",COVER);
        for(int i=1;i<=n;i++){
            var d=section(data,toward,i);var prev=i>1?section(data,toward,i-1):d;var next=i<n?section(data,toward,i+1):d;
            double x=i==1?.77:i-.5, z=i==n?n+.43:i+.5;
            // The two end rings converge, so a wider support meeting a
            // narrower casting carries one stepped flange, not a floating seam.
            var a=combine(d,prev,i==1?.73:1.0);var e=combine(d,next,i==n?.80:1.0);
            shell(f,casework,railDistance,x,a,x+.15,d);shell(f,casework,railDistance,x+.15,d,z-.15,d);shell(f,casework,railDistance,z-.15,d,z,e);
            if(i==1)cap(f,sectionEnds,x,a,false);
            if(i==n)cap(f,sectionEnds,z,e,true);
            double seam=.13;
            for(int k:new int[]{-1,1}){
                double q=k<0?d.b():d.a(),qa=k<0?a.b():a.a(),qe=k<0?e.b():e.a();
                flange(f,seals,x,x+.15,qa,q,k,seam);flange(f,seals,x+.15,z-.15,q,q,k,seam);flange(f,seals,z-.15,z,q,qe,k,seam);
                // Clamp the joint at transitions, rather than ringing every
                // pressure stage in identical bright fasteners.
                if(i==1||i==n||hp(i,n)!=hp(i-1,n)||abs(d.a()-prev.a())>.15||abs(d.b()-prev.b())>.15){
                    double mid=(x+z)*.5;
                    for(double boltAt:new double[]{mid-.115,mid+.115}){
                        var base=f.at(boltAt,seam+.080,k*(.932*q+.036));
                        seals.tube(BONNET_LOW,base,base.plus(Y.times(.027)),.076,0,10,true,true);
                        seals.tube(STEEL,base.plus(Y.times(.026)),base.plus(Y.times(.096)),.053,0,6,true,true);
                    }
                }
            }
            boolean boundary=i==1||i==n||hp(i,n)!=hp(i-1,n);
            boolean panel=boundary||i==(n+1)/2||(n>=6&&(i&3)==0);
            if(panel) inspectionCover(b,f,i,d, i!=1&&i!=n);
            if(i==1||i==n||hp(i,n)!=hp(i+1,n)||d.cap()>prev.cap()+.18||d.cap()>next.cap()+.18||abs(d.a()-next.a())>.16||abs(d.b()-next.b())>.16)
                buttress(b,f,i,d,x,z);
        }
        casework.finish();sectionEnds.finish();seals.finish();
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
    private static void shell(Axial f,Part p,double[] traveled,double x,Section a,double z,Section b){
        int n=SIDE.length;
        var left=new Point[n];var right=new Point[n];var next=new double[n];
        for(int i=0;i<n;i++){
            left[i]=f.sample(x,a,i);right[i]=f.sample(z,b,i);
            next[i]=traveled[i]+TurbineCastSurface.span(left[i],right[i]);
        }
        var va=TurbineCastSurface.shoulder(left);var vb=TurbineCastSurface.shoulder(right);
        for(int i=0;i<n;i++){
            int j=(i+1)%n;double sy=(HIGH[i]+HIGH[j])*.5,sz=(SIDE[i]+SIDE[j])*.5;
            int c=castShade(sy,abs(left[i].y()-right[i].y())>.060||abs(a.a()-b.a())>.12?.974:1.);
            double vj=i==n/2?va[i]+TurbineCastSurface.span(left[i],left[j]):va[j];
            double wj=i==n/2?vb[i]+TurbineCastSurface.span(right[i],right[j]):vb[j];
            TurbineCastSurface.face(p,c,Y.times(sy).plus(f.side.times(sz)),
                    new TurbineCastSurface.Corner(left[i],traveled[i],va[i]),new TurbineCastSurface.Corner(left[j],traveled[j],vj),
                    new TurbineCastSurface.Corner(right[j],next[j],wj),new TurbineCastSurface.Corner(right[i],next[i],vb[i]));
        }
        System.arraycopy(next,0,traveled,0,n);
    }
    private static int castShade(double rise,double gain){
        // The lower iron seat, cool cast flank and lit bonnet have separate
        // value ranges. The broad crown stays bluer and dimmer than a dressed
        // steel edge. The sheet carries the casting grain, not panel seams.
        double flank=Math.clamp((rise+.51)/.89,0,1), crown=Math.clamp((rise-.35)/.60,0,1);
        flank=flank*flank*(3-2*flank);crown=crown*crown*(3-2*crown);
        double r=45+32*flank+50*crown,g=62+39*flank+49*crown,b=68+39*flank+48*crown;
        return 0xff000000|((int)round(r*gain)<<16)|((int)round(g*gain)<<8)|(int)round(b*gain);
    }
    // Material IDs also select authored texels from the machinery palette.
    static final int BONNET_TOP=0xff88989b,BONNET_FLANK=0xff788d90,BONNET_LOW=0xff60767a,FIN=0xffa8b5af;
    private static void inspectionCover(Builder b,Axial f,int i,Section d,boolean shortPlate){
        var p=b.part("arched-service-door-"+i,COVER);
        double hi=d.cap()*.923, w=min(d.a(),d.b())*.24, x=i+(i==1?.11:0);
        double reach=shortPlate?.316:.24;
        // Cast, narrow inspection boss sits into the pressure dome; its step is
        // visible against the dome from above, without wrapping it in hoops.
        f.box(p,SOLE,x-reach-.064,x+reach+.064,hi-.079,hi+.010,-w-.071,w+.071);
        f.box(p,WEB,x-reach-.055,x+reach+.055,hi+.008,hi+.024,-w-.06,w+.06);
        inspectionLid(p,f,x,reach,w,hi+.018,hi+.066);
        for(int s:new int[]{-1,1}){
            f.box(p,WEB,x-reach*.54,x+reach*.54,hi-.001,hi+.042,s*(w-.055),s*(w+.076));
            f.box(p,WEB,x-.135,x+.063,hi+.063,hi+.12,s*(w-.160),s*(w+.005));
            var ear=f.at(x-.033,hi+.17,s*(w-.078));
            p.tube(BONNET_LOW,ear.minus(f.line.times(.044)),ear.plus(f.line.times(.044)),.112,.064,12,true,true);
        }
        p.finish();
    }
    // Same outer box as the service lid. Its top is partitioned rather than
    // stamping coplanar decals over it: a one-texel machined catch on two short
    // edges, then quieter cast metal. The highlight belongs to this lid, not to
    // a repeating pressure-shell texture or to a fixed compass direction.
    private static void inspectionLid(Part p,Axial f,double x,double reach,double w,double lo,double hi){
        double a=x-reach,b=x+reach,edge=.056;
        for(int sign:new int[]{-1,1}){
            double z=sign*w,u=x+sign*reach;
            face(p,BONNET_LOW,f.at(a,lo,z),f.at(b,lo,z),f.at(b,hi,z),f.at(a,hi,z),f.side.times(sign));
            face(p,BONNET_LOW,f.at(u,lo,-w),f.at(u,lo,w),f.at(u,hi,w),f.at(u,hi,-w),f.line.times(sign));
        }
        face(p,WEB,f.at(a,lo,-w),f.at(b,lo,-w),f.at(b,lo,w),f.at(a,lo,w),Y.times(-1));
        // Avoid a bright rectangle: just the portions polished by lifting and
        // reseating the cover catch the light. All five top patches meet.
        lidFace(p,f,BONNET_TOP,a,a+edge,-w,.20*w,hi);
        lidFace(p,f,BONNET_FLANK,a,a+edge,.20*w,w,hi);
        lidFace(p,f,BONNET_TOP,a+edge,x+.18*reach,-w,-w+edge,hi);
        lidFace(p,f,BONNET_FLANK,x+.18*reach,b,-w,-w+edge,hi);
        lidFace(p,f,BONNET_FLANK,a+edge,b,-w+edge,w,hi);
    }
    private static void lidFace(Part p,Axial f,int c,double x,double z,double left,double right,double y){
        face(p,c,f.at(x,y,left),f.at(z,y,left),f.at(z,y,right),f.at(x,y,right),Y);
    }
    private static void buttress(Builder b,Axial f,int i,Section d,double x,double end){
        var p=b.part("waisted-casting-webs-"+i,COVER,TurbineCastSurface.SHEET);
        // Follow the very same polygon as the shell. Interpolating a rough
        // round approximation used to bury the top of each web *inside* the
        // bonnet, leaving a bare expanse of gray at ordinary camera distance.
        double at=(x+end)*.5;
        for(int sign:new int[]{-1,1}){
            double width=sign<0?d.b():d.a(),h=d.cap()*.923;
            double[] yn={.125,.30*h,.48*h,.627*h,.742*h,.798*h};
            double[] widthAt={.232,.214,.177,.143,.110,.071};
            double[] crown={.063,.092,.100,.084,.052,.006};
            double arc=.0;
            for(int k=1;k<yn.length;k++){
                Point[] low=rib(f,at,sign,width,h,yn[k-1],widthAt[k-1],crown[k-1]);
                Point[] high=rib(f,at,sign,width,h,yn[k],widthAt[k],crown[k]);
                double nextArc=arc+TurbineCastSurface.span(low[2],high[2]);
                double rise=(yn[k-1]+yn[k])/(2*h);
                for(int j=0;j<4;j++){
                    Point dir=f.side.times(sign).plus(Y.times(.42)).plus(f.line.times((j-1.5)*.30));
                    // Machined crest, cast middle, dark fillets where the web
                    // returns to the skin. Do not lighten the whole casing.
                    int c=castShade(rise,j==0?.76:j==1?1.25:j==2?1.045:.82);
                    TurbineCastSurface.face(p,c,dir,castCorner(f,low[j],arc),castCorner(f,low[j+1],arc),
                            castCorner(f,high[j+1],nextArc),castCorner(f,high[j],nextArc));
                }
                arc=nextArc;
            }
        }
        p.finish();
    }
    private static TurbineCastSurface.Corner castCorner(Axial f,Point p,double v){
        return new TurbineCastSurface.Corner(p,p.x()*f.line.x()+p.z()*f.line.z(),v);
    }
    private static Point[] rib(Axial f,double x,int sign,double width,double height,double y,double half,double raise){
        double yy=y/height;
        double side=1;
        for(int k=0;k+1<HIGH.length&&HIGH[k+1]>0;k++) if(yy<=HIGH[k]&&yy>=HIGH[k+1]){
            double t=(HIGH[k]-yy)/(HIGH[k]-HIGH[k+1]);
            side=SIDE[k]+t*(SIDE[k+1]-SIDE[k]);
            break;
        }
        double skin=side*width*.932;
        // Toes sink a few hundredths into the foundry skin. Chamfered edges
        // catch grazing light; the middle remains a broad cast-metal surface.
        return new Point[]{f.at(x-half,y,sign*(skin-.025)),f.at(x-half*.72,y,sign*(skin+raise*.71)),
            f.at(x-half*.31,y,sign*(skin+raise)),f.at(x+half*.53,y,sign*(skin+raise*.91)),
            f.at(x+half,y,sign*(skin-.025))};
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
        // Two genuine overhanging cast lips with an inset dark gasket. Width
        // is measured off the sidewall, not the centreline of each section:
        // the split remains equally legible across expanding pressure stages.
        for(int i=0;i<3;i++){
            double low=i==0?y-.164:i==1?y-.035:y+.010;
            double high=i==0?y-.035:i==1?y+.010:y+.082;
            double over=i==1?.061:i==0?.119:.138;
            var p0=f.at(a,low,s*(w*.932+over));var p1=f.at(b,low,s*(z*.932+over));
            var p2=f.at(b,high,s*(z*.932+over));var p3=f.at(a,high,s*(w*.932+over));
            int paint=i==0?WEB:i==1?CHAR:BONNET_FLANK;
            face(p,paint,p0,p1,p2,p3,f.side.times(s));
            var innerA=f.at(a,high,s*w*.88);var innerB=f.at(b,high,s*z*.88);
            if(i==2){
                // Only the outside of the top lip is machined. The recessed
                // gasket, broad cast bed and short highlight keep their order
                // where a narrower stage joins a wider one, on both flanks.
                var rimA=f.at(a,high,s*(w*.932+over-.055));
                var rimB=f.at(b,high,s*(z*.932+over-.055));
                face(p,BONNET_TOP,p3,p2,rimB,rimA,Y);
                face(p,BONNET_LOW,rimA,rimB,innerB,innerA,Y);
            }else face(p,paint,p3,p2,innerB,innerA,Y);
            face(p,WEB,p1,p0,f.at(a,low,s*w*.88),f.at(b,low,s*z*.88),Y.times(-1));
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
                p.beam(BONNET_LOW,f.at(i-.06,-.43,k*(across*.755)),f.at(i-.06,-.68,k*(across*.56)),.32,.157);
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
        // One upward-facing lens on the outer lip of the junction box,
        // clear of the two live terminals. Its dark dividers stay fixed.
        f.box(p,CHAR,t-.247,t+.299,h+.245,h+.262,.701,.862);
        for(int j=1;j<4;j++){
            double rib=t-.224+j*.125;
            f.box(p,WEB,rib-.008,rib+.008,h+.261,h+.272,.707,.855);
        }
        p.finish();
        var active=lamp.part("loaded-alternator-indicator",SERVICES);
        f.box(active,LIVE,t-.224,t+.276,h+.261,h+.267,.722,.842);active.finish();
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
        // Bought-in elbows turn over two mitres. Centres meet; an end cap
        // is never stacked inside the neighbouring bend.
        var cross=neck.minus(elbow);
        double reach=sqrt(cross.lengthSquared());
        if(reach>.05){
            var run=cross.times(1.0/reach);double r=min(.226,reach*.4);
            var a=elbow.minus(Y.times(r));var m=elbow.plus(run.times(r*.29)).minus(Y.times(r*.29));
            var c=elbow.plus(run.times(r));var e=neck.minus(run.times(r));
            var h=neck.minus(run.times(r*.29)).minus(Y.times(r*.29));var j=neck.minus(Y.times(r));
            // Shared rings at the elbow's mitres prevent pinholes and the
            // dark intersecting circles seen when cylinders merely overlap.
            formedElbow(valve,new Point[]{port.plus(Y.times(.08)),a,m,c,e,h,j,shoulder.plus(Y.times(1.14))},radial);
        }else valve.tube(COPPER,port.plus(Y.times(.08)),elbow,.228,.149,16,true,true);
        valve.tube(WEB,shoulder.plus(Y.times(1.12)),shoulder.plus(Y.times(1.28)),.307,.134,14,true,true);
        valve.tube(RIM,shoulder.plus(Y.times(1.27)),shoulder.plus(Y.times(1.34)),.286,.159,14,true,true);
        valve.tube(RIM,l.minus(Y.times(.087)),l.plus(Y.times(.074)),.281,.183,16,true,true);
        valve.tube(RIM,neck.minus(Y.times(.308)),neck.minus(Y.times(.191)),.28,.182,12,true,true);
        var o=port.plus(Y.times(.74));
        var side=new Point(radial.z(),0,-radial.x());
        // Short straight valve chest, its bonnets and the guide bridge are
        // separately cast pieces. The octagonal shoulder seats against the
        // elbow instead of leaving an isolated U-bend above the machine.
        var dn=o.minus(radial.times(.248)); var up=o.plus(radial.times(.259));
        valve.tube(WEB,dn,up,.369,0,8,true,true);
        valve.tube(BONNET_LOW,dn.minus(radial.times(.071)),dn,.386,0,8,true,true);
        valve.tube(WEB,up,up.plus(radial.times(.086)),.311,0,10,true,true);
        valve.tube(BONNET_FLANK,up.plus(radial.times(.082)),up.plus(radial.times(.131)),.264,0,10,true,true);
        var stemSeat=o.plus(radial.times(.20));
        valve.tube(WEB,stemSeat.plus(Y.times(.168)),stemSeat.plus(Y.times(.26)),.225,.057,12,true,true);
        valve.tube(RUST,stemSeat.plus(Y.times(.261)),stemSeat.plus(Y.times(.316)),.187,.060,12,true,true);
        for(int s:new int[]{-1,1}){
            var lug=stemSeat.plus(side.times(s*.17));
            valve.beam(WEB,lug.plus(Y.times(.178)),lug.plus(Y.times(.348)),.068,.079);
            valve.beam(BONNET_LOW,lug.plus(Y.times(.343)),stemSeat.plus(Y.times(.343)),.067,.078);
        }
        valve.tube(STEEL,stemSeat.plus(Y.times(.309)),stemSeat.plus(Y.times(.385)),.092,.054,10,true,true);
        for(int s:new int[]{-1,1}){
            var lower=o.plus(side.times(s*.28)).minus(Y.times(.20));
            valve.beam(WEB,lower,lower.minus(radial.times(.26)).minus(Y.times(.27)),.12,.15);
        }
        var takeoff=o.plus(radial.times(.215)).plus(side.times(.136));
        var gauge=o.plus(radial.times(.359)).plus(side.times(.125)).plus(Y.times(.106));
        valve.tube(RUST,takeoff,gauge,.070,0,8,true,true);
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
        v.tube(STEEL,handle.plus(Y.times(.26)),handle.plus(Y.times(.46)),.048,0,8,true,true);
        v.tube(COPPER,handle.plus(Y.times(.421)),handle.plus(Y.times(.476)),.168,.131,12,true,true);
        v.beam(RIM,handle.plus(Y.times(.452)).minus(radial.times(.14)),handle.plus(Y.times(.452)).plus(radial.times(.14)),.038,.04);
        var index=dial.plus(normal.times(.017)).minus(Y.times(.062));
        v.beam(CHAR,index.minus(side.times(.069)),index.plus(side.times(.062)),.022,.020);
        v.finish();
    }

    private static void formedElbow(Part p,Point[] path,Point radial){
        Point across=new Point(radial.z(),0,-radial.x());Point[] last=null;
        for(int i=0;i<path.length;i++){
            var ray=i==0?path[1].minus(path[0]):i+1==path.length?path[i].minus(path[i-1]):
                    unit(path[i].minus(path[i-1])).plus(unit(path[i+1].minus(path[i])));
            var t=unit(ray);
            var up=unit(new Point(t.y()*across.z()-t.z()*across.y(),t.z()*across.x()-t.x()*across.z(),t.x()*across.y()-t.y()*across.x()));
            var ring=new Point[16];
            for(int k=0;k<16;k++){
                double theta=k*PI/8;
                ring[k]=path[i].plus(across.times(.227*cos(theta))).plus(up.times(.227*sin(theta)));
            }
            if(last!=null)for(int k=0;k<16;k++){
                int j=(k+1)&15;
                face(p,COPPER,last[k],last[j],ring[j],ring[k],ring[k].minus(path[i]).plus(ring[j].minus(path[i])));
            }
            last=ring;
        }
    }
    private static Point unit(Point a){return a.times(1.0/max(1e-9,sqrt(a.lengthSquared())));}

    private HorizontalTurbineFoundry(){}
}
