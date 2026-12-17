package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/// The furnace is the occupied volume of a player's structure, not a template
/// bounding box. Only a physically adjacent vessel and field winding share a melt.
public final class InductionHearth extends VoxelPlantBlock implements ProcessBuffer.Host, PowerInlet {
    static final String FAMILY="foundry", CORE="hearth", POT="crucible", WINDING="inductor", FEED="feed", TAP="tap";
    static final int WINDOW=PowerWindow.TICKS;
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    public InductionHearth(BlockBehaviour.Properties p) {super(p,FAMILY,CORE,true);}
    @Override public int tankCapacity(){return 8000;}
    @Override public boolean acceptsPower(BlockState s,Direction d){return true;}

    public static final class Winding extends VoxelPlantBlock implements ProcessBuffer.Host {
        @Override public int tankCapacity(){return 0;}
        public Winding(BlockBehaviour.Properties p){super(p,FAMILY,WINDING,false);}
    }
    /// A render receipt identifies only the real neighbouring bath and its metal.
    /// No client flood-fill and no list of all modules travels over the network.
    private static int receipt(Cell c,Heat heat){
        var d=Direction.getNearest(c.pot().getX()-c.coil().getX(),c.pot().getY()-c.coil().getY(),c.pot().getZ()-c.coil().getZ(),Direction.UP);
        return heat.bill().material()|((d.get3DDataValue()+1)<<20);
    }
    public static Direction coupledBath(int receipt) {
        int n=receipt>>>20;
        return n>0 && n<=6 ? Direction.from3DDataValue(n-1) : null;
    }
    record Cell(BlockPos pot,BlockPos coil){}
    record Layout(VoxelPlant.Snapshot shape,List<Cell> cells,List<BlockPos> intakes,List<BlockPos> outlets){}
    private record Job(Cell cell,Heat heat){}
    private record Stock(BlockPos pos,Container box){}
    private record Heat(Item input,Item output,HotBlast.Load bill){}
    private record Dispatch(ElectricWorkshopBlock.Batch batch,Heat heat){}

    @Override protected boolean accepts(VoxelPlant.Snapshot s) {
        if(s.count(FEED)<1 || s.count(TAP)<1 || s.count(POT)<1 || s.count(WINDING)<1) return false;
        boolean feed=false,tap=false,hot=false;
        for(var part:s.parts().values()){
            if(part.role().equals(POT) && !hot){
                for(var d:Direction.values()){var coil=s.parts().get(part.pos().relative(d));if(coil!=null && coil.role().equals(WINDING)){hot=true;break;}}
            } else if(part.role().equals(FEED)||part.role().equals(TAP)){
                for(var d:Direction.values()) if(part.exposed(d)){
                    if(part.role().equals(FEED)) feed=true; else tap=true;
                    break;
                }
            }
            if(hot&&feed&&tap) return true;
        }
        return false;
    }

    /// Find a maximum matching, not the nearest free winding. A bend can have a
    /// vessel with two possible coils beside a vessel with only one. Both must
    /// work if there is a valid coupling. Iterative to avoid deep recursion.
    static Layout layout(VoxelPlant.Snapshot s) {
        var pots=new TreeSet<BlockPos>(); var coils=new HashSet<BlockPos>();
        var inputs=new TreeSet<BlockPos>();var outputs=new TreeSet<BlockPos>();
        for(var p:s.parts().values()) switch(p.role()){
            case POT -> pots.add(p.pos());
            case WINDING -> coils.add(p.pos());
            case FEED,TAP -> {var ends=p.role().equals(FEED)?inputs:outputs;
                for(var d:Direction.values()) if(p.exposed(d))ends.add(p.pos().relative(d));}
        }
        var owner=new HashMap<BlockPos,BlockPos>();
        var pair=new HashMap<BlockPos,BlockPos>();
        for(var start:pots){
            var prior=new HashMap<BlockPos,BlockPos>();
            var seenPots=new HashSet<BlockPos>();
            var q=new ArrayDeque<BlockPos>(); q.add(start); seenPots.add(start);
            BlockPos free=null;
            while(!q.isEmpty()&&free==null){
                var p=q.remove();
                for(var d:Direction.values()){
                    var c=p.relative(d); if(!coils.contains(c)||prior.putIfAbsent(c,p)!=null)continue;
                    var taken=owner.get(c);
                    if(taken==null){free=c;break;}
                    if(seenPots.add(taken))q.add(taken);
                }
            }
            while(free!=null){
                var p=prior.get(free);owner.put(free,p);free=pair.put(p,free);
            }
        }
        var cells=new ArrayList<Cell>(pair.size());
        for(var p:pots){var c=pair.get(p);if(c!=null)cells.add(new Cell(p,c));}
        return new Layout(s,List.copyOf(cells),List.copyOf(inputs),List.copyOf(outputs));
    }

    @Override protected void plantChanged(ServerLevel level,BlockPos p,VoxelPlant.Snapshot shape) {
        var buf=ProcessBuffer.get(level,p,false); if(buf!=null)CACHE.remove(buf);
        if(shape.formed())level.scheduleTick(p,this,1);
    }

    @Override protected void tick(BlockState state,ServerLevel level,BlockPos p,RandomSource source) {
        super.tick(state,level,p,source);
        var s=VoxelPlant.read(level,p);
        if(!s.formed() || !p.equals(s.core()))return;
        var core=ProcessBuffer.get(level,p,true);
        if(core==null)return;
        var plan=CACHE.get(core);
        if(plan==null||plan.shape()!=s){plan=layout(s);CACHE.put(core,plan);}
        if(!SignalLanes.held(level,p) && !plan.cells().isEmpty()){
            var in=stocks(level,plan.intakes());var out=stocks(level,plan.outlets());
            if(!in.isEmpty() && !out.isEmpty()){
                // Do not let two coils prepay the same one batch of ore, carbon,
                // coolant or remaining output space. This is planning, not a debit.
                var queue=new ArrayList<>(plan.cells());
                Collections.rotate(queue,-Math.floorMod(level.getGameTime()/WINDOW,queue.size()));
                var paid=new HashMap<BlockPos,Integer>();
                for(var cell:queue){
                    if(TransportBlockEntity.present(level,cell.coil()) instanceof EnergyBuffer bank)
                        paid.put(cell.coil(),bank.joules());
                }
                queue.sort(Comparator.comparingInt((Cell c)->paid.getOrDefault(c.coil(),0)).reversed());
                var shadow=new ElectricWorkshopBlock.Batch(level);
                var jobs=new ArrayList<Job>();
                int water=core.waterMb();
                for(var cell:queue){
                    if(!paid.containsKey(cell.coil()))continue;
                    var staged=reserve(level,in,out,shadow,water,null);
                    if(staged==null)break;
                    jobs.add(new Job(cell,staged.heat()));
                    shadow=staged.batch();water-=staged.heat().bill().waterMb();
                }
                // A single power inlet is one network consumer. Request its
                // real combined workload once: requesting each coil separately
                // against the same socket's per-window ceiling starves a tier.
                int draw=0,rating=0;
                for(var job:jobs){
                    var bill=job.heat().bill();
                    int need=Math.max(0,bill.workJ()-paid.get(job.cell().coil()));
                    rating+=bill.pulseJ();draw+=Math.min(need,bill.pulseJ());
                }
                int credit=core.joules();
                if(draw>credit){
                    int received=PowerCableBlock.transfer(level,p,null,draw-credit,rating,true);
                    if(core.isRemoved())return;
                    core.store(credit+received);
                }
                for(var job:jobs){
                    if(!run(level,p,core,plan,job.cell(),job.heat()))break;
                }
            }
        }
        if(level.getBlockState(p).is(this))level.scheduleTick(p,this,WINDOW);
    }

    /// Four shares is the existing bulk hot-blast lot, not four new items or
    /// a multiplier applied to every block inside an enclosing cuboid.
    private static Heat heat(Item i){
        int metal;
        Item result;
        if(i==ContentRegistry.IRON_PLATE.get()){metal=HotBlast.STEEL;result=ContentRegistry.STEEL_PLATE.get();}
        else if(RiffleBlock.ferrous(i)||RiffleBlock.cuprous(i)){
            boolean copper=RiffleBlock.cuprous(i);
            result=copper?Items.COPPER_INGOT:Items.IRON_INGOT;
            metal=copper?HotBlast.COPPER:HotBlast.IRON;
            if(i!=Items.RAW_IRON&&i!=Items.RAW_COPPER)metal|=HotBlast.CRUSHED;
        }else return null;
        return new Heat(i,result,new HotBlast.Load(new HotBlast(1,false),3,metal,1,0));
    }
    private static List<Stock> stocks(ServerLevel level,List<BlockPos> ps){
        var r=new ArrayList<Stock>();
        for(var p:ps){
            if(!PowerCableBlock.activePosition(level,p))continue;
            var c=MechanicalPressBlock.inventory(level,p);
            if(c!=null)r.add(new Stock(p,c));
        }
        return r;
    }

    private static Dispatch reserve(ServerLevel level,List<Stock> in,List<Stock> out,
                                    ElectricWorkshopBlock.Batch staged,int water,Heat wanted) {
        // A shared chest may be seen through more than one mouth; sharedReserve
        // canonicalises the two halves of double chests and previous slot edits.
        var tried=new HashSet<Item>();
        for(var src:in) for(int j=0;j<src.box().getContainerSize();j++){
            var stack=src.box().getItem(j); if(stack.isEmpty() || !tried.add(stack.getItem()))continue;
            var heat=heat(stack.getItem());
            if(heat==null || heat.bill().waterMb()>water || wanted!=null && !heat.equals(wanted))continue;
            for(var dest:out){
                var batch=new ElectricWorkshopBlock.Batch(level,new ArrayList<>(staged.changes()));
                if(!acquire(batch,in,heat.input(),heat.bill().size()))continue;
                int coal=heat.bill().coal(0);
                if(coal>0 && !acquireFuel(batch,in,coal))continue;
                if(batch.sharedReserve(dest.box(),dest.pos(),heat.output(),heat.bill().output()))return new Dispatch(batch,heat);
            }
        }
        return null;
    }

    private static boolean acquire(ElectricWorkshopBlock.Batch b,List<Stock> in,Item i,int need){
        for(var src:in){
            for(int n=need;n>0;n--){
                // sharedReserve may stage a partial move before returning false.
                // Try on a copy; leave the parent transaction unchanged on failure.
                var trial=new ElectricWorkshopBlock.Batch(b.level(),new ArrayList<>(b.changes()));
                if(!trial.sharedReserve(src.box(),src.pos(),i,-n))continue;
                b.changes().clear();b.changes().addAll(trial.changes());need-=n;break;
            }
            if(need==0)return true;
        }
        return false;
    }
    private static boolean acquireFuel(ElectricWorkshopBlock.Batch b,List<Stock> in,int n){
        // This heat uses one physical carbon charge. Never substitute energy
        // for the carbon in the actual steel recipe.
        for(var fuel:List.of(Items.COAL,Items.CHARCOAL)){
            var trial=new ElectricWorkshopBlock.Batch(b.level(),new ArrayList<>(b.changes()));
            if(!acquire(trial,in,fuel,n))continue;
            b.changes().clear();b.changes().addAll(trial.changes());return true;
        }
        return false;
    }

    private static boolean run(ServerLevel level,BlockPos pivot,ProcessBuffer core,Layout plan,Cell c,Heat heat){
        if(!(TransportBlockEntity.present(level,c.coil()) instanceof EnergyBuffer winding) ||
                !(winding.getBlockState().getBlock() instanceof Winding) || winding.isRemoved())return false;
        var bill=heat.bill(); int held=winding.joules();
        if(held<bill.workJ()){
            int draw=Math.min(core.joules(),Math.min(bill.workJ()-held,bill.pulseJ()));
            if(draw<=0)return true;
            if(winding.isRemoved()||core.isRemoved())return false;
            core.store(core.joules()-draw);
            winding.store(held+draw);
            ProcessBuffer.signal(level,c.coil(),ProcessBuffer.RUNNING,receipt(c,heat),false);
            WorkshopMeter.observe(core,level.getGameTime(),heat.output(),0,true);
            if(winding.joules()<bill.workJ())return true;
        }
        // A relay, inventory update or chunk boundary can change while drawing
        // real energy. Re-resolve the structure and live external inventories
        // before spending the current or reserving a single gram of product.
        if(core.isRemoved() || winding.isRemoved() || SignalLanes.held(level,pivot))return false;
        var now=VoxelPlant.read(level,pivot);
        if(!now.formed()||!pivot.equals(now.core()) || now!=plan.shape() && !now.parts().equals(plan.shape().parts()))return false;
        var live=reserve(level,stocks(level,plan.intakes()),stocks(level,plan.outlets()),new ElectricWorkshopBlock.Batch(level),core.waterMb(),heat);
        if(live==null)return true;
        try(var water=ProcessBuffer.reserveWater(level,pivot,bill.waterMb())){
            if(water==null)return true;
            winding.store(winding.joules()-bill.workJ());
            live.batch().release();
            water.commit();
        }
        if(!core.isRemoved()) WorkshopMeter.observe(core,level.getGameTime(),live.heat().output(),bill.output(),true);
        return !core.isRemoved() && !winding.isRemoved();
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player who,InteractionHand hand,BlockHitResult hit){
        return ProcessBuffer.bucket(stack)?ProcessBuffer.interact(stack,state,level,pos,who,hand,hit.getDirection())
                :super.useItemOn(stack,state,level,pos,who,hand,hit);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        var s=VoxelPlant.read(level,pos);
        if(!s.formed())return s.message();
        return Component.translatable("status.veilmatics.induction_hearth.pools",layout(s).cells().size(),ProcessBuffer.water(level,pos));
    }
}
