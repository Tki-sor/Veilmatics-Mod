package io.github.tki_sor.veilmatics.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.*;
import org.jspecify.annotations.Nullable;

/// Local, paid machine coordinates survive disassembly and save/load. A
/// shorter replacement runway cannot teleport a stranded bridge to the datum.
public record PortalPosition(int width,int before,int after,int x,int z,int prevX,int prevZ,long moved) {
    static final int LIMIT=VoxelPlant.PART_LIMIT;
    PortalPosition geometry(int w,int lo,int hi){return new PortalPosition(w,lo,hi,x,z,x,z,0);}
    static PortalPosition parked(){return new PortalPosition(0,0,0,0,0,0,0,0);}
    public double interpolate(boolean across,double now){
        int a=across?prevX:prevZ,b=across?x:z;return a+(b-a)*Math.clamp((now-moved)/8d,0,1);
    }
    void store(ValueOutput t){t.putInt("portal_span",width);t.putInt("portal_low",before);t.putInt("portal_high",after);t.putInt("portal_x",x);t.putInt("portal_z",z);}
    void sync(CompoundTag t){t.putInt("portal_span",width);t.putInt("portal_low",before);t.putInt("portal_high",after);
        t.putInt("portal_x",x);t.putInt("portal_z",z);t.putInt("portal_prev_x",prevX);t.putInt("portal_prev_z",prevZ);t.putLong("portal_moved",moved);}
    static @Nullable PortalPosition read(ValueInput t){
        int w=t.getIntOr("portal_span",-1);if(w<0)return null;
        int x=Math.clamp(t.getIntOr("portal_x",0),0,LIMIT),z=Math.clamp(t.getIntOr("portal_z",0),-LIMIT,LIMIT);
        return new PortalPosition(Math.min(LIMIT,w),Math.clamp(t.getIntOr("portal_low",0),-LIMIT,0),Math.clamp(t.getIntOr("portal_high",0),0,LIMIT),
                x,z,Math.clamp(t.getIntOr("portal_prev_x",x),0,LIMIT),Math.clamp(t.getIntOr("portal_prev_z",z),-LIMIT,LIMIT),t.getLongOr("portal_moved",0L));
    }
}
