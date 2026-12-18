package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

public final class PressLiftSweepTest {
    public static void main(String[] args){
        var base=new BlockPos(-8,65,21);
        var down=PressLiftCarriage.liftSweep(base,Direction.NORTH,67.82,67.46,true);
        var reachFromAbove=new AABB(-7.75,68.09,21.36,-7.28,68.4,21.66);
        var higherFloor=new AABB(-7.75,69.09,21.36,-7.28,69.4,21.66);
        var adjacent=new AABB(-6.96,67.78,21.1,-6.4,68.5,21.9);
        check(down.intersects(reachFromAbove),"descending tray still sweeps above the base floor");
        check(!down.intersects(higherFloor)&&!down.intersects(adjacent),"do not reserve another floor or an adjacent aisle");
        var up=PressLiftCarriage.liftSweep(base,Direction.NORTH,67.46,67.82,true);
        check(up.equals(down),"the same paid endpoints give the same true envelope in either direction");
        var empty=PressLiftCarriage.liftSweep(base,Direction.NORTH,67.82,67.46,false);
        check(empty.maxY<down.maxY,"load has a real additional height");
        var sideways=PressLiftCarriage.liftSweep(base,Direction.EAST,67.82,67.46,true);
        check(Math.abs(sideways.getXsize()-down.getZsize())<1e-8,"model mounting rotates the clearance with the guide");
        System.out.println("PressLiftSweep: signed next tooth sees upper lip and cargo, never the adjoining aisle");
    }
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
}
