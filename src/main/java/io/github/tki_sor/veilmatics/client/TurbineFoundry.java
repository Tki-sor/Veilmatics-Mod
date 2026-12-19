package io.github.tki_sor.veilmatics.client;
import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer.*;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import net.minecraft.core.Direction;
import java.util.List;

/// Paid casting supports may broaden either flank, independently of the active flow path.
final class TurbineFoundry {
    static final int SOLE=0xff263941,WEB=0xff354b56,PAINT=0xff4c6573,DOME=0xff597584;
    static final int STEEL=0xff91a5a7,CHAR=0xff1e292e,RUST=0xff86583f,PORCELAIN=0xffd9d4b4,LIVE=0xff68c9c4;
    private static final Point O=new Point(.5,.5,.5);
    private static final double[] W={0,.46,.79,.965,1,1,.83,.62,-.62,-.83,-1,-1,-.965,-.79,-.46};
    private static final double[] H={1,.96,.77,.49,.19,-.25,-.56,-.69,-.69,-.56,-.25,.19,.49,.77,.96};
    private record Frame(Point axis,Point up,Point side){
        Point at(double x,double y,double z){return O.plus(axis.times(x)).plus(up.times(y)).plus(side.times(z));}
        void box(Part p,int c,double a,double b,double l,double h,double w,double z){
            Point q=at(a,l,w),r=at(b,h,z);
            p.box(c,Math.min(q.x(),r.x()),Math.min(q.y(),r.y()),Math.min(q.z(),r.z()),Math.max(q.x(),r.x()),Math.max(q.y(),r.y()),Math.max(q.z(),r.z()));
        }
        boolean on(int code,Point v){for(var d:Direction.values())if(d.getStepX()==(int)v.x()&&d.getStepY()==(int)v.y()&&d.getStepZ()==(int)v.z())return ((code>>>3)&1<<d.get3DDataValue())!=0;return false;}
    }
    private record Ring(double x,double left,double right,double high,double low){}
    private static Point pt(Frame f,Ring r,int i){return f.at(r.x,H[i]*(H[i]>0?r.high:r.low),W[i]*(W[i]<0?r.left:r.right));}
    private static Ring ring(Frame f,double x,int code,int neighbour){
        boolean hp=(code&1)==0;double compact=hp?.337:.44,wide=hp?.752:.970;
        return new Ring(x,f.on(code&neighbour,f.side.times(-1))?wide:compact,f.on(code&neighbour,f.side)?wide:compact,hp?.335:.453,hp?.39:.455);
    }
    static void casing(Builder b,Point axis,Point up,Point side,int[] stages){
        var f=new Frame(axis,up,side);var p=b.part("split-steam-vessel",COVER);var flange=b.part("machined-split-line",COVER);
        var vanes=b.part("fixed-diaphragms",WORKING);int n=stages.length;
        for(int i=1;i<=n;i++){
            int code=stages[n-i],prev=i>1?stages[n-i+1]:0,next=i<n?stages[n-i-1]:0;boolean hp=(code&1)==0;
            double lo=i==1?.675:i-.5,hi=i==n?i+.411:i+.5;
            var ends=List.of(ring(f,lo,code,prev),ring(f,lo+.134,code,code),ring(f,hi-.138,code,code),ring(f,hi,code,next));
            for(int j=0;j<3;j++){
                var a=ends.get(j);var z=ends.get(j+1);
                for(int k=0;k<W.length;k++){
                    int v=(k+1)%W.length;
                    p.quad(k<2||k>=13?DOME:k<5||k>=10?PAINT:WEB,pt(f,a,k),pt(f,a,v),pt(f,z,v),pt(f,z,k));
                }
                for(int s:new int[]{-1,1})flange.beam(WEB,f.at(a.x,-.024,s*(s<0?a.left:a.right)),f.at(z.x,-.024,s*(s<0?z.left:z.right)),.057,.046);
            }
            for(int end=0;end<2;end++){
                if(end==0&&i>1&&(prev&1)==(code&1)||end==1&&i<n&&(next&1)==(code&1))continue;
                var r=ends.get(end==0?0:3);var c=f.at(r.x,0,0);
                for(int k=0;k<W.length;k++){int v=(k+1)%W.length;var x=pt(f,r,k);var y=pt(f,r,v);p.quad(WEB,end==0?y:x,end==0?x:y,c,c);}
            }
            if(i==1||i==n||(next&1)!=(code&1)){
                f.box(p,WEB,i-.145,i+.156,hp?.317:.430,hp?.352:.463,-.132,.132);
                var ears=b.detail("casting-lift-eyes-"+i,COVER);
                for(int s:new int[]{-1,1}){var c=f.at(i+s*.106,hp?.362:.455,0);ears.tube(WEB,c.minus(side.times(.030)),c.plus(side.times(.030)),.041,.022,8,true,true);} ears.finish();
            }
            if(f.on(code,up)){
                f.box(p,WEB,i-.403,i+.403,.34,.567,-.355,.355);
                f.box(p,PAINT,i-.322,i+.322,.56,.734,-.276,.276);
                f.box(p,STEEL,i-.252,i+.252,.729,.751,-.206,.206);
            }
            if(f.on(code,up.times(-1))){
                var under=b.part("underframe-shoe-"+i,FRAME);
                f.box(under,SOLE,i-.384,i+.384,-1.36,-1.20,-.34,.34);
                f.box(under,WEB,i-.24,i+.24,-1.22,-.35,-.23,.23);under.finish();
            }
            var c=f.at(i+.24,0,0);double radius=hp?.25:.32;
            vanes.tube(WEB,c.minus(axis.times(.018)),c.plus(axis.times(.018)),radius,radius-.035,12,true,true);
            for(int j=0;j<5;j++){double a=Math.TAU*j/5;var radial=up.times(Math.cos(a)).plus(side.times(Math.sin(a)));
                vanes.beam(STEEL,c.plus(radial.times(.124)),c.plus(radial.times(radius-.012)),.031,.022);}
        }
        flange.finish();vanes.finish();p.finish();
    }
    static void foundation(Builder b,Point axis,Point up,Point side,int[] stages,int fields){
        var f=new Frame(axis,up,side);var bed=b.part("cast-bedplate",FRAME);int n=stages.length;
        for(int s:new int[]{-1,1}){
            double z=s*.265;
            f.box(bed,SOLE,-fields-.476,n+1.38,-.485,-.367,z-.123,z+.123);
            f.box(bed,WEB,-fields-.458,n+1.36,-.374,-.301,z-.079,z+.079);
        }
        for(double[] limits:new double[][]{{-fields-.46,.19},{.72,1.25},{n+.58,n+1.39}}){
            double a=limits[0],z=limits[1];f.box(bed,SOLE,a,z,-.487,-.357,-.45,.45);
            f.box(bed,WEB,a+.03,z-.03,-.36,-.238,-.37,.37);f.box(bed,PAINT,a+.044,z-.044,-.249,-.224,-.371,.371);
        }
        for(int i=1;i<=n;i++)for(int s:new int[]{-1,1}){
            if(!f.on(stages[n-i],side.times(s)))continue;
            var foot=b.part("cast-wing-foot-"+i+"-"+s,FRAME);
            f.box(foot,SOLE,i-.424,i+.424,-.485,-.388,s*.348,s*1.09);
            f.box(foot,WEB,i-.352,i+.352,-.39,-.288,s*.345,s*.978);
            f.box(foot,PAINT,i-.329,i+.329,-.295,-.275,s*.345,s*.977);
            for(double x:new double[]{-.246,.246}){
                foot.beam(WEB,f.at(i+x,-.282,s*.91),f.at(i+x,-.077,s*.707),.09,.126);
                var bolt=f.at(i+x,-.384,s*1.033);foot.tube(STEEL,bolt,bolt.plus(up.times(.026)),.035,0,6,true,true);
            }
            foot.finish();
        }
        bed.finish();
    }
    static void alternator(Builder b,Builder active,Point axis,Point up,Point side,int fields){
        var f=new Frame(axis,up,side);double a=-fields-.451,z=.228;var p=b.part("alternator-body",COVER);
        f.box(p,WEB,a+.043,z-.02,-.287,.17,-.426,.426);f.box(p,PAINT,a+.043,z-.02,.165,.311,-.382,.382);
        f.box(p,WEB,a+.071,z-.038,.307,.349,-.308,.308);f.box(p,SOLE,a+.01,z-.006,-.327,-.260,-.455,.455);
        for(double at=a+.14;at<z-.079;at+=.56){
            double to=Math.min(at+.326,z-.06);if(to-at<.05)continue;
            for(int s:new int[]{-1,1}){f.box(p,CHAR,at,to,-.135,.148,s*.427,s*.435);
                for(int k=0;k<3;k++){double y=-.107+k*.105;f.box(p,k==2?STEEL:WEB,at+.012,to-.013,y,y+.032,s*.427,s*.46);}}
        }
        p.tube(WEB,f.at(a+.04,0,0),f.at(a-.009,0,0),.285,0,12,true,true);
        p.tube(CHAR,f.at(a-.008,0,0),f.at(a-.033,0,0),.197,0,12,true,true);
        p.tube(RUST,f.at(a-.032,0,0),f.at(a-.048,0,0),.103,.073,8,true,true);
        double x=-fields-.17;f.box(p,SOLE,x-.16,x+.164,.256,.420,.103,.393);
        f.box(p,PAINT,x-.174,x+.177,.414,.45,.089,.405);
        for(int k=0;k<2;k++){double off=.155+k*.157;
            p.tube(PORCELAIN,f.at(x-.057,.442,off),f.at(x-.057,.475,off),.040,0,8,true,true);
            p.tube(RUST,f.at(x-.057,.472,off),f.at(x-.057,.49,off),.025,0,8,true,true);
        }
        if(fields>0)p.tube(WEB,f.at(-fields+.09,.33,-.14),f.at(-fields,.499,0),.094,.047,8,true,true);
        var led=active.part("live-field-window",SERVICES);f.box(led,LIVE,x-.078,x+.078,.396,.411,.393,.4);led.finish();p.finish();
    }
    private TurbineFoundry(){}
}
