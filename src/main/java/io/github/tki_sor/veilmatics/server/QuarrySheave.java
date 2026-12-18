package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

/// Only the near wheel transmits its current line length and cutting depth.
/// No target list or block inventory ever crosses the network.
public final class QuarrySheave extends BlockEntity{
    private int span,depth,cross,previous;private long runningUntil,travelUntil,toolUntil;private int tool,column,toolDepth;
    public int cross(){return cross;}
    boolean travelling(long now){return now<travelUntil;}
    public double shifted(double now){return cross+(previous-cross)*Math.clamp((travelUntil-now)/10.0,0.0,1.0);}
    void home(){cross=previous=0;travelUntil=0;show(span,0,0);notifyClient();}
    void travel(int dest,long now){tool=0;previous=cross;cross=dest;travelUntil=now+10;depth=0;runningUntil=travelUntil;notifyClient();}
    private void notifyClient(){setChanged();if(level instanceof ServerLevel l)l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);}
    public QuarrySheave(BlockPos p,BlockState s){super(ContentRegistry.QUARRY_WHEEL_ENTITY.get(),p,s);}
    // Presentation events are transient. Only an actual paid change to the world can issue a stroke.
    public int toolAt(double now){return now<toolUntil?tool:0;}public int toolColumn(){return column;}
    public int toolDepth(){return toolDepth;}public double retract(double now){return Math.clamp(1-(toolUntil-now)/10,0,1);}
    void tool(WireQuarry.Span s,BlockPos site,int kind,long now){
        int along=(site.getX()-s.start().getX())*s.along().getStepX()+(site.getZ()-s.start().getZ())*s.along().getStepZ();
        if(along<1||along>s.reach())return;
        span=s.reach();depth=0;tool=kind;column=along;toolDepth=s.start().getY()-site.getY();toolUntil=now+10;runningUntil=toolUntil;notifyClient();
    }
    public int span(){return span;}public int depth(){return depth;}public long runningUntil(){return runningUntil;}
    void show(int length,int down,long until){
        if(tool==0&&span==length&&depth==down&&runningUntil==until)return;tool=0;
        span=length;depth=down;runningUntil=until;if(length==0){cross=previous=0;travelUntil=0;}notifyClient();
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);if(span>0){o.putInt("wire_span",span);o.putInt("wire_depth",depth);o.putInt("rail_pos",cross);}}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);span=Math.clamp(i.getIntOr("wire_span",0),0,WireQuarry.MAX_SPAN);
        depth=Math.clamp(i.getIntOr("wire_depth",0),0,WireQuarry.MAX_DROP);runningUntil=i.getLongOr("wire_move",0);
        tool=Math.clamp(i.getIntOr("stroke_kind",0),0,4);column=Math.clamp(i.getIntOr("stroke_col",0),0,WireQuarry.MAX_SPAN);
        toolDepth=Math.clamp(i.getIntOr("stroke_depth",0),-1,WireQuarry.MAX_DROP);toolUntil=i.getLongOr("stroke_until",0);
        cross=Math.clamp(i.getIntOr("rail_pos",0),-WireQuarry.MAX_TRAVEL,WireQuarry.MAX_TRAVEL);
        previous=Math.clamp(i.getIntOr("rail_from",cross),-WireQuarry.MAX_TRAVEL,WireQuarry.MAX_TRAVEL);travelUntil=i.getLongOr("rail_until",0);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){var t=new CompoundTag();t.putInt("wire_span",span);t.putInt("wire_depth",depth);t.putLong("wire_move",runningUntil);t.putInt("rail_pos",cross);t.putInt("rail_from",previous);t.putLong("rail_until",travelUntil);if(tool!=0){t.putInt("stroke_kind",tool);t.putInt("stroke_col",column);t.putInt("stroke_depth",toolDepth);t.putLong("stroke_until",toolUntil);}return t;}
}
