package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Shares the existing 01 field terminal; no private boiler, precharged buffer, or electrical press cabinet.
public final class TurbineMotorPressLine {
    public record Line(FlywheelPressLineFixture.Rig press, BlockPos motor, BlockPos axle, BlockPos section) {
        public void load(int iron){press.feed(0,iron);}
        public int plates(){return press.count(0);}
        public int detents(){return press.l.getBlockState(motor).getValue(ElectricMotorBlock.WORK);}
        public void shaft(boolean fitted){
            press.l.setBlockAndUpdate(axle,fitted?SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,Axis.X):Blocks.AIR.defaultBlockState());
        }
    }
    private TurbineMotorPressLine(){}
    private static void cable(ServerLevel l,BlockPos p){
        var prior=l.getBlockState(p);
        if(prior.is(POWER_CABLE.get()))return;
        if(!prior.isAir())throw new IllegalStateException("Cable tray is occupied: "+p+" "+prior);
        l.setBlockAndUpdate(p,POWER_CABLE.get().defaultBlockState());
    }
    public static Line attach(ServerLevel l,BlockPos turbine){
        var rig=FlywheelPressLineFixture.prepareExternalDrive(l,turbine.east().south(9));
        var axle=rig.drive.west();var motor=axle.west();
        rig.put(motor,ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING,EAST));
        // The ordinary motor will not buy a fractional starting pulse. This initially
        // empty mechanical starter charges from the same real grid under load.
        rig.put(motor.west(),FLYWHEEL_STARTER.get().defaultBlockState().setValue(FlywheelStarterBlock.FACING,EAST));
        var path=turbine.west();cable(l,path);
        // Leave the condenser's physical return at (-1,0,+3) and its tank intact.
        // Tap the same north-shop riser, then take the south branch over the service aisle.
        cable(l,path.above());
        for(int x=2;x<=4;x++)cable(l,turbine.offset(-x,1,0));
        cable(l,turbine.offset(-4,2,0));cable(l,turbine.offset(-4,3,0));
        for(int z=1;z<=9;z++)cable(l,turbine.offset(-4,3,z));
        for(int y=-1;y<=2;y++){var foot=turbine.offset(-4,y,6);if(l.isEmptyBlock(foot))rig.put(foot,Blocks.POLISHED_DEEPSLATE_WALL);}
        // Floor piers carry the motor and the shaft without displacing any electrical or work interfaces.
        for(var p:new BlockPos[]{axle,motor,motor.west()})for(int y=1;y<=4;y++){var foot=p.below(y);if(l.isEmptyBlock(foot))rig.pad(foot);}
        var line=new Line(rig,motor,axle,turbine.offset(-4,3,6));line.shaft(true);rig.refresh();
        return line;
    }
}
