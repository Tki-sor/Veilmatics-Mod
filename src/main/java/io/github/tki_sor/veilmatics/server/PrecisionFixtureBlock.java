package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Only a physical work bed retains paid cutting energy; copying shell pieces copies no work.
public final class PrecisionFixtureBlock extends VoxelPlantBlock implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public PrecisionFixtureBlock(Properties p){this(p,false);}
    public PrecisionFixtureBlock(Properties p,boolean rotary){this(p,rotary?"rotary_fixture":"fixture");}
    public PrecisionFixtureBlock(Properties p,String seat){super(p,"precision",seat,false);}
    @Override public int tankCapacity(){return 0;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);
        int job=b==null?0:b.machiningJob;
        int percent=b==null?0:b.joules()*100/FormedBoring.cost(job);
        boolean restore=b!=null && (b.recipe()==4 || b.recipe()==8 || b.recipe()==12 || b.recipe()==16);
        if(role().equals("pipe_vise"))return Component.translatable("status.veilmatics.pipe_vise.work",percent);
        if(job==FormedBoring.PUMP)return Component.translatable(restore?"status.veilmatics.rotary_fixture.restore":"status.veilmatics.rotary_fixture.work",percent);
        if(restore)return Component.translatable(job==FormedBoring.DIE?"status.veilmatics.workholding_bed.restore_mill":"status.veilmatics.workholding_bed.restore_bore");
        return Component.translatable(job==FormedBoring.DIE?"status.veilmatics.workholding_bed.milling":"status.veilmatics.workholding_bed.cut",percent);
    }
}
