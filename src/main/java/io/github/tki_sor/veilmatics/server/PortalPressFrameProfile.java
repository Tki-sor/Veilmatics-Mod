package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/// Datum used by both static collision and the visible native crown. In the
/// local frame, X follows the main shaft, Y is up and Z crosses the press.
public final class PortalPressFrameProfile {
    private PortalPressFrameProfile() {}

    public static final double WINDOW_HALF = .23;
    public static final double JOURNAL_OUTER = .145, JOURNAL_HOLE = .094, JOURNAL_WIDTH = .16;
    public enum Metal { SHADOW, STEEL, EDGE }
    public record Chord(AABB box, Metal metal) {}

    /// Continuous upper side flanges at both edges clear even the .475
    /// true maximum rotor envelope. The lower chords are only pocketed
    /// at real shaft-work stations, not along the unoccupied extension.
    public static List<Chord> chords(double from,double to,double floor,double axis,List<Double> windows){
        if(!(to>from))return List.of();
        var result=new ArrayList<Chord>();
        mirror(result,from,to,floor,axis,.865,.990,.3725,.436,Metal.EDGE);
        double cursor=from;
        for(double center:windows.stream().distinct().sorted().toList()){
            double start=Math.max(from,center-WINDOW_HALF),end=Math.min(to,center+WINDOW_HALF);
            if(start>=end||end<=cursor)continue;
            if(start>cursor)whole(result,cursor,start,floor,axis);
            cursor=end;
        }
        if(cursor<to)whole(result,cursor,to,floor,axis);
        return List.copyOf(result);
    }

    private static void whole(List<Chord> all,double from,double to,double y,double z){
        mirror(all,from,to,y,z,.195,.387,.269,.434,Metal.SHADOW);
        mirror(all,from,to,y,z,.367,.811,.299,.416,Metal.STEEL);
        mirror(all,from,to,y,z,.451,.777,.397,.424,Metal.SHADOW);
        mirror(all,from,to,y,z,.785,.887,.269,.434,Metal.EDGE);
    }

    private static void mirror(List<Chord> all,double from,double to,double y,double z,double low,double high,
                               double inside,double outside,Metal surface){
        all.add(new Chord(new AABB(from,y+low,z-outside,to,y+high,z-inside),surface));
        all.add(new Chord(new AABB(from,y+low,z+inside,to,y+high,z+outside),surface));
    }

    /// Bolt registers are real continuous crown members. Never put a bearing
    /// where a die's crank or the installed master clevis needs sweeping room.
    public static List<BlockPos> intermediate(List<BlockPos> crown,BlockPos link,Collection<BlockPos> cranks){
        if(crown.size()<=6)return List.of();
        var busy=new HashSet<>(cranks);busy.add(link);
        var result=new ArrayList<BlockPos>();
        int last=crown.size()-1, support=0;
        while(last-support>5){
            int want=support+4, best=-1, cost=Integer.MAX_VALUE;
            for(int i=support+2;i<last;i++){
                if(busy.contains(crown.get(i)))continue;
                int delta=Math.abs(i-want);
                if(delta<cost){best=i;cost=delta;}
                if(i>=want&&delta>cost)break;
            }
            if(best<0)break;
            result.add(crown.get(best));support=best;
        }
        return List.copyOf(result);
    }

    /// The common pressure saddle is solid and continuous to the bed.
    /// Its protruding model foot continues into the already present bed
    /// below, so only its actual in-cell profile is needed by the collider.
    public static List<AABB> dieSaddle(boolean crown){
        var box=new ArrayList<>(List.of(new AABB(-.437,0,-.403,.437,.082,.403),
            new AABB(-.389,.061,-.348,.389,.261,.348),
            new AABB(-.389,.122,-.366,.389,.248,.366),
            new AABB(-.425,.049,-.372,.425,.095,.372),
            new AABB(-.348,.249,-.348,.348,.348,.348),
            new AABB(-.340,.340,-.339,.340,.373,.339),
            new AABB(-.348,.349,-.178,-.305,.391,.178),
            new AABB(.305,.349,-.178,.348,.391,.178)));
        if(crown){
            box.add(new AABB(-.295,.368,-.307,.295,.382,.307));
            box.add(new AABB(-.286,.374,-.305,-.215,.400,.305));
            box.add(new AABB(.215,.374,-.305,.286,.400,.305));
        }else{
            box.add(new AABB(-.284,.367,-.306,.284,.397,.306));
            box.add(new AABB(-.267,.395,-.285,.267,.400,.285));
        }
        return List.copyOf(box);
    }

    /// Fixed cradle below a real bearing plus two short lateral shoulders.
    /// The ring is separate; its bore remains free for the actual axle.
    public static List<AABB> journalCradle(double x,double y,double z){
        return List.of(new AABB(x-.145,y+.235,z-.353,x+.145,y+.360,z+.353),
            new AABB(x-.135,y+.340,z-.221,x+.135,y+.457,z-.129),
            new AABB(x-.135,y+.340,z+.129,x+.135,y+.457,z+.221));
    }
}
