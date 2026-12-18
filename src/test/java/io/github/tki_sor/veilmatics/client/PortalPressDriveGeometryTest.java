package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PressCrossbarDrive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

public final class PortalPressDriveGeometryTest {
    public static void main(String[] args){
        // The locator bakes both real moving steel meshes when first loaded.
        // Initialize it without opening a window, so an unregistered atlas
        // material fails here rather than upon the first press-world frame.
        new PressBedLocator();
        var rotor=PortalPressDriveGeometry.wheel(false);var bounds=rotor.bounds();
        check(rotor==PortalPressDriveGeometry.wheel(false)&&!rotor.isEmpty(),"cached flywheel with physical assembled geometry");
        check(bounds.max().x()<=PressCrossbarDrive.WHEEL_HALF_THICK+1e-6&&bounds.min().x()>=-PressCrossbarDrive.WHEEL_HALF_THICK-1e-6,
                "all rotating width stays inside server sweep");
        check(bounds.max().y()<=.58001&&bounds.max().z()<=.58001,"wheel cannot outgrow its checked radius");
        check(PortalPressDriveGeometry.wheel(true).bounds().equals(bounds),"graybox and final use the same occupied size");
        check(Math.abs(PortalPressDriveGeometry.pin(.25).z()-.20)<1e-8
                &&Math.abs(PortalPressDriveGeometry.pin(.5).y()+.20)<1e-8,"cam pin follows one honest revolution");
        var seat=new BlockPos(-3,12,4);
        var shaft=new PressCrossbarDrive.Shaft(seat,Direction.WEST);
        var slices=PressCrossbarDrive.wheelSweep(shaft);
        var nearRim=new AABB(-2.9,13.012,4.4,-2.755,13.055,4.6);
        var unusedCorner=new AABB(-2.9,13.04,5.02,-2.76,13.25,5.2);
        var nextHousing=new AABB(-3.375,12.43,4.4,-3.02,12.58,4.6);
        check(slices.stream().anyMatch(p->p.box().intersects(nearRim)),"rotating rim crosses the real adjacent vertical edge");
        check(slices.stream().noneMatch(p->p.box().intersects(unusedCorner)||p.box().intersects(nextHousing)),
                "no square corner or neighboring shaft is claimed by the disc");
        System.out.println("PortalPressDriveGeometry: initialized locating jaws, cached hub/rim, honest eccentric pin and guarded wheel slices");
    }
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
}
