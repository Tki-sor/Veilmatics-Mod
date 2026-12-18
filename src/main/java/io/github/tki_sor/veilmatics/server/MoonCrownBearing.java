package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/// Non-ticking bearing. The server already transmits the optical gate in its
/// block state; local hinge interpolation needs neither a ticker nor a packet.
public final class MoonCrownBearing extends BlockEntity {
    private boolean seen,goal;
    private float begin;
    private long changed;
    public MoonCrownBearing(BlockPos p,BlockState s){super(ContentRegistry.MOON_CROWN_BEARING.get(),p,s);}
    public float opening(boolean open,long now,float partial){
        if(!seen){seen=true;goal=open;begin=open?1:0;changed=now;return begin;}
        float t=Math.clamp((now-changed+partial)/8f,0,1);t=t*t*(3-2*t);
        float value=begin+((goal?1:0)-begin)*t;
        if(open!=goal){begin=value;goal=open;changed=now;}
        return value;
    }
}
