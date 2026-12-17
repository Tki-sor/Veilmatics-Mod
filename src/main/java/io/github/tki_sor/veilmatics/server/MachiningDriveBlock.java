package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// A feed motor belongs to the connected machine but is its own actual grid
/// consumer. Merely adding another casing or another cable cannot generate power.
public final class MachiningDriveBlock extends MachiningControl implements PowerInlet,ProcessBuffer.Host {
    public MachiningDriveBlock(Properties p){super(p,"precision","feed_motor",false);}
    @Override public int tankCapacity(){return 0;}
    @Override public boolean acceptsPower(BlockState state,Direction face){return !joined(state,face);}
    static void receipt(ServerLevel level,BlockPos pos,int paid,int bays){
        var unit=ProcessBuffer.get(level,pos,false);if(unit==null)return;
        int rated=Math.max(1,Math.min(io.github.tki_sor.veilmatics.simulation.PowerWindow.LINE_J,bays*FormedBoring.RATE_J));
        int turn=paid==0?0:Math.max(1,paid*96/rated);
        ProcessBuffer.signal(level,pos,turn==0?ProcessBuffer.IDLE:ProcessBuffer.RUNNING,(unit.recipe()+turn)&255,false,0,turn);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        var shape=VoxelPlant.read(level,pos);
        if(!shape.formed())return shape.message();
        int bays=FormedBoring.baysOn(level,pos,shape);
        return MachiningOrder.show(level,pos,Component.translatable("status.veilmatics.machining_drive.zone",bays,
                EngineeringUnits.power(PowerCircuit.actualW(level,pos),Math.min(8000L,bays*2000L))));
    }
}
