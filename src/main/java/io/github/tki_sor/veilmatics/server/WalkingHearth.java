package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Every charge has a real position on the walking beam. Rebuilding or losing
/// a branch can strand a piece; it never moves it silently to the new route.
public final class WalkingHearth extends EnergyBuffer {
    private static final int FUEL_STEPS=16,MAX=VoxelPlant.PART_LIMIT;
    private static final class Stock {
        final int kind;BlockPos at,from;@Nullable BlockPos outlet;int index,heat;long warmUntil,moved;
        Stock(int k,BlockPos p){kind=k;at=from=p;}
    }
    private final List<Stock> loads=new ArrayList<>();
    private final Map<BlockPos,Integer> flame=new HashMap<>();
    private VoxelPlant.@Nullable Snapshot snapshot; private ReheatRoute.@Nullable Shape shape;
    private boolean busy; private int bank,working,maxStock;private long spent,coal,delivered,lastTick=Long.MIN_VALUE;
    private int[] sprites=new int[0];private @Nullable AABB bounds;
    WalkingHearth(BlockPos p,BlockState s){super(p,s);}
    int charges(){return loads.size();}long work(){return spent;}long fuel(){return coal;}long output(){return delivered;}int peak(){return maxStock;}
    Component reading(){return Component.translatable(ReheatParts.K+"read",loads.size(),shape==null?0:shape.floors().size(),Component.translatable(ReheatParts.K+(!loads.isEmpty()&&working==0?"hold":working>0?"moving":"idle")));}
    void bind(ServerLevel l,VoxelPlant.Snapshot v){
        if(snapshot==v)return;snapshot=v;shape=v.formed()?ReheatRoute.read(v):null;
        // No inventory is consumed just because extra floor is placed. Remaining
        // fuel belongs only to its actual burner at that exact position.
        if(v.formed()&&flame.keySet().removeIf(p->!ReheatRoute.role(v,p,"hearth_firebox")))setChanged();
    }
    private static final long hotTicks(int k){return k==2?400:320;}
    private static int target(int k){return k==2?8:4;}
    static int workBetween(int k,BlockPos from,BlockPos to){return (to.getY()>from.getY()?400:200)*k;}
    private static List<BlockPos> occupied(Stock w){return new ReheatRoute.Tile(w.at,w.kind==2?2:1).cells();}
    private static boolean room(ReheatRoute.Tile t,@Nullable Stock own,Set<BlockPos> taken){
        var same=own==null?List.<BlockPos>of():occupied(own);
        for(var p:t.cells())if(taken.contains(p)&&!same.contains(p))return false;return true;
    }
    private boolean take(ServerLevel l,BlockPos p,Item i,Runnable own){
        var inv=MechanicalPressBlock.inventory(l,p);if(inv==null)return false;var tx=new ElectricWorkshopBlock.Batch(l);
        if(!tx.sharedReserve(inv,p,i,-1))return false;own.run();setChanged();tx.release();return true;
    }
    private boolean fire(ServerLevel l,Stock w,List<ReheatRoute.Port> fires){
        for(var port:fires){
            int left=flame.getOrDefault(port.at(),0);
            if(left>0){flame.put(port.at(),left-1);w.heat++;setChanged();return true;}
            Runnable use=()->{flame.put(port.at(),FUEL_STEPS-1);w.heat++;coal++;};
            if(take(l,port.outer(),Items.CHARCOAL,use)||take(l,port.outer(),Items.COAL,use))return true;
        }return false;
    }
    private int power(ServerLevel l,int need){
        var s=getBlockState();for(var f:Direction.values()){
            if(!(s.getBlock() instanceof ReheatParts.Charger c)||!c.acceptsPower(s,f))continue;
            if(need>=200&&MechanicalPressBlock.shopTeeth(l,worldPosition,f,1)>0)return 200;
            int got=PowerCableBlock.transfer(l,worldPosition,f,Math.min(need,1000),2000,true);
            if(got>0)return got;
        }return 0;
    }
    private static int find(Stock w,ReheatRoute.Path p){
        var way=p.way();if(w.index>=0&&w.index<way.size()&&way.get(w.index).seat().equals(w.at))return w.index;
        if(w.heat>=target(w.kind)){for(int j=way.size()-1;j>=0;j--)if(way.get(j).seat().equals(w.at))return j;}
        else for(int j=0;j<way.size();j++)if(way.get(j).seat().equals(w.at))return j;
        return -1;
    }
    private boolean canJoin(Stock w,ReheatRoute.Path p){
        int at=find(w,p);if(at<0)return false;if(w.heat>=target(w.kind))return true;
        for(var j=at;j<p.way().size();j++)if(p.firing().containsKey(p.way().get(j)))return true;
        return false;
    }
    private ReheatRoute.@Nullable Path assign(ServerLevel l,int k,ReheatRoute.Shape s,@Nullable Stock w,Set<BlockPos> taken){
        // Routes were already ordered by drive cost. Prefer an actual ready
        // receiving station, then the one with fewer real pieces on the way.
        var routes=s.routes(k);if(routes.size()==1){var p=routes.getFirst();
            return w==null?(room(p.entry(),null,taken)?p:null):(canJoin(w,p)?p:null);}
        var booked=new HashMap<BlockPos,Integer>();for(var a:loads)if(a!=w&&a.outlet!=null)booked.merge(a.outlet,1,Integer::sum);
        ReheatRoute.Path best=null;int bestRank=Integer.MAX_VALUE;
        for(var p:routes){
            if(w!=null?!canJoin(w,p):!room(p.entry(),null,taken))continue;
            var e=p.exit();boolean ready=QuenchBath.offer(l,e.outer(),e.side().getOpposite(),k,l.getGameTime(),null);
            int rank=(ready?0:MAX+1)+booked.getOrDefault(e.at(),0);
            if(rank<bestRank){bestRank=rank;best=p;}
        }return best;
    }
    private ReheatRoute.@Nullable Path course(ServerLevel l,Stock w,ReheatRoute.Shape s,Set<BlockPos> taken){
        if(w.outlet!=null)for(var p:s.routes(w.kind))if(w.outlet.equals(p.exit().at())&&find(w,p)>=0)return p;
        var p=assign(l,w.kind,s,w,taken);if(p!=null){w.outlet=p.exit().at();w.index=find(w,p);setChanged();}return p;
    }
    private final SnapshotJournal<Integer> feedSeat=new SnapshotJournal<>(){
        @Override protected Integer createSnapshot(){return loads.size();}
        @Override protected void revertToSnapshot(Integer n){while(loads.size()>n)loads.removeLast();}
        @Override protected void onRootCommit(Integer n){maxStock=Math.max(maxStock,loads.size());setChanged();}
    };
    private void beltFeed(ServerLevel l,ReheatRoute.Shape s,Set<BlockPos> taken){
        var mouth=s.charge();var belt=BeltPortTransfer.at(l,mouth.outer(),mouth.side().getOpposite(),false);if(belt==null)return;
        var offered=belt.getResource(0);if(offered.isEmpty())return;
        int k=offered.equals(ItemResource.of(QuenchBath.raw(1)))?1:offered.equals(ItemResource.of(QuenchBath.raw(2)))?2:0;
        if(k==0)return;var p=assign(l,k,s,null,taken);if(p==null)return;
        try(var tx=Transaction.openRoot()){
            if(isRemoved()||shape!=s||belt.extract(0,offered,1,tx)!=1)return;
            feedSeat.updateSnapshots(tx);var w=new Stock(k,p.entry().seat());w.outlet=p.exit().at();loads.add(w);tx.commit();
        }working++;
    }
    private void queue(ServerLevel l,ReheatRoute.Shape s,Set<BlockPos> taken){
        if(loads.size()>=MAX)return;
        // Honour the order in the actual feed bin instead of permanently
        // starving small stock behind a ring that cannot pass a narrow corner.
        var bin=MechanicalPressBlock.inventory(l,s.charge().outer());if(bin==null){beltFeed(l,s,taken);return;}
        for(int i=0;i<bin.getContainerSize();i++){
            var stack=bin.getItem(i);int k=stack.is(STEPPED_SHAFT.get())?1:stack.is(FORGED_RING.get())?2:0;
            if(k==0)continue;var p=assign(l,k,s,null,taken);if(p==null)continue;
            if(take(l,s.charge().outer(),QuenchBath.raw(k),()->{var a=new Stock(k,p.entry().seat());a.outlet=p.exit().at();loads.add(a);maxStock=Math.max(maxStock,loads.size());})){working++;return;}
        }
    }
    void step(ServerLevel l){
        final long now=l.getGameTime();if(busy||lastTick==now||isRemoved())return;lastTick=now;busy=true;
        try{
            var body=VoxelPlant.read(l,worldPosition);bind(l,body);var s=shape;
            if(s==null||SignalLanes.held(l,worldPosition)){working=0;return;}
            var taken=new HashSet<BlockPos>();for(var w:loads)taken.addAll(occupied(w));
            int old=working;working=0;int stepAllowance=1000;
            // Oldest first: a previously cleared front berth can admit its
            // successor this stroke. Each stock is processed at most once.
            for(var w:List.copyOf(loads)){
                if(isRemoved()||snapshot!=body||VoxelPlant.read(l,worldPosition)!=body)return;
                var path=course(l,w,s,taken);if(path==null)continue;
                var index=find(w,path);if(index<0)continue;
                var t=path.way().get(index);w.index=index;
                var heat=path.firing().get(t);
                if(w.heat<target(w.kind)&&heat!=null){
                    if(fire(l,w,heat)){working++;if(w.heat==target(w.kind))w.warmUntil=now+hotTicks(w.kind);setChanged();}
                    continue;
                }
                if(index+1==path.way().size()){
                    if(w.heat<target(w.kind))continue;var port=path.exit();
                    // A hot charge owns its heat once. Waiting by a clogged
                    // exit doesn't renew its deadline or do another free firing.
                    if(QuenchBath.offer(l,port.outer(),port.side().getOpposite(),w.kind,w.warmUntil,()->{loads.remove(w);occupied(w).forEach(taken::remove);delivered++;setChanged();}))working++;
                    continue;
                }
                var next=path.way().get(index+1);int cost=workBetween(w.kind,w.at,next.seat());
                if(!room(next,w,taken)||stepAllowance<cost)continue;
                int need=cost-bank;if(need>0){int paid=power(l,need);if(paid<=0)continue;bank+=paid;spent+=paid;setChanged();}
                if(bank<cost||isRemoved()||VoxelPlant.read(l,worldPosition)!=body||SignalLanes.held(l,worldPosition))continue;
                bank-=cost;stepAllowance-=cost;occupied(w).forEach(taken::remove);w.from=w.at;w.at=next.seat();taken.addAll(next.cells());w.index=index+1;w.moved=now;working++;setChanged();
            }
            if(!isRemoved()&&VoxelPlant.read(l,worldPosition)==body)queue(l,s,taken);
            if(working>0||old!=working){setChanged();publish(l);}
        }finally{busy=false;}
    }
    private static int hi(long v){return (int)(v>>>32);}private static long merge(int hi,int lo){return ((long)hi<<32)|(lo&0xffffffffL);}
    private int[] stockData(){var a=new int[loads.size()*10];int j=0;
        for(var w:loads){long at=w.at.subtract(worldPosition).asLong(),from=w.from.subtract(worldPosition).asLong();
            a[j++]=w.kind;a[j++]=hi(at);a[j++]=(int)at;a[j++]=w.heat;a[j++]=hi(w.warmUntil);a[j++]=(int)w.warmUntil;
            a[j++]=hi(from);a[j++]=(int)from;a[j++]=w.index;a[j++]=(int)w.moved;}
        return a;
    }
    private void publish(ServerLevel l){if(!isRemoved()){var st=getBlockState();l.sendBlockUpdated(worldPosition,st,st,Block.UPDATE_CLIENTS);}}
    public int[] draw(){return sprites;}
    public AABB extent(){if(bounds!=null)return bounds;var b=new AABB(worldPosition);
        for(int j=0;j+9<sprites.length;j+=10){int w=sprites[j];var p=worldPosition.offset(BlockPos.of(merge(sprites[j+1],sprites[j+2])));
            var f=worldPosition.offset(BlockPos.of(merge(sprites[j+6],sprites[j+7])));b=b.minmax(new AABB(p).expandTowards(w-1,0,w-1)).minmax(new AABB(f).expandTowards(w-1,0,w-1));}
        return bounds=b.inflate(.25);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState st){if(level instanceof ServerLevel l){
        var original=List.copyOf(loads);loads.clear();for(var w:original)Block.popResource(l,p,new ItemStack(QuenchBath.raw(w.kind)));
    }super.preRemoveSideEffects(p,st);}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putIntArray("walking_stock",stockData());o.putInt("walking_drive",bank);
        int[] goals=new int[3*loads.size()];int t=0;for(var w:loads){if(w.outlet!=null){long n=w.outlet.subtract(worldPosition).asLong();goals[t]=1;goals[t+1]=hi(n);goals[t+2]=(int)n;}t+=3;}o.putIntArray("walking_destinations",goals);
        int[] a=new int[flame.size()*3];int j=0;for(var e:flame.entrySet()){long at=e.getKey().subtract(worldPosition).asLong();a[j++]=hi(at);a[j++]=(int)at;a[j++]=e.getValue();}o.putIntArray("walking_fire",a);
        o.putLong("walking_paid",spent);o.putLong("walking_fuel",coal);o.putLong("walking_out",delivered);o.putInt("walking_peak",maxStock);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);loads.clear();flame.clear();
        var ends=i.getIntArray("walking_destinations").orElse(new int[0]);var stock=i.getIntArray("walking_stock").orElse(new int[0]);for(int j=0;j+9<stock.length&&loads.size()<MAX;j+=10){
            int k=stock[j];if(k<1||k>2)continue;var at=worldPosition.offset(BlockPos.of(merge(stock[j+1],stock[j+2])));
            var w=new Stock(k,at);w.heat=Math.clamp(stock[j+3],0,target(k));w.warmUntil=merge(stock[j+4],stock[j+5]);w.index=Math.clamp(stock[j+8],0,MAX*2);int off=j/10*3;
            if(off+2<ends.length&&ends[off]==1)w.outlet=worldPosition.offset(BlockPos.of(merge(ends[off+1],ends[off+2])));loads.add(w);}
        var fs=i.getIntArray("walking_fire").orElse(new int[0]);for(int j=0;j+2<fs.length&&flame.size()<MAX;j+=3){
            var p=worldPosition.offset(BlockPos.of(merge(fs[j],fs[j+1])));flame.put(p,Math.clamp(fs[j+2],0,FUEL_STEPS-1));}
        bank=Math.clamp(i.getIntOr("walking_drive",0),0,1000);spent=Math.max(0L,i.getLongOr("walking_paid",0));coal=Math.max(0L,i.getLongOr("walking_fuel",0));
        delivered=Math.max(0L,i.getLongOr("walking_out",0));maxStock=Math.clamp(i.getIntOr("walking_peak",0),0,MAX);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){var tag=new CompoundTag();tag.putIntArray("walking_motion",stockData());return tag;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    private void wire(ValueInput i){var a=i.getIntArray("walking_motion").orElse(new int[0]);if(a.length%10==0&&a.length<=MAX*10){sprites=a;bounds=null;}}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput i){wire(i);}
    @Override public void handleUpdateTag(ValueInput i){wire(i);}
}
