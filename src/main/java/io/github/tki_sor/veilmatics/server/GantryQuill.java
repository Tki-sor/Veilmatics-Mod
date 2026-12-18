package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/// Real stages fitted to the mounted spindle, not an adjustable UI multiplier.
/// Vertical and horizontal drives retain separate paid motor pulses.
public final class GantryQuill extends VoxelPlantBlock {
    static final int EMPTY_J=180,LOADED_J=300;
    public GantryQuill(Properties p){super(p,"precision","quill_stage",false);}
    private static final net.minecraft.world.phys.shapes.VoxelShape SHELL=net.minecraft.world.phys.shapes.Shapes.or(
        box(2,0,2,14,2,14),box(3,2,4,13,14,12),box(3,14,3,13,16,13));
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,net.minecraft.world.level.BlockGetter l,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){return SHELL;}
    static int fitted(VoxelPlant.Snapshot shape,BlockPos crown){
        var q=crown;int n=0;
        while(PortalTraverse.joint(shape,q,Direction.UP)){
            var part=shape.parts().get(q.above());if(part==null||!part.role().equals("quill_stage"))break;
            n++;q=q.above();
        }
        return n;
    }
    static int shift(ServerLevel l,ProcessBuffer h,BlockPos drive,int goal,int peak,VoxelPlant.Snapshot s,boolean loaded){
        int step=Integer.signum(goal-h.quillDepth);if(step==0)return 0;
        int cost=loaded?LOADED_J:EMPTY_J;
        int due=Math.max(0,cost-h.quillCredit);
        int paid=due==0?0:PowerCableBlock.transfer(l,drive,null,Math.min(due,peak),peak,true);
        if(h.isRemoved())return paid;
        if(paid>0){h.quillCredit+=paid;h.setChanged();}
        if(h.quillCredit>=cost&&VoxelPlant.read(l,drive)==s){
            h.quillCredit-=cost;h.quillPrev=h.quillDepth;
            h.quillDepth+=step;h.quillMoved=l.getGameTime();h.portalChanged();
        }
        return paid;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState b){
        var s=VoxelPlant.read(l,p);var n=s.parts().get(p);BlockPos at=p;
        while(n!=null&&n.role().equals("quill_stage")&&!n.exposed(Direction.DOWN)){at=at.below();n=s.parts().get(at);}
        var base=at.below();var housing=ProcessBuffer.get(l,base,false);
        if(s.formed()&&housing!=null&&housing.portal()!=null && n!=null && ("spindle".equals(n.role())||"tool_turret".equals(n.role())||ToolExchange.ROLE.equals(n.role())||"profile_spindle".equals(n.role())))
            return Component.translatable("status.veilmatics.quill_stage.travel",housing.quillDepth,fitted(s,at));
        return Component.translatable("tooltip.veilmatics.item.quill_stage.install");
    }
}
