package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Only a physical work bed retains paid cutting energy; copying shell pieces copies no work.
public final class PrecisionFixtureBlock extends VoxelPlantBlock implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public PrecisionFixtureBlock(Properties p){super(p,"precision","fixture",false);}
    @Override public int tankCapacity(){return 0;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);
        return Component.translatable("status.veilmatics.workholding_bed.cut",b==null?0:b.joules()*100/FormedBoring.WORK_J);
    }
}
