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
        if(b!=null && (b.recipe()==4||b.recipe()==8))return Component.translatable(
            b.millingJob?"status.veilmatics.workholding_bed.restore_mill":"status.veilmatics.workholding_bed.restore_bore");
        return Component.translatable(b!=null&&b.millingJob?"status.veilmatics.workholding_bed.milling":"status.veilmatics.workholding_bed.cut",
            b==null?0:b.joules()*100/(b.millingJob?FormedBoring.MILL_J:FormedBoring.WORK_J));
    }
}
