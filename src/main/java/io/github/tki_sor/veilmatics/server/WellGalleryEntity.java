package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import io.github.tki_sor.veilmatics.simulation.ScreenFlow;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;
import org.jspecify.annotations.Nullable;

public final class WellGalleryEntity extends BlockEntity{
    static final int CAP=1000;
    int sump;private long lastStroke=Long.MIN_VALUE, surveyAgain;
    private VoxelPlant.@Nullable Snapshot shape;private List<Screen> beds=List.of();
    private record Screen(SeepAquifer.Field field,int floor,int yield){}
    public WellGalleryEntity(BlockPos p,BlockState s){super(ContentRegistry.WELL_SUMP.get(),p,s);}
    void invalidate(){shape=null;}
    private static int permeability(BlockState s){
        if(s.is(Blocks.GRAVEL)||s.is(BlockTags.SAND)||s.is(Blocks.SANDSTONE)||s.is(Blocks.RED_SANDSTONE))return ScreenFlow.GRAVEL;
        return s.is(Blocks.TUFF)||s.is(Blocks.ANDESITE)||s.is(Blocks.STONE)?ScreenFlow.FRACTURE:0;
    }
    private List<Screen> screens(ServerLevel l,VoxelPlant.Snapshot s){
        if(shape==s&&l.getGameTime()<surveyAgain)return beds;
        shape=s;surveyAgain=l.getGameTime()+80;var out=new ArrayList<Screen>();
        for(var part:s.parts().values())if(part.role().equals("well_screen")){
            var p=part.pos();var f=SeepAquifer.field(l,p);
            if(f.capacity()==0||p.getY()>=worldPosition.getY()||p.getY()>f.top()||p.getY()<f.top()-12)continue;
            int open=0;
            for(var side:Direction.values())if(part.exposed(side)){
                var rock=PowerCableBlock.loaded(l,p.relative(side));if(rock!=null)open+=permeability(rock);
            }
            if(open>0)out.add(new Screen(f,f.reserve(p.getY()),open*ScreenFlow.PER_FACE));
        }
        // This stable order uses shallower water first. A deep intake still pumps
        // when its neighbor draws down the top of their common formation.
        out.sort(Comparator.comparingInt(Screen::floor).reversed().thenComparingInt(a->a.field.x()).thenComparingInt(a->a.field.z()));
        return beds=List.copyOf(out);
    }
    private boolean recharging(){return getBlockState().getBlock() instanceof WellGalleryBlock head&&head.recharge();}
    int rechargeRoom(ServerLevel l){
        if(!recharging())return 0;
        int room=0;var seen=new HashSet<SeepAquifer.Field>();
        for(var bed:screens(l,VoxelPlant.read(l,worldPosition)))if(seen.add(bed.field)){
            room+=bed.field.capacity()-SeepAquifer.stock(l,bed.field);
            if(room>=CAP)break;
        }
        return Math.max(0,Math.min(room,CAP)-sump);
    }
    // The sump contains paid incoming water. Recharge consumes only the
    // amount the registered wet field can really store at this point in time.
    // If a neighbor fills it first, any excess stays in the sump.
    int inject(ServerLevel l){
        if(!recharging()||sump==0||l.hasNeighborSignal(worldPosition)||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        var s=VoxelPlant.read(l,worldPosition);if(!s.formed())return 0;
        int n=0,limit=Math.min(500,sump);
        for(var bed:screens(l,s)){
            n+=SeepAquifer.refill(l,bed.field,Math.min(limit-n,bed.yield));if(n==limit)break;
        }
        if(n>0){sump-=n;setChanged();}return n;
    }
    int stroke(ServerLevel l,boolean hand){
        if(recharging()||l.dimension()!=Level.OVERWORLD||l.hasNeighborSignal(worldPosition)||sump==CAP||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        long time=l.getGameTime();if(lastStroke!=Long.MIN_VALUE&&time-lastStroke<ScreenFlow.HAND_INTERVAL)return 0;
        var s=VoxelPlant.read(l,worldPosition);if(!s.formed())return 0;
        int cap=Math.min(CAP-sump,hand?250:500),n=0;
        for(var bed:screens(l,s)){n+=SeepAquifer.lift(l,bed.field,bed.floor,Math.min(cap-n,bed.yield));if(n==cap)break;}
        if(n>0){sump+=n;lastStroke=time;setChanged();}return n;
    }
    Component report(ServerLevel l){
        var s=VoxelPlant.read(l,worldPosition);if(!s.formed())return Component.translatable(WellGalleryBlock.K+"join");
        var field=SeepAquifer.field(l,worldPosition);var beds=screens(l,s);
        if(beds.isEmpty()&&field.capacity()==0)return Component.translatable(WellGalleryBlock.K+"dry");
        if(beds.isEmpty())return Component.translatable(WellGalleryBlock.K+"rock",field.top()-3,field.top());
        var fields=new HashSet<SeepAquifer.Field>();int volume=0,max=0;
        for(var bed:beds)if(fields.add(bed.field)){volume+=SeepAquifer.stock(l,bed.field);max+=bed.field.capacity();}
        return Component.translatable(WellGalleryBlock.K+(recharging()?"infiltration":"reading"),sump,volume,max,beds.size());
    }
    void tick(ServerLevel l,BlockState s){
        if(l.hasNeighborSignal(worldPosition))return;
        if(recharging()){inject(l);return;}
        var f=s.getValue(WellGalleryBlock.FACING);
        if(MechanicalPressBlock.waterShaft(l,worldPosition,f.getOpposite())==MechanicalPressBlock.Drive.RUNNING)stroke(l,false);
        if(sump<=0||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        var h=handle(l,f);if(h==null)return;var p=worldPosition.relative(f);if(!l.isLoaded(p))return;
        var line=FluidLine.fromPump(l,p,f.getOpposite());var water=FluidResource.of(Fluids.WATER);
        try(var tx=Transaction.openRoot()){int n=line.supply(sump,tx);
            var target=l.getBlockState(p);
            if(n==0&&!FluidPipeBlock.hasTerminal(target)&&!Conduits.is(target)&&!(target.getBlock() instanceof FluidPipeBlock || target.getBlock() instanceof SaddlePipeBlock || target.getBlock() instanceof ShuttleValveBlock)){
                var neighbor=l.getCapability(Capabilities.Fluid.BLOCK,p,f.getOpposite());if(neighbor!=null)for(int i=0;i<neighbor.size()&&n<sump;i++)n+=neighbor.insert(i,water,sump-n,tx);
            }
            if(n>0&&h.extract(0,water,n,tx)==n)tx.commit();
        }
    }
    private boolean exposed(ServerLevel l,@Nullable Direction side){
        if(isRemoved()||l.getBlockEntity(worldPosition)!=this||l.hasNeighborSignal(worldPosition))return false;
        var f=getBlockState().getValue(WellGalleryBlock.FACING);if(side!=null&&f!=side)return false;
        var s=VoxelPlant.read(l,worldPosition);var p=s.parts().get(worldPosition);return s.formed()&&p!=null&&p.exposed(f);
    }
    @Nullable ResourceHandler<FluidResource> handle(ServerLevel l,@Nullable Direction side){return exposed(l,side)?new Outlet(l,side):null;}
    private final Journal journal=new Journal();
    private final class Journal extends SnapshotJournal<Integer>{
        protected Integer createSnapshot(){return sump;}protected void revertToSnapshot(Integer v){sump=v;}
        protected void onRootCommit(Integer old){if(old!=sump)setChanged();}
        int fill(int n,TransactionContext tx){if(n>0){updateSnapshots(tx);sump+=n;}return n;}
        int take(int n,TransactionContext tx){int m=Math.min(n,sump);if(m>0){updateSnapshots(tx);sump-=m;}return m;}
    }
    private final class Outlet implements ResourceHandler<FluidResource>{
        private final ServerLevel l;private final @Nullable Direction f;Outlet(ServerLevel l,@Nullable Direction f){this.l=l;this.f=f;}
        public int size(){return 1;}public FluidResource getResource(int i){return getAmountAsLong(i)>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        public long getAmountAsLong(int i){return i==0&&exposed(l,f)?sump:0;}
        public long getCapacityAsLong(int i,FluidResource fluid){return isValid(i,fluid)&&exposed(l,f)?CAP:0;}
        public boolean isValid(int i,FluidResource fluid){return i==0&&(fluid.isEmpty()||fluid.equals(FluidResource.of(Fluids.WATER)));}
        public int insert(int i,FluidResource fluid,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(fluid,n);
            return isValid(i,fluid)&&exposed(l,f)&&recharging()?journal.fill(Math.min(n,rechargeRoom(l)),tx):0;}
        public int extract(int i,FluidResource fluid,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(fluid,n);
            return isValid(i,fluid)&&exposed(l,f)?journal.take(n,tx):0;}
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("held",sump);o.putLong("last_stroke",lastStroke);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);sump=Math.clamp(i.getIntOr("held",0),0,CAP);lastStroke=i.getLongOr("last_stroke",Long.MIN_VALUE);invalidate();}
}
