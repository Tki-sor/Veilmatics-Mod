package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;

/// A common drive for the whole formed machine. A frame or an isolated tool never runs a recipe.
public final class PrecisionWorksBlock extends MachiningControl implements ProcessBuffer.Host, PowerInlet, PowerProbeItem.LocalReadout {
    public PrecisionWorksBlock(Properties properties) { super(properties,"precision","drive",true); }
    @Override public int tankCapacity() { return 0; }
    @Override public boolean acceptsPower(BlockState state, Direction side) { return true; }
    @Override protected Component layoutHint(VoxelPlant.Snapshot shape) {
        if (shape.phase()!=VoxelPlant.Phase.INCOMPLETE) return null;
        if (shape.count("spindle")+shape.count("profile_spindle")==0 && shape.count(ToolExchange.ROLE)<2) return Component.translatable("status.veilmatics.precision_works.need_head");
        if ((shape.count("fixture")+shape.count("rotary_fixture")+shape.count("pipe_vise")+shape.count("turning_head"))==0) return Component.translatable("status.veilmatics.precision_works.need_bed");
        return shape.formed()?null:Component.translatable("status.veilmatics.precision_works.loose");
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot body) {
        if (body.count("spindle")+body.count("profile_spindle")==0 && body.count(ToolExchange.ROLE)<2 || (body.count("fixture")+body.count("rotary_fixture")+body.count("pipe_vise")+body.count("turning_head"))==0) return false;
        // An assembly on the floor is not a machining centre. No dimension is
        // prescribed; an elbow, a stepped gantry and a pierced shell all qualify.
        var b=body.bounds(); return b.x()>1 && b.y()>1 && b.z()>1;
    }
    @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot shape){
        if(shape.formed()) level.scheduleTick(pos,this,1);
    }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource r){
        super.tick(state,level,pos,r);
        var shape=VoxelPlant.read(level,pos);
        if(!shape.formed() || !pos.equals(shape.core())) return;
        FormedBoring.stroke(level,pos,shape);
        if(level.getBlockState(pos).is(this)) level.scheduleTick(pos,this,PowerWindow.TICKS);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        var s=VoxelPlant.read(level,pos);
        return MachiningOrder.show(level,pos,s.formed()?Component.translatable("status.veilmatics.precision_works.formed",FormedBoring.installed(level,pos,s),s.parts().size())
                :Component.translatable("status.veilmatics.precision_works.loose"));
    }
}
