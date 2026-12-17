package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import org.jspecify.annotations.Nullable;

/// Two real liquor ledgers. Sorting happens by the original seam, never by selecting an output.
/// A filter can stop one crop without preventing a differently seeded rack from working.
public final class BrineWorksEntity extends BlockEntity{
    private static final int MAX=VoxelPlant.PART_LIMIT*CrystalPanBlock.CAPACITY;
    private final int[] wet=new int[3],dry=new int[3],paid=new int[3];
    private record Port(BlockPos pos,Direction face,int kind){}
    private record Bank(List<BlockPos> vats,List<BlockPos> racks,List<Port> outlets){}
    private VoxelPlant.@Nullable Snapshot seen;
    private Bank bank;private long next;private int rackTurn,portTurn,preferred=1,shown=-1;
    public BrineWorksEntity(BlockPos p,BlockState s){super(ContentRegistry.BRINE_WORKS_DATA.get(),p,s);}
    public int stock(int type){return wet[type];} public int ready(int type){return dry[type];} public int energy(int type){return paid[type];}
    public int capacity(){return bank==null?0:bank.vats.size()*CrystalPanBlock.CAPACITY;}
    public Component status(){return Component.translatable("status.veilmatics.brine_works.stock",wet[1],wet[2],capacity(),dry[1]*2,dry[2]*4);}
    private boolean shape(ServerLevel l){
        var s=VoxelPlant.read(l,worldPosition);if(s==seen)return bank!=null;
        seen=s;shown=-1;
        if(!s.formed()||!BrineWorksBlock.FAMILY.equals(s.family())){bank=null;return false;}
        var vats=new ArrayList<BlockPos>();var racks=new ArrayList<BlockPos>();var mouths=new ArrayList<Port>();
        for(var p:s.parts().values()){
            var data=p.state();var b=data.getBlock();
            if(b instanceof BrineWorksBlock.Vat)vats.add(p.pos());
            else if(b instanceof BrineWorksBlock.Rack)racks.add(p.pos());
            else if(b instanceof BrineWorksBlock.Port){
                var f=data.getValue(BrineWorksBlock.Port.FACING);int k=data.getValue(BrineWorksBlock.Port.MODE);
                if(k>0&&p.exposed(f))mouths.add(new Port(p.pos(),f,k));
            }
        }
        vats.sort(Comparator.comparingInt((BlockPos p)->p.getY()).thenComparingLong(p->p.asLong()));
        racks.sort(Comparator.comparingLong(BlockPos::asLong));mouths.sort(Comparator.comparingLong(p->p.pos.asLong()));
        bank=new Bank(List.copyOf(vats),List.copyOf(racks),List.copyOf(mouths));return true;
    }
    static int admit(ServerLevel l,BlockPos p,Direction face,int kind,int count){
        if(kind!=1&&kind!=2 || count<=0||l.hasNeighborSignal(p))return 0;
        var s=VoxelPlant.read(l,p);var part=s.parts().get(p);var root=s.core();
        if(!s.formed()||root==null||part==null||!(part.state().getBlock() instanceof BrineWorksBlock.Port)||!part.exposed(face)||part.state().getValue(BrineWorksBlock.Port.MODE)!=0
                ||part.state().getValue(BrineWorksBlock.Port.FACING)!=face || !(TransportBlockEntity.present(l,root) instanceof BrineWorksEntity plant)||!plant.shape(l)
                ||l.hasNeighborSignal(root))return 0;
        int room=plant.capacity()-plant.wet[1]-plant.wet[2]-plant.dry[1]-plant.dry[2];
        int accepted=Math.max(0,Math.min(count,room));if(accepted>0){plant.wet[kind]+=accepted;plant.setChanged();}
        return accepted;
    }
    private void display(ServerLevel l){
        int level=wet[1]+wet[2];
        // The waterline climbs from the lowest real vat, not the height of an enclosing box.
        if(level==shown)return;int a=shown<0?0:Math.min(shown,level)/CrystalPanBlock.CAPACITY;
        int b=shown<0?bank.vats.size():Math.min(bank.vats.size(),Math.max(shown,level)/CrystalPanBlock.CAPACITY+1);
        for(int i=a;i<b;i++){var p=bank.vats.get(i);var s=l.getBlockState(p);
            int v=Math.clamp(Math.ceilDiv(level-i*CrystalPanBlock.CAPACITY,2),0,4);
            if(s.getBlock() instanceof BrineWorksBlock.Vat&&s.getValue(BrineWorksBlock.Vat.LEVEL)!=v)l.setBlock(p,s.setValue(BrineWorksBlock.Vat.LEVEL,v),Block.UPDATE_CLIENTS);}
        shown=level;
    }
    private static void stamp(ServerLevel l,BlockPos p,int v){
        var s=l.getBlockState(p);if(s.getBlock() instanceof BrineWorksBlock.Rack&&s.getValue(BrineWorksBlock.Rack.GROWTH)!=v)
            l.setBlock(p,s.setValue(BrineWorksBlock.Rack.GROWTH,v),Block.UPDATE_CLIENTS);
    }
    private int choose(int seed){
        if(seed!=0)return wet[seed]>0?seed:0;
        return wet[preferred]>0?preferred:wet[3-preferred]>0?3-preferred:0;
    }
    private void grow(ServerLevel l){
        int size=bank.racks.size();
        for(int i=0;i<size;i++){
            var p=bank.racks.get(Math.floorMod(rackTurn+i,size));var s=l.getBlockState(p);
            int k=choose(s.getValue(BrineWorksBlock.Rack.SEED));
            if(k==0){stamp(l,p,0);continue;} if(l.hasNeighborSignal(p))continue;
            int draw=CrystalPanBlock.WATTS*PowerWindow.TICKS/20;
            int amount=PowerCableBlock.transfer(l,p,null,Math.min(draw,wet[k]*CrystalPanBlock.COST-paid[k]),draw,true);
            if(amount<=0)continue;
            paid[k]+=amount;int yields=paid[k]/CrystalPanBlock.COST;
            wet[k]-=yields;dry[k]+=yields;paid[k]%=CrystalPanBlock.COST;setChanged();
            stamp(l,p,k==1?(paid[k]>=CrystalPanBlock.COST/2||yields>0?2:1):(paid[k]>=CrystalPanBlock.COST/2||yields>0?4:3));
            preferred=3-k;if(isRemoved()||VoxelPlant.read(l,worldPosition)!=seen)return;
        }
        rackTurn=(rackTurn+1)%size;
    }
    private void send(ServerLevel l){
        int size=bank.outlets.size(),start=Math.floorMod(portTurn,size);
        for(int i=0;i<size;i++){var out=bank.outlets.get((start+i)%size);var p=out.pos;
            int k=out.kind==1?(dry[preferred]>0?preferred:3-preferred):out.kind-1;
            if(dry[k]==0||l.hasNeighborSignal(p))continue;var target=p.relative(out.face);
            if(!ComparatorOutput.canNotify(l,target))continue;
            var product=CrystalPanBlock.product(k);if(product==null)continue;
            var b=new ElectricWorkshopBlock.Batch(l);if(!b.publish(p,MachinePorts.Role.PRODUCT,target,product,CrystalPanBlock.yieldSize(k)))continue;
            dry[k]--;setChanged();b.release();var tray=WorkshopHatch.reserve(l,p,MachinePorts.Role.PRODUCT);if(tray!=null)l.scheduleTick(p,l.getBlockState(p).getBlock(),1);
            preferred=3-k;portTurn=(start+i+1)%size;
            if(isRemoved()||VoxelPlant.read(l,worldPosition)!=seen)return;
        }
    }
    void run(ServerLevel l){
        long now=l.getGameTime();if(now<next)return;next=now+PowerWindow.TICKS;
        if(!shape(l))return;
        if(!l.hasNeighborSignal(worldPosition)){grow(l);if(isRemoved()||VoxelPlant.read(l,worldPosition)!=seen)return;send(l);}
        // An unfinished crop stays on the rack through a power or stop-signal interruption.
        if(!isRemoved()&&VoxelPlant.read(l,worldPosition)==seen)display(l);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l){for(int k=1;k<=2;k++){
            int n=dry[k]*CrystalPanBlock.yieldSize(k);var stack=Objects.requireNonNull(CrystalPanBlock.product(k)).getDefaultInstance();
            wet[k]=dry[k]=paid[k]=0;while(n>0){int put=Math.min(n,stack.getMaxStackSize());Block.popResource(l,p,stack.copyWithCount(put));n-=put;}
        }setChanged();}super.preRemoveSideEffects(p,s);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);for(int k=1;k<=2;k++){o.putInt("liquor_"+k,wet[k]);o.putInt("ready_"+k,dry[k]);o.putInt("work_"+k,paid[k]);}}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);int room=MAX;
        for(int k=1;k<=2;k++){wet[k]=Math.clamp(i.getIntOr("liquor_"+k,0),0,room);room-=wet[k];
            dry[k]=Math.clamp(i.getIntOr("ready_"+k,0),0,room);room-=dry[k];paid[k]=wet[k]==0?0:Math.clamp(i.getIntOr("work_"+k,0),0,CrystalPanBlock.COST-1);}
        seen=null;bank=null;next=0;shown=-1;
    }
}
