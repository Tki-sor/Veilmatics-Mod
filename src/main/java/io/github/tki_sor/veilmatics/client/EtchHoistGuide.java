package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// Locates the winding truck on the *installed* relative guide. Lowering the
/// load into a bath pays out the falls; a vertical rail step moves the truck
/// and clamp together. No cap is extrapolated beyond a paid guide endpoint.
final class EtchHoistGuide {
    record Seat(float headY,boolean alongX){}
    private EtchHoistGuide(){}
    static @Nullable Seat locate(Set<BlockPos> rails,BlockPos origin,Vec3 from,Vec3 to,Vec3 shown){
        var a=node(rails,origin,from);var b=node(rails,origin,to);
        if(a==null||b==null)return null;
        double head;
        if(a.getY()==b.getY())head=a.getY()+.824;
        else if(EtchGantryPlan.atRailSeat(from)&&EtchGantryPlan.atRailSeat(to))head=shown.y-origin.getY()+(.824-.11);
        else return null;
        double dx=Math.abs(to.x-from.x),dz=Math.abs(to.z-from.z);
        // When dipping, follow the actual runway pair, not the sign of a
        // zero-length motion. A junction has both sets of running surfaces.
        boolean alongX=dx>.01||dz<=.01&&(rails.contains(b.east())||rails.contains(b.west()));
        return new Seat((float)head,alongX);
    }
    private static @Nullable BlockPos node(Set<BlockPos> rails,BlockPos origin,Vec3 v){
        var pos=EtchGantryPlan.supportAt(v).subtract(origin);
        return rails.contains(pos)?pos:null;
    }
}
