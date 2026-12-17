package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import org.jspecify.annotations.Nullable;

/// A display-only speed change anchored to paid lift work. Neither the cable
/// position nor its arrival creates ore. A full-speed trip sends start/arrival
/// rather than synchronizing animation frames or polling client neighbours.
public record PitLift(int rise, int landing, boolean copper, int cost, int startJ, int stepJ, long at) {
    private static int base(int rise){return io.github.tki_sor.veilmatics.simulation.MineCycle.ENERGY_J+(rise-2)*500;}
    public float phase(double tick){
        return (float)Math.clamp((startJ+Math.max(0,tick-at)*stepJ/10d)/cost(),0d,1d);
    }
    static void set(ServerLevel l,ProcessBuffer holder,int rise,int landing,boolean copper,int cost,int from,int step){
        var old=holder.pitLift;
        if(old!=null&&old.rise==rise&&old.landing==landing&&old.copper==copper&&old.cost==cost&&old.stepJ==step&&
                Math.abs(old.phase(l.getGameTime())*old.cost()-from)<2)return;
        holder.pitLift=new PitLift(rise,landing,copper,cost,from,step,l.getGameTime());notify(l,holder);
    }
    static void parked(ServerLevel l,ProcessBuffer holder,int rise){
        var old=holder.pitLift;if(old!=null&&old.stepJ==0&&old.rise==rise&&old.startJ==holder.joules())return;
        set(l,holder,rise,old==null?rise:Math.min(rise,old.landing),old!=null&&old.copper,old==null?base(rise):old.cost,holder.joules(),0);
    }
    static void remove(ServerLevel l,ProcessBuffer holder){
        if(holder.pitLift!=null){holder.pitLift=null;notify(l,holder);}
    }
    private static void notify(ServerLevel l,ProcessBuffer holder){
        var p=holder.getBlockPos();var s=holder.getBlockState();l.sendBlockUpdated(p,s,s,Block.UPDATE_CLIENTS);
    }
    void write(CompoundTag tag){
        tag.putInt("pit_lift_h",rise);tag.putInt("pit_landing_h",landing);tag.putBoolean("pit_copper",copper);
        tag.putInt("pit_bill_j",cost);tag.putInt("pit_start_j",startJ);tag.putInt("pit_step_j",stepJ);tag.putLong("pit_at",at);
    }
    static @Nullable PitLift read(ValueInput in){
        int h=in.getIntOr("pit_lift_h",0);if(h<2||h>512)return null;
        return new PitLift(h,Math.clamp(in.getIntOr("pit_landing_h",h),2,h),in.getBooleanOr("pit_copper",false),Math.clamp(in.getIntOr("pit_bill_j",base(h)),1,base(h)+VoxelPlant.PART_LIMIT*MineDrifts.HAUL_J),in.getIntOr("pit_start_j",0),Math.clamp(in.getIntOr("pit_step_j",0),0,1000),in.getLongOr("pit_at",0L));
    }
}
