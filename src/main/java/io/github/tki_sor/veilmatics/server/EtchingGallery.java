package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.EtchingPart.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// An open rinse gallery converts real recovered copper directly, without
/// granting an ingot discount or a second byproduct. The supply vessel,
/// material slots, and each independent current meter have separate ledgers.
public final class EtchingGallery extends BlockEntity {
    private static final int BATH_MB=1000;
    private static final FluidResource RINSE=FluidResource.of(Fluids.WATER);
    private static final Comparator<VoxelPlant.Part> ORDER=Comparator.comparingLong(p->p.pos().asLong());
    private int water, cursor;
    private VoxelPlant.@Nullable Snapshot last;
    private List<VoxelPlant.Part> baths=List.of(),feed=List.of(),finished=List.of(),tailings=List.of(),boards=List.of(),externalCrystal=List.of();
    private List<Station> bound=List.of();
    private EtchTrackPlan tracks=EtchTrackPlan.NONE;
    private java.util.Map<BlockPos,VoxelPlant.Part> localBoards=java.util.Map.of();
    private final SnapshotJournal<Integer> ledger=new SnapshotJournal<>(){
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer old){water=old;}
        @Override protected void onRootCommit(Integer old){if(old!=water)setChanged();}
    };

    private final Staging staging = new Staging();
    /// Three real, bounded stock trays. A feed belt places one item at a time;
    /// a production stroke still reserves the whole bill and both outputs.
    private final class Staging implements ResourceHandler<ItemResource> {
        private final int[] amounts=new int[7];
        private final SnapshotJournal<int[]> claims=new SnapshotJournal<>(){
            @Override protected int[] createSnapshot(){return amounts.clone();}
            @Override protected void revertToSnapshot(int[] original){System.arraycopy(original,0,amounts,0,amounts.length);}
            @Override protected void onRootCommit(int[] original){if(!Arrays.equals(original,amounts))setChanged();}
        };
        @Override public int size(){return amounts.length;}
        private ItemResource product(int slot){return switch (slot){
            case 0 -> ItemResource.of(Items.COPPER_NUGGET);
            case 1 -> ItemResource.of(Items.COPPER_INGOT);
            case 2 -> ItemResource.of(Items.AMETHYST_SHARD);
            case 3 -> ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get());
            case 4 -> ItemResource.of(ContentRegistry.SILICA_PLATE.get());
            case 5 -> ItemResource.of(ContentRegistry.COPPER_STRIP.get());
            case 6 -> ItemResource.of(ContentRegistry.CONTROL_CIRCUIT.get());
            default -> ItemResource.EMPTY;
        };}
        private int limit(int slot){return switch(slot){case 0->18;case 1,2,3,4->2;case 5,6->4;default->0;};}
        @Override public ItemResource getResource(int slot){return getAmountAsLong(slot)==0?ItemResource.EMPTY:product(slot);}
        @Override public long getAmountAsLong(int slot){return slot>=0&&slot<size()?amounts[slot]:0;}
        @Override public long getCapacityAsLong(int slot,ItemResource resource){return isValid(slot,resource)?limit(slot):0;}
        @Override public boolean isValid(int slot,ItemResource resource){
            return !isRemoved()&&slot>=0&&slot<size()&&!resource.isEmpty()&&product(slot).equals(resource);
        }
        @Override public int insert(int slot,ItemResource resource,int amount,TransactionContext tx){
            if(amount<=0||!isValid(slot,resource))return 0;
            int room=Math.min(amount,limit(slot)-amounts[slot]);
            if(room>0){claims.updateSnapshots(tx);amounts[slot]+=room;}
            return room;
        }
        @Override public int extract(int slot,ItemResource resource,int amount,TransactionContext tx){
            if(amount<=0||!isValid(slot,resource))return 0;
            int offered=Math.min(amount,amounts[slot]);
            if(offered>0){claims.updateSnapshots(tx);amounts[slot]-=offered;}
            return offered;
        }
        void sip(ResourceHandler<ItemResource> belt){
            var item=belt.getResource(0);
            if(item.isEmpty())return;
            for(int i=0;i<size()-1;i++){
                if(!isValid(i,item)||amounts[i]>=limit(i))continue;
                try(var tx=Transaction.openRoot()){
                    if(insert(i,item,1,tx)==1&&belt.extract(0,item,1,tx)==1)tx.commit();
                }
                return;
            }
        }
        void restore(ValueInput input){
            for(int i=0;i<size();i++)amounts[i]=Math.clamp(input.getIntOr("stock_"+i,0),0,limit(i));
        }
        void persist(ValueOutput out){
            for(int i=0;i<size();i++)if(amounts[i]>0)out.putInt("stock_"+i,amounts[i]);
        }
        void spill(ServerLevel l,BlockPos p){
            for(int i=0;i<size();i++){
                int count=amounts[i];amounts[i]=0;
                if(count>0)Block.popResource(l,p,new ItemStack(product(i).getItem(),count));
            }
        }
    }

    public EtchingGallery(BlockPos p,BlockState s){super(ContentRegistry.ETCHING_GALLERY.get(),p,s);}
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(getLevel() instanceof ServerLevel l)staging.spill(l,p);
        super.preRemoveSideEffects(p,s);
    }
    public int water(){return water;}
    int stagedCopper(){return staging.amounts[0];}
    int stagedCrystals(){return staging.amounts[3];}
    record Station(BlockPos bench,BlockPos terminal,boolean press){
        int joules(){return press?Electrical.ASSEMBLY_J:Electrical.ELECTROLYSIS_J;}
        int waterMb(){return press?0:ProcessWater.ELECTROLYSIS_MB;}
    }
    private static List<VoxelPlant.Part> parts(VoxelPlant.Snapshot s,String role){
        return s.parts().values().stream().filter(p->p.role().equals(role)).sorted(ORDER).toList();
    }
    private static List<VoxelPlant.Part> exposed(VoxelPlant.Snapshot s,String role){
        return parts(s,role).stream().filter(EtchingPart::reaches).toList();
    }
    static List<Station> stations(VoxelPlant.Snapshot s){
        var used=new HashSet<BlockPos>();var result=new ArrayList<Station>();
        for(boolean press:new boolean[]{false,true})
        for(var bed:parts(s,press?PLATEN:BATH)){
            for(var face:Direction.values()){
                if(bed.exposed(face))continue;
                var into=bed.pos().relative(face);var part=s.parts().get(into);
                if(part==null||!part.role().equals(press?PRESS:POWER)||!reaches(part)
                        ||part.state().getValue(Port.FACING)!=face||!used.add(into))continue;
                result.add(new Station(bed.pos(),into,press));break;
            }
        }
        return List.copyOf(result);
    }
    private static VoxelPlant.@Nullable Part adjacentBoardGate(VoxelPlant.Snapshot s,Station station){
        if(!station.press)return null;
        var bed=s.parts().get(station.bench);
        for(var face:Direction.values()){
            if(bed.exposed(face))continue;
            var gate=s.parts().get(station.bench.relative(face));
            if(gate!=null&&gate.role().equals(CIRCUIT)&&gate.state().getValue(Port.FACING)==face&&reaches(gate))return gate;
        }
        return null;
    }
    static boolean ownsBoardGate(VoxelPlant.Snapshot s,BlockPos p){
        if(!s.formed())return false;
        for(var station:stations(s)){
            var gate=adjacentBoardGate(s,station);
            if(gate!=null&&p.equals(gate.pos()))return true;
        }
        return false;
    }
    private void refresh(VoxelPlant.Snapshot s){
        if(s==last)return;
        baths=parts(s,BATH);feed=exposed(s,STOCK);tailings=exposed(s,GRAINS);
        var fitted=stations(s);
        var privateGates=new java.util.LinkedHashMap<BlockPos,VoxelPlant.Part>();
        var usedGates=new HashSet<BlockPos>();
        for(var stage:fitted){
            var gate=adjacentBoardGate(s,stage);
            if(gate!=null&&usedGates.add(gate.pos()))privateGates.put(stage.bench,gate);
        }
        localBoards=java.util.Map.copyOf(privateGates);
        boards=exposed(s,CIRCUIT).stream().filter(gate->!usedGates.contains(gate.pos())).toList();
        boolean hasBoardGate=Head.fitted(s,STOCK,CIRCUIT);
        tracks=EtchTrackPlan.read(s,hasBoardGate?fitted:fitted.stream().filter(station->!station.press()).toList());
        var crystalGates=exposed(s,CRYSTAL);
        externalCrystal=crystalGates.stream().filter(gate->tracks.exports().containsKey(gate.pos())).toList();
        finished=crystalGates.stream().filter(gate->!tracks.exports().containsKey(gate.pos())).toList();
        boolean wetSupply=Head.fitted(s,STOCK,WATER,GRAINS), hasCrystalGate=!finished.isEmpty();
        bound=fitted.stream().filter(station->station.press?hasBoardGate:wetSupply
                &&(tracks.fromBath().containsKey(station.bench)||hasCrystalGate)).toList();
        if(!bound.isEmpty())cursor%=bound.size();
        last=s;
    }
    int capacity(){return baths.size()*BATH_MB;}
    private void markWater(ServerLevel l){
        int left=water;
        for(var part:baths){Bath.show(l,part.pos(),Math.clamp(Math.ceilDiv(Math.max(left,0),BATH_MB/4),0,4));left-=BATH_MB;}
    }
    private List<ResourceHandler<ItemResource>> handlers(ServerLevel l,List<VoxelPlant.Part> ports,boolean receiving){
        var got=new ArrayList<ResourceHandler<ItemResource>>();
        for(var p:ports){
            if(SignalLanes.held(l,p.pos()))continue;
            var face=p.state().getValue(Port.FACING);var other=p.pos().relative(face);
            if(!PowerCableBlock.activePosition(l,other))continue;
            var h=l.getCapability(Capabilities.Item.BLOCK,other,face.getOpposite());
            if(h!=null){got.add(h);continue;}
            var belt=BeltPortTransfer.at(l,other,face.getOpposite(),receiving);
            if(belt!=null){
                if(receiving)got.add(belt);else staging.sip(belt);
            }
        }
        if(!receiving)got.addFirst(staging);
        return got;
    }
    private static boolean change(List<ResourceHandler<ItemResource>> boxes,ItemResource resource,int wanted,
                                  boolean insert,Transaction tx){
        int remaining=wanted;
        for(var box:boxes)for(int slot=0;slot<box.size();slot++){
            if(insert)remaining-=box.insert(slot,resource,remaining,tx);
            else if(resource.equals(box.getResource(slot)))remaining-=box.extract(slot,resource,remaining,tx);
            if(remaining==0)return true;
        }
        return false;
    }
    private record Output(List<ResourceHandler<ItemResource>> ports,
                          @Nullable ResourceHandler<ItemResource> spool,int spoolSlot) {}
    private record Supply(List<ResourceHandler<ItemResource>> inputs,List<ResourceHandler<ItemResource>> chips,
                          List<ResourceHandler<ItemResource>> scraps,Output sharedBoards,
                          java.util.Map<BlockPos,Output> privateBoards) {}
    private Output output(ServerLevel l,List<VoxelPlant.Part> gates,@Nullable ResourceHandler<ItemResource> spool,int slot){
        var ports=handlers(l,gates,true);
        var circuit=ItemResource.of(ContentRegistry.CONTROL_CIRCUIT.get());
        if(spool!=null&&spool.getAmountAsLong(slot)>0){
            try(var tx=Transaction.openRoot()){
                if(change(ports,circuit,1,true,tx)&&spool.extract(slot,circuit,1,tx)==1)tx.commit();
            }
        }
        boolean outlet;
        // A belt holds one board at a time. Its own real output tray may hold
        // the pair only when the lane's real destination can accept a piece.
        try(var trial=Transaction.openRoot()){outlet=change(ports,circuit,1,true,trial);}
        return new Output(ports,outlet?spool:null,slot);
    }
    private Supply supply(ServerLevel l){
        var exits=new java.util.LinkedHashMap<BlockPos,Output>();
        for(var binding:localBoards.entrySet()){
            var gate=binding.getValue();
            var buffer=TransportBlockEntity.present(l,gate.pos()) instanceof EtchBoardSpool tray?tray:null;
            exits.put(binding.getKey(),output(l,List.of(gate),buffer,0));
        }
        return new Supply(handlers(l,feed,false),handlers(l,finished,true),handlers(l,tailings,true),
                output(l,boards,staging,6),java.util.Map.copyOf(exits));
    }

    /// Check one complete batch using the parent's provisional reservations.
    /// A cancellation cannot leave a partial 9-grain stack missing.
    private boolean reserve(ServerLevel l,Supply stock,Transaction root,Station station){
        boolean press=station.press;
        boolean wired=(press?tracks.intoPress():tracks.fromBath()).containsKey(station.bench);
        var cell=tracks.local(l,station);
        if(wired&&cell==null)return false;
        if(press){
            List<ResourceHandler<ItemResource>> crystalFeed=wired?List.of(cell):stock.inputs;
            try(var tx=Transaction.open(root)){
                if(!change(crystalFeed,ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get()),1,false,tx)
                        ||!change(stock.inputs,ItemResource.of(ContentRegistry.SILICA_PLATE.get()),1,false,tx)
                        ||!change(stock.inputs,ItemResource.of(ContentRegistry.COPPER_STRIP.get()),2,false,tx))return false;
                var circuit=ItemResource.of(ContentRegistry.CONTROL_CIRCUIT.get());
                var route=stock.privateBoards.getOrDefault(station.bench,stock.sharedBoards);
                boolean delivered;
                try(var direct=Transaction.open(tx)){
                    delivered=change(route.ports,circuit,2,true,direct);
                    if(delivered)direct.commit();
                }
                if(!delivered&&(route.spool==null||route.spool.insert(route.spoolSlot,circuit,2,tx)!=2))return false;
                tx.commit();
                return true;
            }
        }
        var copper=ItemResource.of(Items.COPPER_NUGGET);
        var alloy=ItemResource.of(Items.COPPER_INGOT);
        var violet=ItemResource.of(Items.AMETHYST_SHARD);
        var chip=ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get());
        List<ResourceHandler<ItemResource>> crystalOut=wired?List.of(cell):stock.chips;
        for(int i=0;i<2;i++){
            try(var tx=Transaction.open(root)){
                if(!change(stock.inputs,i==0?copper:alloy,i==0?9:1,false,tx))continue;
                if(!change(stock.inputs,violet,1,false,tx)||!change(crystalOut,chip,1,true,tx)
                        ||!change(stock.scraps,copper,1,true,tx))return false;
                tx.commit();
                return true;
            }
        }
        return false;
    }

    private boolean exchange(ServerLevel l,VoxelPlant.Snapshot shape,Supply stock,Station station){
        int cost=station.waterMb();
        if(water<cost||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        try(var tx=Transaction.openRoot()){
            if(!reserve(l,stock,tx,station)||isRemoved()||VoxelPlant.read(l,worldPosition)!=shape)return false;
            if(cost>0){
                ledger.updateSnapshots(tx);water-=cost;
                EtchSettlingTank.collect(l,shape,station.bench(),tx);
            }
            tx.commit();
        }
        if(station.press)PlantMilestone.CIRCUIT.earn(l);else FrontierOrders.etchedCrystal(l);
        return true;
    }
    private boolean exportCrystals(ServerLevel l){
        boolean moved=false;
        for(var gate:externalCrystal){
            var from=tracks.exportAt(l,gate.pos());
            if(from==null||from.getAmountAsLong(0)==0)continue;
            var crystal=from.getResource(0);
            var targets=handlers(l,List.of(gate),true);
            try(var tx=Transaction.openRoot()){
                if(change(targets,crystal,1,true,tx)&&from.extract(0,crystal,1,tx)==1){tx.commit();moved=true;}
            }
        }
        return moved;
    }
    int cycle(ServerLevel l,VoxelPlant.Snapshot shape){
        refresh(shape);
        if(SignalLanes.held(l,worldPosition)||bound.isEmpty()||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE){
            markWater(l);return 35;
        }
        boolean materialInMotion=exportCrystals(l);
        materialInMotion|=tracks.advance(l);
        int checked=Math.min(bound.size(),8);
        var enrolling=new ArrayList<Station>(checked);
        var stock=supply(l);
        // Two on the same supply bins must never bill against the same last
        // amethyst shard or the last open output slot.
        try(var quotes=Transaction.openRoot()){
            int remainingWater=water;
            for(int i=0;i<checked;i++){
                var station=bound.get((cursor+i)%bound.size());
                var terminal=station.terminal();
                var state=PowerCableBlock.loaded(l,terminal);
                if(state==null||!(state.getBlock() instanceof Electrode))continue;
                var canWork=!SignalLanes.held(l,terminal)&&remainingWater>=station.waterMb()
                        &&GridWork.available(l,terminal,state,station.joules(),Electrical.workshopTicks(false));
                if(canWork&&reserve(l,stock,quotes,station)){
                    enrolling.add(station);remainingWater-=station.waterMb();
                }else Electrode.show(l,terminal,0);
            }
        }
        for(var current:enrolling){
            var terminal=current.terminal();
            var s=PowerCableBlock.loaded(l,terminal);
            if(s==null||!(s.getBlock() instanceof Electrode)||VoxelPlant.read(l,worldPosition)!=shape)continue;
            int energy=current.joules();
            var work=GridWork.advance(l,terminal,s,energy,Electrical.workshopTicks(false));
            if(work==GridWork.READY&&exchange(l,shape,stock,current)){
                GridWork.spend(l,terminal,s,energy);
                Electrode.show(l,terminal,4);
            }else{
                int paid=EnergyBuffer.storedJ(l,terminal,s);
                Electrode.show(l,terminal,Math.clamp(paid*4/energy,0,3));
            }
        }
        cursor=(cursor+checked)%bound.size();markWater(l);
        return enrolling.isEmpty()&&!materialInMotion?30:PowerWindow.TICKS;
    }
    Component status(VoxelPlant.Snapshot s){
        refresh(s);
        int dry=(int)bound.stream().filter(Station::press).count();
        if(dry>0){
            var status=Component.translatable(STATUS+"combined",bound.size()-dry,dry,
                    EngineeringUnits.volume(water),EngineeringUnits.volume(capacity()),staging.amounts[6]);
            if(!tracks.fromBath().isEmpty())status.append(" · ").append(Component.translatable(STATUS+"linked",tracks.fromBath().size()));
            return status;
        }
        if(Arrays.stream(staging.amounts).anyMatch(n->n>0))return Component.translatable(STATUS+"stock_buffer",
                bound.size(),EngineeringUnits.volume(water),EngineeringUnits.volume(capacity()),
                staging.amounts[0],staging.amounts[1],staging.amounts[2]);
        return Component.translatable(STATUS+"stock",bound.size(),EngineeringUnits.volume(water),EngineeringUnits.volume(capacity()));
    }
    public static @Nullable WaterPlug intake(ServerLevel l,BlockPos p,@Nullable Direction face){
        var s=PowerCableBlock.loaded(l,p);
        if(s==null||!(s.getBlock() instanceof Port port)||!port.role().equals(WATER)
                ||face!=null&&!port.acceptsWater(s,face))return null;
        return new WaterPlug(l,p.immutable(),face);
    }
    record WaterPlug(ServerLevel level,BlockPos pos,@Nullable Direction face) implements ResourceHandler<FluidResource>{
        @Nullable EtchingGallery tank(int slot){
            var state=PowerCableBlock.loaded(level,pos);
            if(slot!=0||state==null||!(state.getBlock() instanceof Port port)||!port.role().equals(WATER)
                    ||face!=null&&!port.acceptsWater(state,face)||SignalLanes.held(level,pos))return null;
            var shape=VoxelPlant.read(level,pos);var part=shape.parts().get(pos);
            if(!shape.formed()||part==null||!EtchingPart.reaches(part)
                    ||!(TransportBlockEntity.present(level,shape.core()) instanceof EtchingGallery body))return null;
            body.refresh(shape);return body;
        }
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return getAmountAsLong(slot)==0?FluidResource.EMPTY:RINSE;}
        @Override public long getAmountAsLong(int slot){var b=tank(slot);return b==null?0:b.water;}
        @Override public long getCapacityAsLong(int slot,FluidResource fluid){
            var b=tank(slot);return b==null||!RINSE.equals(fluid)?0:Math.max(b.capacity(),b.water);
        }
        @Override public boolean isValid(int slot,FluidResource fluid){return tank(slot)!=null&&RINSE.equals(fluid);}
        @Override public int insert(int slot,FluidResource f,int count,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,count);
            var b=tank(slot);if(b==null||!RINSE.equals(f))return 0;
            int got=Math.min(count,Math.max(0,b.capacity()-b.water));
            if(got>0){b.ledger.updateSnapshots(tx);b.water+=got;}
            return got;
        }
        @Override public int extract(int slot,FluidResource f,int count,TransactionContext tx){return 0;}
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);water=Math.clamp(i.getIntOr("rinse_mb",0),0,VoxelPlant.PART_LIMIT*BATH_MB);staging.restore(i);last=null;
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("rinse_mb",water);staging.persist(o);}
}
