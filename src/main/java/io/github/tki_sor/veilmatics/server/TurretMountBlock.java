package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

/// Housing for two purchased cutter modules, not a second invisible machine.
public final class TurretMountBlock extends VoxelPlantBlock {
    public TurretMountBlock(Properties p){super(p,"precision","tool_turret",false);}
    private static final VoxelShape HUB=Shapes.or(box(1,0,1,15,3,15),box(3,3,3,13,11,13),box(5,11,5,11,14,11));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return HUB;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var h=ProcessBuffer.get(l,p.below(),false);
        if(h==null||!(h.getBlockState().getBlock() instanceof PortalMillBlock.Datum)||h.portal()==null||h.portal().width()<2)
            return Component.translatable("tooltip.veilmatics.item.spindle_turret.mount");
        int n=h.turretSteps;
        return Component.translatable(n==0?"status.veilmatics.spindle_turret.bore":n==TurretIndex.STEPS?"status.veilmatics.spindle_turret.mill":"status.veilmatics.spindle_turret.turn",n*25);
    }
}
