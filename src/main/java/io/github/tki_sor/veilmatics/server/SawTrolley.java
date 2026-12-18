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

/// One carriage per rail. The step is paid before it moves. Stores a rail
/// index, never a ghost item or a second copy of a partly cut workpiece.
public final class SawTrolley extends BlockEntity{
    private static final int NONE=Integer.MAX_VALUE;private int at,from,to=NONE,last=NONE,credit;private long until,sawing;
    public SawTrolley(BlockPos p,BlockState s){super(ContentRegistry.SAW_TROLLEY_ENTITY.get(),p,s);}
    public int at(){return at;}public long cuttingUntil(){return sawing;}
    public double offset(double now){return at+(from-at)*Math.clamp((until-now)/10.,0.,1.);}
    int pick(ServerLevel l,DressingBridge.Span s){
        if(!s.contains(at))return NONE;
        if(to!=NONE&&s.bays().containsKey(to)&&wants(l,s.bays().get(to))&&s.pass(l,at,to))return to;
        to=NONE;
        var order=s.bays().navigableKeySet();
        for(var k:order.tailSet(last,false))if(wants(l,s.bays().get(k))&&s.pass(l,at,k))return to=k;
        for(var k:order.headSet(last,true))if(wants(l,s.bays().get(k))&&s.pass(l,at,k))return to=k;
        return NONE;
    }
    static boolean valid(int index){return index!=NONE;}
    private boolean wants(ServerLevel l,BlockPos p){return MechanicalPressBlock.active(l,p)&&l.getBlockEntity(p) instanceof DressingTable b&&b.wantsService(l);}
    void done(){last=at;to=NONE;setChanged();}
    int travelDue(){return DressingBridge.STEP_J-credit;}
    void advance(ServerLevel l,int k,int j){
        credit+=j;
        if(credit<DressingBridge.STEP_J){setChanged();return;}
        credit-=DressingBridge.STEP_J;from=at;at+=Integer.compare(k,at);until=l.getGameTime()+10;sawing=0;sync(l);
    }
    void cut(ServerLevel l){sawing=l.getGameTime()+10;sync(l);}
    private void sync(ServerLevel l){setChanged();l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("rail_cell",at);o.putInt("last_bed",last);o.putInt("escrow",credit);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);at=Math.clamp(i.getIntOr("rail_cell",0),-DressingBridge.REACH,DressingBridge.REACH);
        from=Math.clamp(i.getIntOr("rail_from",at),-DressingBridge.REACH,DressingBridge.REACH);until=i.getLongOr("step_until",0);sawing=i.getLongOr("cut_until",0);credit=Math.clamp(i.getIntOr("escrow",0),0,DressingBridge.STEP_J-1);
        last=i.getIntOr("last_bed",NONE);to=NONE;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){var t=new CompoundTag();t.putInt("rail_cell",at);t.putInt("rail_from",from);
        t.putLong("step_until",until);t.putLong("cut_until",sawing);return t;}
}
