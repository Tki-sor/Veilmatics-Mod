package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.VesselCourses;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// Authoritative finite water and paid shaft work; dismantling a bay does not duplicate
/// or erase a bucket. Overfull plants refuse new water until drained or extended.
public final class WaterworksEntity extends BlockEntity {
    private static final FluidResource WATER=FluidResource.of(Fluids.WATER);
    private int water,paid,cursor,dewCredit;
    private int shoreJ,shoreCursor,motorCursor;
    private long shoreWindow;
    private final java.util.Map<BlockPos,Integer> shoreMeasured=new java.util.HashMap<>();
    private int pureMb,carbonUses,polishJ,polishCursor;
    private java.util.List<RinseTrains.Train> polishLines=java.util.List.of();
    private String polishReason="join";
    private java.util.List<DewRecovery.Bank> dewBanks=java.util.List.of();
    private final java.util.Map<BlockPos,Long> wetFins=new java.util.HashMap<>();
    private final java.util.Map<DewRecovery.Bank,DewRecovery.Meter> meters=new java.util.HashMap<>();
    private boolean glassDirty=true;
    private long due;
    private VoxelPlant.@Nullable Snapshot last;
    WaterworksRack rack=WaterworksRack.EMPTY;
    private final Liquid liquid=new Liquid();
    public WaterworksEntity(BlockPos p,BlockState s){super(ContentRegistry.WATERWORKS_STORE.get(),p,s);}
    public int volume(){return water;}
    public int prepayment(){return paid;}
    void refresh(VoxelPlant.Snapshot shape){
        if(shape==last)return;
        last=shape;rack=WaterworksRack.form(shape);dewBanks=DewRecovery.form(shape);polishLines=RinseTrains.find(shape);meters.clear();wetFins.clear();glassDirty=true;due=0;
    }
    static @Nullable WaterworksEntity at(ServerLevel l,VoxelPlant.Snapshot shape){
        var core=shape.core();
        return core!=null && TransportBlockEntity.present(l,core) instanceof WaterworksEntity unit && !unit.isRemoved()?unit:null;
    }
    static @Nullable Tap tap(ServerLevel l,BlockPos pos,@Nullable Direction face){
        var s=PowerCableBlock.loaded(l,pos);
        if(s==null || !(s.getBlock() instanceof WaterworksBlock.Port) || l.hasNeighborSignal(pos))return null;
        var neck=s.getValue(WaterworksBlock.Port.FACING);
        if(face!=null && face!=neck)return null;
        var shape=VoxelPlant.read(l,pos);
        if(!shape.formed())return null;
        var part=shape.parts().get(pos);
        if(part==null || !part.exposed(neck))return null;
        var store=at(l,shape);
        if(store==null)return null;
        store.refresh(shape);
        return store.rack.courses().capacity()>0 ? new Tap(l,pos.immutable(),neck,store,s.getValue(WaterworksBlock.Port.OUTLET)):null;
    }

    /// Another mod can cache the same NeoForge wall handle across a closed gate,
    /// a rebuild, or a reversed manifold. It never owns stock or pins a controller.
    record WallHandle(ServerLevel level,BlockPos pos,@Nullable Direction side) implements ResourceHandler<FluidResource>{
        private @Nullable Tap live(int slot){return slot==0?tap(level,pos,side):null;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){var t=live(slot);return t==null?FluidResource.EMPTY:t.getResource(slot);}
        @Override public long getAmountAsLong(int slot){var t=live(slot);return t==null?0:t.getAmountAsLong(slot);}
        @Override public long getCapacityAsLong(int slot,FluidResource f){var t=live(slot);return t==null?0:t.getCapacityAsLong(slot,f);}
        @Override public boolean isValid(int slot,FluidResource f){var t=live(slot);return t!=null&&t.isValid(slot,f);}
        @Override public int insert(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            var t=live(slot);return t==null?0:t.insert(slot,f,n,tx);
        }
        @Override public int extract(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            var t=live(slot);return t==null?0:t.extract(slot,f,n,tx);
        }
    }

    private final class Liquid extends SnapshotJournal<Integer> {
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer n){water=n;}
        @Override protected void onRootCommit(Integer old){
            if(old!=water){setChanged();glassDirty=true;}
        }
        int move(int n,boolean fill,TransactionContext tx){
            int take=fill?Math.min(n,Math.max(0,rack.courses().capacity()-water)):Math.min(n,water);
            if(take>0){updateSnapshots(tx);water+=fill?take:-take;}
            return take;
        }
    }

    record Tap(ServerLevel level,BlockPos pos,Direction face,WaterworksEntity owner,boolean out)
            implements ResourceHandler<FluidResource>{
        private boolean same(){
            var live=tap(level,pos,face);
            return live!=null && live.owner==owner && live.out==out;
        }
        int available(){return out ? Math.max(0,owner.water-owner.rack.courses().below16(pos.getY()*16+8)):0;}
        int room(){return !out?Math.max(0,owner.rack.courses().capacity()-owner.water):0;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return slot==0 && same() && owner.water>0?WATER:FluidResource.EMPTY;}
        @Override public long getAmountAsLong(int slot){return slot==0 && same()?owner.water:0;}
        @Override public long getCapacityAsLong(int slot,FluidResource fluid){return isValid(slot,fluid)?Math.max(owner.water,owner.rack.courses().capacity()):0;}
        @Override public boolean isValid(int slot,FluidResource fluid){return slot==0 && (fluid.isEmpty()||fluid.equals(WATER)) && same();}
        @Override public int insert(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            return !out && isValid(slot,f)?owner.liquid.move(n,true,tx):0;
        }
        @Override public int extract(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            return out && isValid(slot,f)?owner.liquid.move(Math.min(n,available()),false,tx):0;
        }
    }

    void step(ServerLevel l){
        long now=l.getGameTime();
        if(now<due || (!glassDirty && water==0 && dewBanks.isEmpty() && polishLines.isEmpty() && rack.shores().isEmpty()))return;
        due=now+PowerWindow.TICKS;
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        var shape=VoxelPlant.read(l,worldPosition);
        refresh(shape);
        due=now+PowerWindow.TICKS;
        if(!shape.formed() || rack==WaterworksRack.EMPTY || !worldPosition.equals(shape.core()))return;
        if(glassDirty){
            glassDirty=false;
            FloatSwitch.wake(l,worldPosition);
            for(var p:rack.windows()){
                FloatSwitch.wake(l,p);
                var s=PowerCableBlock.loaded(l,p);
                if(s!=null && s.getBlock() instanceof WaterworksBlock.Glass) {
                    int band=Math.ceilDiv(rack.courses().wet16(p.getY(),water),4);
                    if(band!=s.getValue(WaterworksBlock.Glass.LEVEL))
                        l.setBlock(p,s.setValue(WaterworksBlock.Glass.LEVEL,band),Block.UPDATE_CLIENTS);
                }
            }
        }
        var busy=rack.shores().isEmpty()||l.hasNeighborSignal(worldPosition)?java.util.Set.<BlockPos>of():drawShore(l,now);
        if(!dewBanks.isEmpty()&&!l.hasNeighborSignal(worldPosition))condense(l,now);
        if(!polishLines.isEmpty()&&!l.hasNeighborSignal(worldPosition))polish(l);
        if(water<=0 || rack.ports().isEmpty() || l.hasNeighborSignal(worldPosition))return;
        for(int i=0;i<rack.ports().size();i++){
            int index=Math.floorMod(cursor+i,rack.ports().size());
            var p=rack.ports().get(index);var tap=tap(l,p,null);
            if(tap==null || !tap.out || tap.owner!=this)continue;
            Direction face=tap.face;
            var line=FluidLine.makeup(l,p.relative(face),face.getOpposite());
            if(line.exhausted()||line.hot()||line.room()<=0||line.feeds(worldPosition))continue;
            var courses=rack.courses();int crest=Math.max(p.getY()*16+8,line.crest16(p));
            int free=Math.min(line.room(),courses.gravity(water,p.getY()*16+8,crest));
            // Surge above installed capacity remains accessible from the lowest wall port.
            if(water>courses.capacity() && crest<=courses.surface16(water))
                free=Math.max(free,Math.min(water-courses.capacity(),VesselCourses.PACKET_MB));
            int need=Math.min(water,Math.min(line.room(),VesselCourses.PACKET_MB*Math.min(8,rack.motors().size()-busy.size())));
            int cost=courses.liftJPerMb(water,crest);
            // Above eight blocks the line needs a real intermediate lift station.
            if(crest-courses.surface16(water)>8*16)need=0;
            int assisted=0;
            if(free==0 && need>0){
                int max=Math.min(need*cost,32_000);
                for(var motor:rack.motors()){
                    if(paid>=max)break;
                    if(busy.contains(motor))continue;
                    var ms=PowerCableBlock.loaded(l,motor);
                    if(ms==null || !(ms.getBlock() instanceof WaterworksBlock.Impeller) || l.hasNeighborSignal(motor))continue;
                    int packet=Math.min(VesselCourses.PACKET_MB*cost,2000);
                    int received=PowerCableBlock.transfer(l,motor,null,Math.min(max-paid,packet),packet,true);
                    if(received>0){
                        paid+=received;setChanged();
                        l.setBlock(motor,ms.cycle(WaterworksBlock.Impeller.STROKE),Block.UPDATE_CLIENTS);
                    }
                }
                assisted=Math.min(need,paid/cost);
            }
            int want=free>0?Math.min(free,line.room()):assisted;
            if(want==0)continue;
            int moved;
            try(var tx=Transaction.openRoot()){
                if(!tap.same())continue;
                moved=line.supply(want,tx);
                if(moved<=0 || liquid.move(moved,false,tx)!=moved)continue;
                tx.commit();
            }
            if(free==0)paid-=moved*cost;
            cursor=(index+1)%rack.ports().size(); setChanged();break;
        }
    }
    int shoreFlow(ServerLevel l,BlockPos p){
        return l.getGameTime()-shoreWindow<=PowerWindow.TICKS?shoreMeasured.getOrDefault(p,0):0;
    }
    private java.util.Set<BlockPos> drawShore(ServerLevel l,long now){
        shoreMeasured.clear();shoreWindow=now;
        var motors=rack.motors();var grates=rack.shores();int room=rack.courses().capacity()-water;
        if(motors.isEmpty()||room<=0)return java.util.Set.of();
        var busy=new java.util.HashSet<BlockPos>();int screenStart=Math.floorMod(shoreCursor,grates.size()),motorStart=Math.floorMod(motorCursor,motors.size());
        int examined=0,mi=0;
        for(;examined<Math.min(16,grates.size())&&mi<Math.min(8,motors.size())&&room>0;examined++){
            var p=grates.get((screenStart+examined)%grates.size());var state=PowerCableBlock.loaded(l,p);
            if(state==null)continue;var wet=ShoreIntake.surface(l,p,state);if(wet==null)continue;
            int natural=RiverReach.available(l,wet);
            int lift=Math.max(0,Math.ceilDiv(rack.courses().surface16(water)-(wet.getY()+1)*16,16));
            if(natural<=0||lift>8)continue;
            int cost=io.github.tki_sor.veilmatics.simulation.Electrical.PUMP_J_PER_MB+lift*VesselCourses.LIFT_J_PER_MB;
            int request=Math.min(natural,Math.min(room,VesselCourses.PACKET_MB));
            // At most one physical shaft stroke per motor per window, including
            // an assisted delivery through a high outlet later in this same step.
            for(;mi<Math.min(8,motors.size());){
                var motor=motors.get((motorStart+mi++)%motors.size());var ms=PowerCableBlock.loaded(l,motor);
                if(ms==null||!(ms.getBlock() instanceof WaterworksBlock.Impeller)||l.hasNeighborSignal(motor))continue;
                int wanted=request*cost,gain=0;
                if(shoreJ<wanted){int packet=Math.min(2000,VesselCourses.PACKET_MB*cost);
                    gain=PowerCableBlock.transfer(l,motor,null,Math.min(packet,wanted-shoreJ),packet,true);
                    if(gain>0){shoreJ+=gain;setChanged();busy.add(motor);}
                }
                if(isRemoved()||last!=VoxelPlant.read(l,worldPosition)||l.hasNeighborSignal(p))return busy;
                int max=Math.min(shoreJ/cost,request);if(max<=0)continue;
                int moved=RiverReach.draw(l,wet,max,false,n->{
                    if(last!=VoxelPlant.read(l,worldPosition)||l.hasNeighborSignal(worldPosition)||l.hasNeighborSignal(p)||l.hasNeighborSignal(motor))return 0;
                    try(var tx=Transaction.openRoot()){int accepted=liquid.move(n,true,tx);tx.commit();return accepted;}
                });
                if(moved>0){
                    shoreJ-=moved*cost;room-=moved;busy.add(motor);shoreMeasured.put(p,moved);setChanged();
                    if(l.getBlockState(motor)==ms)l.setBlock(motor,ms.cycle(WaterworksBlock.Impeller.STROKE),Block.UPDATE_CLIENTS);
                }
                break;
            }
        }
        shoreCursor=(screenStart+Math.max(1,examined))%grates.size();
        motorCursor=(motorStart+Math.max(1,mi))%motors.size();return busy;
    }

    int pureWater(){return pureMb;}
    int charcoalLife(){return carbonUses;}
    net.minecraft.network.chat.Component polishInfo(){
        return net.minecraft.network.chat.Component.translatable("status.veilmatics.polish.read",pureMb,polishLines.size()*RinseTrains.DRUM,carbonUses,
                net.minecraft.network.chat.Component.translatable("status.veilmatics.polish."+polishReason));
    }
    private void polish(ServerLevel l){
        int start=Math.floorMod(polishCursor,polishLines.size());
        var used=new java.util.HashSet<BlockPos>();
        for(int n=0;n<polishLines.size();n++){
            var line=polishLines.get((start+n)%polishLines.size());
            if(l.hasNeighborSignal(line.head())||l.hasNeighborSignal(line.bed())){polishReason="off";continue;}
            if(pureMb>=RinseTrains.DRUM && ComparatorOutput.canNotify(l,line.canisters())){
                var box=MechanicalPressBlock.inventory(l,line.canisters());var bottles=new ElectricWorkshopBlock.Batch(l);
                if(box!=null&&bottles.reserve(box,ContentRegistry.EMPTY_CANISTER.get(),-1)&&bottles.reserve(box,ContentRegistry.RINSE_CANISTER.get(),1)){
                    pureMb-=RinseTrains.DRUM;setChanged();bottles.release();
                    if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
                }
            }
            if(pureMb+RinseTrains.PRODUCT>polishLines.size()*RinseTrains.DRUM){polishReason="bottles";continue;}
            int raw=RinseTrains.drawMb(line.route().size()),cost=RinseTrains.workJ(line.route().size());
            if(water<raw){polishReason="water";continue;}
            if(line.route().stream().anyMatch(p->used.contains(p)||l.hasNeighborSignal(p))){polishReason="off";continue;}
            boolean chargeCarbon=carbonUses==0;
            var coal=new ElectricWorkshopBlock.Batch(l);
            if(chargeCarbon&&(!ComparatorOutput.canNotify(l,line.charcoal())||!coal.reserve(line.charcoal(),net.minecraft.world.item.Items.CHARCOAL,-1))){polishReason="carbon";continue;}
            if(polishJ<cost){
                var port=line.route().getFirst();int charge=PowerCableBlock.transfer(l,port,null,cost-polishJ,cost,true);
                if(charge>0){polishJ+=charge;setChanged();}
            }
            if(polishJ<cost){polishReason="power";continue;}
            if(isRemoved()||last!=VoxelPlant.read(l,worldPosition)||water<raw) return;
            // Rebuild the live material reservation after synchronous power callbacks.
            var pay=new ElectricWorkshopBlock.Batch(l);
            if(chargeCarbon&&!pay.reserve(line.charcoal(),net.minecraft.world.item.Items.CHARCOAL,-1)){polishReason="carbon";continue;}
            try(var tx=Transaction.openRoot()){
                if(liquid.move(raw,false,tx)!=raw)continue;
                tx.commit();
            }
            polishJ-=cost;pureMb+=RinseTrains.PRODUCT;carbonUses=(chargeCarbon?RinseTrains.CARBON_USES:carbonUses)-1;
            used.addAll(line.route());polishReason="working";setChanged();
            if(chargeCarbon)pay.release();
            if(isRemoved()||last!=VoxelPlant.read(l,worldPosition))return;
        }
        polishCursor=(start+1)%polishLines.size();
    }
    boolean dewWet(BlockPos p,long now){return now-wetFins.getOrDefault(p,Long.MIN_VALUE/2)<15;}
    int dewCredit(){return dewCredit;}
    net.minecraft.network.chat.Component dewReport(BlockPos p){
        for(var bank:dewBanks){
            if(!bank.heads().contains(p)&&bank.fins().stream().noneMatch(f->f.pos().equals(p)))continue;
            var m=meters.get(bank);
            if(m==null||level==null||level.getGameTime()-m.when()>15)return net.minecraft.network.chat.Component.translatable("status.veilmatics.dew.idle");
            if(m.faces()==0)return net.minecraft.network.chat.Component.translatable("status.veilmatics.dew.intake");
            return net.minecraft.network.chat.Component.translatable("status.veilmatics.dew.rate",m.faces(),m.water()*2,m.spent()*2);
        }
        return net.minecraft.network.chat.Component.translatable("status.veilmatics.dew.disconnect");
    }
    private void condense(ServerLevel l,long now){
        for(var bank:dewBanks){
            int room=rack.courses().capacity()-water;
            if(room<=0){meters.remove(bank);continue;}
            int grade=DewRecovery.moisture(l,bank.fins().getFirst().pos());
            if(grade==0){meters.remove(bank);continue;}
            // Freeze the exposure survey once for this cycle; a crowded row
            // loses intake area even though it still belongs to the machine.
            var exposed=new java.util.ArrayList<DewRecovery.Fin>();int faces=0;
            for(var f:bank.fins()){int n=DewRecovery.air(l,f);if(n>0){faces+=n;exposed.add(f);}}
            int unit=DewRecovery.cost(grade);
            int max=Math.min(room,io.github.tki_sor.veilmatics.simulation.DewCycle.possible(grade,faces,bank.heads().size()));
            int collected=0,in=0;
            boolean enabled=false;
            for(var head:bank.heads()){
                if(l.hasNeighborSignal(head))continue;
                enabled=true;
                int add=DewRecovery.draw(l,head,Math.max(0,max*unit-dewCredit));
                if(add>0){dewCredit+=add;in+=add;setChanged();}
                if(dewCredit>=max*unit)break;
            }
            if(enabled&&max>0&&dewCredit>=unit){
                try(var tx=Transaction.openRoot()){
                    collected=liquid.move(Math.min(max,dewCredit/unit),true,tx);
                    tx.commit();
                }
                dewCredit-=collected*unit;
                if(collected>0){
                    setChanged();
                    for(int i=0;i<Math.min(collected,exposed.size());i++){
                        var f=exposed.get(Math.floorMod(now/PowerWindow.TICKS+i,exposed.size()));
                        wetFins.put(f.pos(),now);
                        var st=PowerCableBlock.loaded(l,f.pos());
                        if(st!=null && st.getBlock() instanceof DewParts.Coil && !st.getValue(DewParts.Coil.WET)){
                            l.setBlock(f.pos(),st.setValue(DewParts.Coil.WET,true),Block.UPDATE_CLIENTS);
                            l.scheduleTick(f.pos(),st.getBlock(),12);
                        }
                    }
                }
            }
            meters.put(bank,new DewRecovery.Meter(faces,grade,collected,in,now));
        }
    }
    @Override protected void loadAdditional(ValueInput input){
        super.loadAdditional(input);water=Math.max(0,input.getIntOr("water_mb",0));paid=Math.clamp(input.getIntOr("pump_j",0),0,32_000);
        shoreJ=Math.clamp(input.getIntOr("shore_j",0),0,32000);shoreCursor=input.getIntOr("shore_cursor",0);motorCursor=input.getIntOr("shore_motor",0);
        pureMb=Math.clamp(input.getIntOr("pure_mb",0),0,VoxelPlant.PART_LIMIT*RinseTrains.DRUM);carbonUses=Math.clamp(input.getIntOr("carbon_uses",0),0,RinseTrains.CARBON_USES);polishJ=Math.clamp(input.getIntOr("polish_j",0),0,2000);polishCursor=input.getIntOr("polish_cursor",0);
        dewCredit=Math.clamp(input.getIntOr("dew_j",0),0,199);cursor=Math.max(0,input.getIntOr("next_port",0));last=null;rack=WaterworksRack.EMPTY;glassDirty=true;due=0;
    }
    @Override protected void saveAdditional(ValueOutput output){
        super.saveAdditional(output);output.putInt("shore_j",shoreJ);output.putInt("shore_cursor",shoreCursor);output.putInt("shore_motor",motorCursor);output.putInt("pure_mb",pureMb);output.putInt("carbon_uses",carbonUses);output.putInt("polish_j",polishJ);output.putInt("polish_cursor",polishCursor);output.putInt("water_mb",water);output.putInt("pump_j",paid);output.putInt("dew_j",dewCredit);output.putInt("next_port",cursor);
    }
}
