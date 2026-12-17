package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

/// A shared melt, not a bank of multiplied furnaces. Charged sand and calcite enter
/// once, fused stock can wait with no output box, and every tap spends from that same pool.
public final class GlassworksEntity extends BlockEntity{
    private record Mouth(BlockPos p,Direction face){BlockPos tip(){return p.relative(face);}}
    private record Rack(List<BlockPos> baths,List<BlockPos> coils,List<Mouth> feed,List<Mouth> tap){
        static final Rack EMPTY=new Rack(List.of(),List.of(),List.of(),List.of());
        static Rack read(VoxelPlant.Snapshot shape){
            if(!shape.formed()||!GlassworksBlock.FAMILY.equals(shape.family()))return EMPTY;
            var baths=new ArrayList<BlockPos>();var coils=new ArrayList<BlockPos>();var in=new ArrayList<Mouth>();var out=new ArrayList<Mouth>();
            for(var cell:shape.parts().values()){
                var state=cell.state();var block=state.getBlock();
                if(block instanceof GlassworksBlock.Bath)baths.add(cell.pos());
                else if(block instanceof GlassworksBlock.Electrode)coils.add(cell.pos());
                else if(block instanceof GlassworksBlock.Mouth){
                    var face=state.getValue(GlassworksBlock.Mouth.FACING);
                    if(cell.exposed(face))(state.getValue(GlassworksBlock.Mouth.OUTLET)?out:in).add(new Mouth(cell.pos(),face));
                }
            }
            baths.sort(Comparator.comparingInt((BlockPos p)->p.getY()).thenComparingLong(p->p.asLong()));
            coils.sort(Comparator.comparingLong(BlockPos::asLong));in.sort(Comparator.comparingLong(m->m.p.asLong()));
            out.sort(Comparator.comparingLong(m->m.p.asLong()));return new Rack(List.copyOf(baths),List.copyOf(coils),List.copyOf(in),List.copyOf(out));
        }
    }
    private int cold,molten,heat,tapCursor,feedCursor,coilCursor,billCursor;
    private int displayed=-1;
    private Rack rack=Rack.EMPTY;
    private VoxelPlant.@Nullable Snapshot last;
    private long next, nextPour;
    private final Set<BlockPos> lamps=new HashSet<>();
    public GlassworksEntity(BlockPos p,BlockState state){super(ContentRegistry.GLASSWORKS_STORE.get(),p,state);}
    public int cold(){return cold;}
    public int molten(){return molten;}
    public int heat(){return heat;}
    public int bays(){return rack.baths.size();}
    Component readout(){return Component.translatable("status.veilmatics.glassworks.stock",cold,molten,bays(),EngineeringUnits.energy(heat));}
    private boolean awake(ServerLevel l,Mouth m){return PowerCableBlock.activePosition(l,m.p)&&!l.hasNeighborSignal(m.p);}
    private static boolean take(ElectricWorkshopBlock.Batch b,Container box,BlockPos target,Item item,int n){
        var trial=new ElectricWorkshopBlock.Batch(b.level(),new ArrayList<>(b.changes()));
        if(!trial.sharedReserve(box,target,item,-n))return false;
        b.changes().clear();b.changes().addAll(trial.changes());return true;
    }
    /// Split even one charge over multiple chutes; a shared double chest must not
    /// be counted once per face. Distinct item roles cannot consume the same slot twice.
    private boolean gather(ServerLevel l,ElectricWorkshopBlock.Batch b,Item item,int need){
        if(need==0)return true;
        var role=item==Items.CALCITE?REAGENT:FEED;
        for(int i=0;i<rack.feed.size();i++){
            var m=rack.feed.get(Math.floorMod(feedCursor+i,rack.feed.size()));if(!awake(l,m))continue;
            var crate=WorkshopHatch.input(l,m.p,role,m.tip());
            if(crate==null||!ComparatorOutput.canNotify(l,m.tip()))continue;
            for(int n=need;n>0;n--)if(take(b,crate,m.tip(),item,n)){need-=n;break;}
            if(need==0)return true;
        }
        return false;
    }
    private void charge(ServerLevel l){
        int maximum=Math.min(8,Math.max(0,bays()-cold-molten));
        for(int i=0;i<maximum;i++){
            var batch=new ElectricWorkshopBlock.Batch(l);
            if(!gather(l,batch,Items.SAND,GlassRun.SAND)||!gather(l,batch,Items.CALCITE,1))break;
            cold++;feedCursor=(feedCursor+1)%rack.feed.size();setChanged();batch.release();
            if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
        }
    }
    /// Most baths never change band; moving the index or finishing a melt only changes
    /// the real interface between cold and hot stock. Boiler-style windows are not sent per frame.
    private void surface(ServerLevel l){
        int fill=Math.min(bays()*4,molten*4+(cold==0?0:(int)(4L*heat/GlassRun.WORK_J)));
        if(displayed==fill)return;
        int start=displayed<0?0:Math.max(0,Math.min(displayed,fill)/4);
        int end=displayed<0?bays():Math.min(bays(),Math.max(displayed,fill)/4+1);
        for(int i=start;i<end;i++){
            var p=rack.baths.get(i);var s=PowerCableBlock.loaded(l,p);int visible=Math.clamp(fill-i*4,0,4);
            if(s!=null&&s.getBlock() instanceof GlassworksBlock.Bath&&s.getValue(GlassworksBlock.Bath.MELT)!=visible)
                l.setBlock(p,s.setValue(GlassworksBlock.Bath.MELT,visible),Block.UPDATE_CLIENTS);
        }
        displayed=fill;
    }
    private void light(ServerLevel l,Set<BlockPos> fired){
        for(var p:lamps)if(!fired.contains(p))lamp(l,p,false);
        for(var p:fired)if(!lamps.contains(p))lamp(l,p,true);
        lamps.clear();lamps.addAll(fired);
    }
    private static void lamp(ServerLevel l,BlockPos p,boolean on){
        var s=PowerCableBlock.loaded(l,p);
        if(s!=null&&s.getBlock() instanceof GlassworksBlock.Electrode&&s.getValue(GlassworksBlock.Electrode.LIT)!=on)
            l.setBlock(p,s.setValue(GlassworksBlock.Electrode.LIT,on),Block.UPDATE_CLIENTS);
    }
    private void melt(ServerLevel l){
        if(cold==0){if(!lamps.isEmpty())light(l,Set.of());return;}
        var fired=new HashSet<BlockPos>();int total=cold*GlassRun.WORK_J-heat;
        for(int i=0;i<rack.coils.size()&&total>0;i++){
            var p=rack.coils.get(Math.floorMod(i+coilCursor,rack.coils.size()));
            if(l.hasNeighborSignal(p))continue;
            int bid=GlassRun.WATTS*PowerWindow.TICKS/20;
            int used=PowerCableBlock.transfer(l,p,null,Math.min(total,bid),bid,true);
            if(used==0)continue;fired.add(p);total-=used;heat+=used;setChanged();
            int ready=heat/GlassRun.WORK_J;
            if(ready>0){cold-=ready;molten+=ready;heat%=GlassRun.WORK_J;}
            if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))break;
        }
        coilCursor=(coilCursor+1)%rack.coils.size();light(l,fired);
    }
    private @Nullable ProcessBuffer.Debit cooling(ServerLevel l,int amount){
        for(int i=0;i<rack.feed.size();i++){
            var m=rack.feed.get(Math.floorMod(billCursor+i,rack.feed.size()));
            if(!awake(l,m))continue;
            var lock=ProcessBuffer.reserveWater(l,m.p,amount);
            if(lock!=null){billCursor=(billCursor+i+1)%rack.feed.size();return lock;}
        }
        return null;
    }
    private boolean pour(ServerLevel l,Mouth m){
        if(!awake(l,m))return false;
        var train=GlassTrain.read(l,m.p,m.face);if(train.issue()!=GlassTrain.Problem.NONE)return false;
        boolean rolled=GlassRun.rollers(train.program())>0,tube=train.copper()!=null;
        var item=tube?ContentRegistry.FLUID_PIPE_ITEM.get():rolled?ContentRegistry.SILICA_PLATE.get():Items.GLASS;
        int count=tube?GlassRun.PIPES:rolled?GlassRun.PLATES:GlassRun.BLOCKS;
        var b=new ElectricWorkshopBlock.Batch(l);
        if(tube && (!ComparatorOutput.canNotify(l,train.copper())||!b.reserve(train.copper(),ContentRegistry.COPPER_STRIP.get(),-GlassRun.BANDS)))return false;
        if(!ComparatorOutput.canNotify(l,train.target())||!b.publish(train.end(),PRODUCT,train.target(),item,count))return false;
        var position=b.snapshot();
        try(var water=rolled?cooling(l,train.water()):null){
            if(rolled&&water==null || molten==0 || !b.matches(position) || !train.equals(GlassTrain.read(l,m.p,m.face))
                    || last!=VoxelPlant.read(l,worldPosition)||!awake(l,m))return false;
            molten--;setChanged();b.release();if(water!=null)water.commit();
        }
        if(rolled){AnnealingRollBlock.wake(l,train.end());if(!tube)PlantMilestone.SILICA.earn(l);}
        GlassworksBlock.release(l,m.p,m.face);
        return true;
    }
    void run(ServerLevel l){
        long now=l.getGameTime();if(now<next)return;next=now+PowerWindow.TICKS;
        var shape=VoxelPlant.read(l,worldPosition);
        if(shape!=last){last=shape;rack=Rack.read(shape);displayed=-1;
            var previously=new HashSet<>(lamps);previously.addAll(rack.coils);lamps.clear();
            for(var p:previously)lamp(l,p,false);
        }
        if(rack==Rack.EMPTY)return;
        if(l.hasNeighborSignal(worldPosition)){if(!lamps.isEmpty())light(l,Set.of());return;}
        charge(l);if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
        melt(l);if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
        if(molten>0 && now>=nextPour){
            nextPour=now+20;
            int start=Math.floorMod(tapCursor,rack.tap.size());
            for(int i=0;i<rack.tap.size()&&molten>0;i++){int j=(start+i)%rack.tap.size();
                if(pour(l,rack.tap.get(j)))tapCursor=j+1;
                if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
            }
        }
        surface(l);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel world){
            int sand=cold*GlassRun.SAND,flux=cold,glass=molten*GlassRun.BLOCKS;
            cold=molten=heat=0;setChanged();
            drop(world,p,Items.SAND,sand);drop(world,p,Items.CALCITE,flux);drop(world,p,Items.GLASS,glass);
        }
        super.preRemoveSideEffects(p,s);
    }
    private static void drop(ServerLevel l,BlockPos p,Item item,int n){
        var stack=item.getDefaultInstance();
        while(n>0){int put=Math.min(n,stack.getMaxStackSize());Block.popResource(l,p,stack.copyWithCount(put));n-=put;}
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);cold=Math.clamp(in.getIntOr("charges",0),0,VoxelPlant.PART_LIMIT);
        molten=Math.clamp(in.getIntOr("molten",0),0,VoxelPlant.PART_LIMIT-cold);
        heat=cold==0?0:Math.clamp(in.getIntOr("heat_j",0),0,GlassRun.WORK_J-1);
        tapCursor=Math.max(0,in.getIntOr("tap",0));next=nextPour=0;last=null;displayed=-1;lamps.clear();
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putInt("charges",cold);out.putInt("molten",molten);out.putInt("heat_j",heat);out.putInt("tap",tapCursor);
    }
}
