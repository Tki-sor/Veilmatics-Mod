package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The rail centreline fixes the car and its signed advance. The small swivel
/// negotiates a change of axis only while its wheelbase overlaps a junction.
final class EtchHoistGuide {
    record Seat(float headY,float yaw,float roll) {}
    private EtchHoistGuide(){}
    static @Nullable Seat locate(Set<BlockPos> rails,BlockPos origin,Vec3 from,Vec3 to,Vec3 shown){
        var a=node(rails,origin,from);var b=node(rails,origin,to);
        if(a==null||b==null)return null;
        double head;
        if(a.getY()==b.getY())head=a.getY()+.824;
        else if(EtchGantryPlan.atRailSeat(from)&&EtchGantryPlan.atRailSeat(to))head=shown.y-origin.getY()+(.824-.11);
        else return null;
        double dx=to.x-from.x,dz=to.z-from.z,localX=shown.x-origin.getX(),localZ=shown.z-origin.getZ();
        float yaw;
        if(Math.abs(dx)+Math.abs(dz)<.01){
            // A change of rail level moves the winding box too. Interpolate
            // its heading between the two real landings, not across the bath.
            double f=a.getY()==b.getY()?0:Math.clamp((shown.y-from.y)/(to.y-from.y),0,1);
            yaw=(float)(park(rails,a)+(park(rails,b)-park(rails,a))*ease(f));
        }else{
            float track=Math.abs(dx)>Math.abs(dz)?90:0;
            double f=Math.abs(dx)>Math.abs(dz)?(shown.x-from.x)/dx:(shown.z-from.z)/dz;
            double left=Math.clamp((.22-f)/.22,0,1),right=Math.clamp((f-.78)/.22,0,1);
            yaw=(float)(track+(park(rails,a)-track)*ease(left)+(park(rails,b)-track)*ease(right));
        }
        // Position-derived, periodic at integer rail nodes. Four turns per
        // block; no elapsed-time spin, and no seam across a 90-degree switch.
        float roll=(float)((localX+localZ)*1440%360);
        return new Seat((float)head,yaw,roll);
    }
    private static double ease(double f){return f*f*(3-2*f);}
    private static float park(Set<BlockPos> rails,BlockPos pos){
        boolean x=rails.contains(pos.east())||rails.contains(pos.west());
        boolean z=rails.contains(pos.north())||rails.contains(pos.south());
        return x?(z?45:90):0;
    }
    private static @Nullable BlockPos node(Set<BlockPos> rails,BlockPos origin,Vec3 v){
        var pos=EtchGantryPlan.supportAt(v).subtract(origin);
        return rails.contains(pos)?pos:null;
    }
}
