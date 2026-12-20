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
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.phys.Vec3;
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
    private EtchRinseCircuit rinse=EtchRinseCircuit.EMPTY;
    private final EtchBasinInventory bathsLedger=new EtchBasinInventory(this::rinseChanged);
    private final EtchRinseFlow rinseFlow=new EtchRinseFlow(this::setChanged);
    private int shownWater=-1,shownRevision=-1;
    private int[] shownPools=new int[0], exactPools=new int[0];
    private long waterVersion,bakedWaterVersion=-1;
    private boolean auditRinseShape;
    private VoxelPlant.@Nullable Snapshot last;
    private List<VoxelPlant.Part> baths=List.of(),feed=List.of(),finished=List.of(),tailings=List.of(),boards=List.of(),externalCrystal=List.of();
    private List<Station> bound=List.of();
    private EtchTrackPlan tracks=EtchTrackPlan.NONE;
    private final EtchGantryWork gantry=new EtchGantryWork();
    private EtchGantryPlan guided;
    private @Nullable BlockPos unreachableDry;
    private int[] vesselGeometry=new int[0],guideGeometry=new int[0];
    private int viewRevision;
    private long topologyUntil;
    private MachineView remote=MachineView.EMPTY;
    public record Clamp(BlockPos bath,int phase,int item,Vec3 from,Vec3 to,long until,int duration){}
    public record MachineView(int revision,int waterMb,int[] vessel,int[] guide,int[] poolWater,List<Clamp> clamps){
        static final MachineView EMPTY=new MachineView(0,0,new int[0],new int[0],new int[0],List.of());
        public MachineView { vessel=vessel.clone();guide=guide.clone();poolWater=poolWater.clone();clamps=List.copyOf(clamps); }
        @Override public int[] vessel(){return vessel.clone();}
        @Override public int[] guide(){return guide.clone();}
        @Override public int[] poolWater(){return poolWater.clone();}
    }
    public MachineView machineView(){return remote;}
    private java.util.Map<BlockPos,VoxelPlant.Part> localBoards=java.util.Map.of();
    private final SnapshotJournal<Integer> ledger=new SnapshotJournal<>(){
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer old){water=old;}
        @Override protected void onRootCommit(Integer old){
            if(old!=water){setChanged();broadcast();}
        }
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
        void sip(ResourceHandler<ItemResource> belt,boolean guidedWet){
            var item=belt.getResource(0);
            if(item.isEmpty())return;
            for(int i=0;i<size()-1;i++){
                if(guidedWet&&i<=2||!isValid(i,item)||amounts[i]>=limit(i))continue;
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
        if(getLevel() instanceof ServerLevel l){staging.spill(l,p);gantry.drop(l,p);}
        super.preRemoveSideEffects(p,s);
    }
    public int water(){return water+bathsLedger.total();}
    int basinWater(BlockPos part){return routed()?bathsLedger.amount(rinse.cell(part)):water;}
    int serviceWater(){return bathsLedger.inService();}
    private boolean routed(){return rinse.metered()||bathsLedger.total()>0;}
    private void rinseChanged(){waterVersion++;setChanged();}
    private int[] shownAmounts(){
        if(bakedWaterVersion!=waterVersion){
            bakedWaterVersion=waterVersion;exactPools=routed()?bathsLedger.visible():new int[0];
        }
        return exactPools;
    }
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
            if(stage.press()&&level instanceof ServerLevel live&&TransportBlockEntity.present(live,stage.bench()) instanceof EtchDryBed bed)
                bed.fit(faceTo(stage.bench(),stage.terminal()));
            var gate=adjacentBoardGate(s,stage);
            if(gate!=null&&usedGates.add(gate.pos()))privateGates.put(stage.bench,gate);
        }
        localBoards=java.util.Map.copyOf(privateGates);
        boards=exposed(s,CIRCUIT).stream().filter(gate->!usedGates.contains(gate.pos())).toList();
        var layout=routes(s,fitted);
        tracks=layout.transfer();
        unreachableDry=null;
        if(fitted.stream().anyMatch(stage->!stage.press()) && fitted.stream().anyMatch(Station::press)){
            unreachableDry=fitted.stream().filter(Station::press).map(Station::bench)
                    .filter(bench->!tracks.intoPress().containsKey(bench)).findFirst().orElse(null);
        }
        externalCrystal=layout.export();
        finished=layout.finished();
        bound=layout.stations();
        if(!bound.isEmpty())cursor%=bound.size();
        guided=s.formed()?EtchGantryPlan.read(s,bound,tracks,feed,finished):null;
        vesselGeometry=s.formed()?EtchBathLayout.capture(s):new int[0];
        if(s.formed()){
            rinse=EtchRinseCircuit.read(s,EtchBathLayout.read(vesselGeometry));
            bathsLedger.fit(rinse.vessels());
            auditRinseShape=true;waterVersion++;
        }
        rinseFlow.clear();
        guideGeometry=guided==null?new int[0]:EtchGantryPlan.relativeCells(worldPosition,guided.connected());
        last=s;
        viewRevision++;
        if(level!=null)topologyUntil=level.getGameTime()+3;
        broadcast();
    }
    private record InstalledRouting(EtchTrackPlan transfer,List<Station> stations,
                                    List<VoxelPlant.Part> finished,List<VoxelPlant.Part> export){}
    private static InstalledRouting routes(VoxelPlant.Snapshot s,List<Station> fitted){
        var hasBoardGate=Head.fitted(s,STOCK,CIRCUIT);
        var transfer=EtchTrackPlan.read(s,hasBoardGate?fitted:fitted.stream().filter(station->!station.press()).toList());
        var gates=exposed(s,CRYSTAL);
        var exports=gates.stream().filter(gate->transfer.exports().containsKey(gate.pos())).toList();
        var finished=gates.stream().filter(gate->!transfer.exports().containsKey(gate.pos())).toList();
        var wetSupply=Head.fitted(s,STOCK,WATER,GRAINS);
        var accepted=fitted.stream().filter(station->station.press?hasBoardGate:wetSupply
                &&(transfer.fromBath().containsKey(station.bench)||!finished.isEmpty())).toList();
        return new InstalledRouting(transfer,accepted,finished,exports);
    }
    static EtchGantryPlan formationGuide(VoxelPlant.Snapshot s){
        var layout=routes(s,stations(s));
        return EtchGantryPlan.read(s,layout.stations(),layout.transfer(),exposed(s,STOCK),layout.finished());
    }
    int capacity(){return baths.size()*BATH_MB;}
    private void markWater(ServerLevel l){
        int[] exact=shownAmounts();boolean routed=routed();
        int total=water();
        if(shownRevision==viewRevision&&shownWater==total&&Arrays.equals(exact,shownPools))return;
        shownRevision=viewRevision;shownWater=total;shownPools=exact;
        int left=water;var layout=rinse.vessels();
        for(var part:baths){
            int band;
            if(routed){
                var height=layout.levelAt(worldPosition,part.pos(),exact);
                band=height==null?0:Math.clamp(Math.ceilDiv(height.volumeMb()*4,height.capacityMb()),0,4);
            }else{
                band=Math.clamp(Math.ceilDiv(Math.max(left,0),BATH_MB/4),0,4);
                left-=BATH_MB;
            }
            Bath.show(l,part.pos(),band);
        }
        broadcast();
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
                if(receiving)got.add(belt);else staging.sip(belt,guided!=null&&guided.hasRails());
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

    private boolean loadPlaten(ServerLevel l,Supply stock,Station station,EtchDryBed bed,Transaction tx){
        var feed=tracks.intoPress().get(station.bench());
        var slot=feed==null?null:tracks.local(l,station);
        if(feed!=null&&slot==null)return false;
        List<ResourceHandler<ItemResource>> incoming=feed==null?stock.inputs:List.of(slot);
        Direction drive=faceTo(station.bench(),station.terminal());
        Direction entry=slot==null?drive.getOpposite():faceTo(station.bench(),slot.getBlockPos());
        return change(incoming,ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get()),1,false,tx)
                &&change(stock.inputs,ItemResource.of(ContentRegistry.SILICA_PLATE.get()),1,false,tx)
                &&change(stock.inputs,ItemResource.of(ContentRegistry.COPPER_STRIP.get()),2,false,tx)
                &&bed.install(drive,entry,slot!=null,l.getGameTime(),tx);
    }
    private static Direction faceTo(BlockPos from,BlockPos to){
        for(var face:Direction.values())if(from.relative(face).equals(to))return face;
        throw new IllegalArgumentException("Etch tooling must have a shared face");
    }

    /// Check one complete batch using the parent's provisional reservations.
    /// A cancellation cannot leave a partial 9-grain stack missing.
    private boolean reserve(ServerLevel l,Supply stock,Transaction root,Station station){
        boolean press=station.press;
        boolean wired=(press?tracks.intoPress():tracks.fromBath()).containsKey(station.bench);
        var cell=tracks.local(l,station);
        if(!press&&wired&&cell==null)return false;
        if(press){
            if(!(TransportBlockEntity.present(l,station.bench()) instanceof EtchDryBed bed))return false;
            try(var tx=Transaction.open(root)){
                if(!bed.loaded()&&!loadPlaten(l,stock,station,bed,tx))return false;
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
        if(basinWater(station.bench())<cost||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        try(var tx=Transaction.openRoot()){
            if(!reserve(l,stock,tx,station)||isRemoved()||VoxelPlant.read(l,worldPosition)!=shape)return false;
            if(station.press()&&(!(TransportBlockEntity.present(l,station.bench()) instanceof EtchDryBed bed)||!bed.release(tx)))return false;
            if(cost>0&&!payRinse(l,shape,station.bench(),cost,tx))return false;
            tx.commit();
        }
        if(station.press)PlantMilestone.CIRCUIT.earn(l);else FrontierOrders.etchedCrystal(l);
        return true;
    }
    enum WetInput{
        COPPER(ItemResource.of(Items.COPPER_NUGGET)), INGOT(ItemResource.of(Items.COPPER_INGOT)),
        SHARD(ItemResource.of(Items.AMETHYST_SHARD));
        final ItemResource item;
        WetInput(ItemResource item){this.item=item;}
    }
    private @Nullable ResourceHandler<ItemResource> guideIntake(ServerLevel l,VoxelPlant.Snapshot shape,EtchGantryPlan.Route route){
        var port=shape.parts().get(route.intake());
        if(port==null||!port.role().equals(STOCK)||!reaches(port)||SignalLanes.held(l,port.pos()))return null;
        var face=port.state().getValue(Port.FACING);var other=port.pos().relative(face);
        if(!PowerCableBlock.activePosition(l,other))return null;
        var h=l.getCapability(Capabilities.Item.BLOCK,other,face.getOpposite());
        return h!=null?h:BeltPortTransfer.at(l,other,face.getOpposite(),false);
    }
    boolean hasGuideInput(ServerLevel l,VoxelPlant.Snapshot shape,EtchGantryPlan.Route route){
        var h=guideIntake(l,shape,route);
        if(h!=null)for(int i=0;i<h.size();i++){
            var a=h.getResource(i);
            if(!a.isEmpty()&&(a.equals(WetInput.COPPER.item)||a.equals(WetInput.INGOT.item)||a.equals(WetInput.SHARD.item)))return true;
        }
        return false;
    }
    boolean takeGuideInput(ServerLevel l,VoxelPlant.Snapshot shape,EtchGantryPlan.Route route,WetInput item,int amount){
        var h=guideIntake(l,shape,route);
        if(h==null)return false;
        try(var tx=Transaction.openRoot()){
            if(!change(List.of(h),item.item,amount,false,tx)||isRemoved()||VoxelPlant.read(l,worldPosition)!=shape)return false;
            tx.commit();return true;
        }
    }
    boolean canWetStroke(BlockPos bath){return basinWater(bath)>=ProcessWater.ELECTROLYSIS_MB;}
    boolean completeWetStroke(ServerLevel l,VoxelPlant.Snapshot shape,BlockPos bath){
        if(!canWetStroke(bath)||isRemoved()||VoxelPlant.read(l,worldPosition)!=shape)return false;
        try(var tx=Transaction.openRoot()){
            if(!payRinse(l,shape,bath,ProcessWater.ELECTROLYSIS_MB,tx))return false;
            tx.commit();
        }
        FrontierOrders.etchedCrystal(l);
        return true;
    }
    private boolean payRinse(ServerLevel l,VoxelPlant.Snapshot shape,BlockPos bath,int cost,TransactionContext tx){
        if(routed()){
            if(!bathsLedger.draw(rinse.cell(bath),cost,tx))return false;
        }else{
            if(water<cost)return false;
            ledger.updateSnapshots(tx);water-=cost;
        }
        for(var end:rinse.returns(bath)){
            int n=EtchSettlingTank.connectedTrap(l,shape,end.position(),tx);
            if(n>0){
                rinseFlow.receipt(true,n,rinse.returnTrace(bath,end.position()),l.getGameTime(),tx);
                return true; // one paid stroke has exactly one actual capture budget
            }
        }
        EtchSettlingTank.collect(l,shape,bath,tx);
        return true;
    }
    boolean unloadGantry(ServerLevel l,VoxelPlant.Snapshot shape,Station station,EtchGantryPlan.Route route){
        var actual=shape.parts().get(route.output());
        if(actual==null)return false;
        List<ResourceHandler<ItemResource>> crystalOut;
        EtchLinkStore overhead=null;
        if(tracks.fromBath().containsKey(station.bench())){
            var wired=tracks.local(l,station);
            if(wired==null||!wired.getBlockPos().equals(route.output()))return false;
            crystalOut=List.of(wired);overhead=wired;
        }else crystalOut=handlers(l,List.of(actual),true);
        var waste=handlers(l,tailings,true);
        try(var tx=Transaction.openRoot()){
            if(!change(crystalOut,ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get()),1,true,tx)
                    ||!change(waste,ItemResource.of(Items.COPPER_NUGGET),1,true,tx)
                    ||isRemoved()||VoxelPlant.read(l,worldPosition)!=shape)return false;
            if(overhead!=null)overhead.fromHoist(tx);
            tx.commit();return true;
        }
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
        if(routed()&&shape.formed()){
            if(auditRinseShape){bathsLedger.inspectEdits();auditRinseShape=false;}
            if(water>0){water-=bathsLedger.shelter(water);setChanged();}
        }
        if(SignalLanes.held(l,worldPosition)||bound.isEmpty()||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE){
            markWater(l);return 35;
        }
        boolean materialInMotion=exportCrystals(l);
        materialInMotion|=tracks.advance(l);
        if(guided!=null&&guided.hasRails()&&gantry.tick(l,shape,guided,bound,this)){
            setChanged();broadcast();materialInMotion=true;
        }
        int checked=Math.min(bound.size(),8);
        var enrolling=new ArrayList<Station>(checked);
        var stock=supply(l);
        // Two on the same supply bins must never bill against the same last
        // amethyst shard or the last open output slot.
        try(var quotes=Transaction.openRoot()){
            int remainingWater=water;
            int[] budgets=shownAmounts().clone();
            for(int i=0;i<checked;i++){
                var station=bound.get((cursor+i)%bound.size());
                if(!station.press()&&guided!=null&&guided.hasRails())continue;
                var terminal=station.terminal();
                var state=PowerCableBlock.loaded(l,terminal);
                if(state==null||!(state.getBlock() instanceof Electrode))continue;
                var pool=rinse.vessels().basins().index().get(rinse.cell(station.bench()));
                int stockWater=!routed()?remainingWater:pool==null?0:budgets[pool.index()];
                var canWork=!SignalLanes.held(l,terminal)&&stockWater>=station.waterMb()
                        &&GridWork.available(l,terminal,state,station.joules(),Electrical.workshopTicks(false));
                if(canWork&&reserve(l,stock,quotes,station)){
                    enrolling.add(station);
                    if(routed()&&pool!=null)budgets[pool.index()]-=station.waterMb();
                    else if(!routed())remainingWater-=station.waterMb();
                }else Electrode.show(l,terminal,0);
            }
        }
        for(var current:enrolling){
            var terminal=current.terminal();
            var s=PowerCableBlock.loaded(l,terminal);
            if(s==null||!(s.getBlock() instanceof Electrode)||VoxelPlant.read(l,worldPosition)!=shape)continue;
            int energy=current.joules();
            EtchDryBed bed=null;
            if(current.press()){
                if(!(TransportBlockEntity.present(l,current.bench()) instanceof EtchDryBed fitted))continue;
                bed=fitted;
                if(!bed.loaded())try(var intake=Transaction.openRoot()){
                    if(!loadPlaten(l,stock,current,bed,intake))continue;
                    intake.commit();
                }
            }
            var work=GridWork.advance(l,terminal,s,energy,Electrical.workshopTicks(false));
            if(bed!=null)bed.meter(EnergyBuffer.storedJ(l,terminal,s),l.getGameTime());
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
    void shapeUpdated(VoxelPlant.Snapshot s){refresh(s);}
    boolean recoverClamp(ServerLevel l,BlockPos rail){
        var halt=SignalLanes.held(l,worldPosition)||!VoxelPlant.read(l,worldPosition).formed();
        if(!gantry.recoverAt(l,rail,halt))return false;
        setChanged();broadcast();return true;
    }
    Component status(VoxelPlant.Snapshot s){
        refresh(s);
        if(serviceWater()>0&&level instanceof ServerLevel live&&SignalLanes.held(live,worldPosition))
            return Component.translatable(STATUS+"service_rinse_held",EngineeringUnits.volume(serviceWater()));
        if(guided!=null&&guided.hasRails()){
            var summary=Component.translatable(STATUS+"guided",guided.routes().size(),EngineeringUnits.volume(water()),EngineeringUnits.volume(capacity()));
            var obstacle=gantry.observedObstacle();
            if(gantry.holdsWorkOnBrokenRoute())
                return summary.append(" · ").append(Component.translatable(STATUS+"held_route")).append(" ").append(Component.translatable(STATUS+"clamp_service_hint"));
            if(guided.routes().isEmpty())
                return summary.append(" · ").append(Component.translatable(STATUS+"rail_connection"));
            if(obstacle.isPresent()){
                var hit=obstacle.get().pos();
                return summary.append(" · ").append(Component.translatable(STATUS+"rail_obstruction",hit.getX(),hit.getY(),hit.getZ()));
            }
            if(unreachableDry!=null){
                var p=unreachableDry;
                return summary.append(" · ").append(Component.translatable(STATUS+"dry_handoff_missing",p.getX(),p.getY(),p.getZ()));
            }
            if(routed()){
                var dry=gantry.dryBath(this);
                if(dry.isPresent()){
                    var at=dry.get();
                    return summary.append(" · ").append(Component.translatable(STATUS+"local_bath_dry",
                            at.getX(),at.getY(),at.getZ(),EngineeringUnits.volume(basinWater(at)),
                            EngineeringUnits.volume(ProcessWater.ELECTROLYSIS_MB)));
                }
            }else if((gantry.awaitsWater()||gantry.loadedClamps()==0)&&water<ProcessWater.ELECTROLYSIS_MB)
                return summary.append(" · ").append(Component.translatable(STATUS+"clamp_wait_water"));
            if(gantry.awaitsOutlet())
                return summary.append(" · ").append(Component.translatable(STATUS+"clamp_wait_outlet"));
            return summary.append(" · ").append(Component.translatable(STATUS+"clamps_busy",gantry.loadedClamps()));
        }
        int dry=(int)bound.stream().filter(Station::press).count();
        if(dry>0){
            var status=Component.translatable(STATUS+"combined",bound.size()-dry,dry,
                    EngineeringUnits.volume(water()),EngineeringUnits.volume(capacity()),staging.amounts[6]);
            if(!tracks.fromBath().isEmpty())status.append(" · ").append(Component.translatable(STATUS+"linked",tracks.fromBath().size()));
            return status;
        }
        if(Arrays.stream(staging.amounts).anyMatch(n->n>0))return Component.translatable(STATUS+"stock_buffer",
                bound.size(),EngineeringUnits.volume(water()),EngineeringUnits.volume(capacity()),
                staging.amounts[0],staging.amounts[1],staging.amounts[2]);
        return Component.translatable(STATUS+"stock",bound.size(),EngineeringUnits.volume(water()),EngineeringUnits.volume(capacity()));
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
        private boolean servicing(EtchingGallery b){
            return b.routed()&&b.serviceWater()>0&&SignalLanes.held(level,b.getBlockPos());
        }
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return getAmountAsLong(slot)==0?FluidResource.EMPTY:RINSE;}
        @Override public long getAmountAsLong(int slot){
            var b=tank(slot);
            return b==null?0:servicing(b)?b.serviceWater():b.routed()?b.rinse.amount(b.bathsLedger,pos):b.water;
        }
        @Override public long getCapacityAsLong(int slot,FluidResource fluid){
            var b=tank(slot);if(b==null||!RINSE.equals(fluid))return 0;
            return servicing(b)?b.serviceWater():b.routed()?b.rinse.capacity(b.bathsLedger,pos):Math.max(b.capacity(),b.water);
        }
        @Override public boolean isValid(int slot,FluidResource fluid){
            var b=tank(slot);return b!=null&&RINSE.equals(fluid)&&
                    (servicing(b)||!b.routed()||b.rinse.capacity(b.bathsLedger,pos)>0);
        }
        @Override public int insert(int slot,FluidResource f,int count,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,count);
            var b=tank(slot);if(b==null||!RINSE.equals(f)||servicing(b))return 0;
            int got=Math.min(count,Math.max(0,b.capacity()-b.water()));
            if(b.routed())return b.rinse.push(b.bathsLedger,pos,got,tx,
                    (n,steps,scope)->b.rinseFlow.receipt(false,n,steps,level.getGameTime(),scope));
            if(got>0){b.ledger.updateSnapshots(tx);b.water+=got;}
            return got;
        }
        @Override public int extract(int slot,FluidResource f,int count,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,count);
            var b=tank(slot);
            return b!=null&&RINSE.equals(f)&&servicing(b)?b.bathsLedger.drainService(count,tx):0;
        }
    }
    private void broadcast(){
        if(level instanceof ServerLevel l&&!isRemoved()){
            var p=getBlockPos();var s=getBlockState();l.sendBlockUpdated(p,s,s,Block.UPDATE_CLIENTS);
        }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        return ClientboundBlockEntityDataPacket.create(this,(be,lookups)->viewTag(level==null||level.getGameTime()<=topologyUntil));
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider lookups){return viewTag(true);}
    private CompoundTag viewTag(boolean alwaysGeometry){
        var tag=new CompoundTag();
        tag.putInt("etch_view_rev",viewRevision);tag.putInt("etch_view_water",water());
        if(routed())tag.putIntArray("etch_view_pools",shownAmounts());
        if(alwaysGeometry){tag.putIntArray("etch_view_bath",vesselGeometry);tag.putIntArray("etch_view_guide",guideGeometry);}
        if(guided!=null){
            var sent=new ListTag();
            for(var c:gantry.view(guided,level==null?0:level.getGameTime())){
                var row=new CompoundTag();row.putLong("bath",c.bath().asLong());row.putInt("phase",c.phase());row.putInt("item",c.item());
                row.putIntArray("from",packed(c.from()));row.putIntArray("to",packed(c.to()));row.putLong("until",c.until());row.putInt("duration",c.duration());
                sent.add(row);
            }
            tag.put("etch_view_clamp",sent);
        }
        return tag;
    }
    private static int[] packed(Vec3 p){return new int[]{(int)Math.round(p.x*64),(int)Math.round(p.y*64),(int)Math.round(p.z*64)};}
    private static Vec3 unpack(int[] p){return p.length==3?new Vec3(p[0]/64.,p[1]/64.,p[2]/64.):Vec3.ZERO;}
    @Override public void handleUpdateTag(ValueInput i){loadView(i);}
    private void loadView(ValueInput i){
        int revision=i.getIntOr("etch_view_rev",0);boolean same=revision==remote.revision();
        int[] bath=i.getIntArray("etch_view_bath").orElseGet(()->same?remote.vessel:new int[0]);
        int[] guides=i.getIntArray("etch_view_guide").orElseGet(()->same?remote.guide:new int[0]);
        if(bath.length>VoxelPlant.PART_LIMIT*8||guides.length>VoxelPlant.PART_LIMIT*4||guides.length%4!=0)return;
        var active=new ArrayList<Clamp>();
        for(var c:i.childrenListOrEmpty("etch_view_clamp")){
            if(active.size()==8)break;
            active.add(new Clamp(BlockPos.of(c.getLongOr("bath",0)),c.getIntOr("phase",0),c.getIntOr("item",0),
                    c.getIntArray("from").map(EtchingGallery::unpack).orElse(Vec3.ZERO),
                    c.getIntArray("to").map(EtchingGallery::unpack).orElse(Vec3.ZERO),
                    c.getLongOr("until",0),Math.clamp(c.getIntOr("duration",10),1,20)));
        }
        int[] pools=i.getIntArray("etch_view_pools").orElseGet(()->new int[0]);
        if(pools.length>VoxelPlant.PART_LIMIT)return;
        remote=new MachineView(revision,i.getIntOr("etch_view_water",0),bath,guides,pools,active);
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);
        if(i.getInt("etch_view_rev").isPresent()){loadView(i);return;}
        water=Math.clamp(i.getIntOr("rinse_mb",0),0,VoxelPlant.PART_LIMIT*BATH_MB);
        staging.restore(i);gantry.load(i);bathsLedger.load(i.getIntArray("scoped_rinse").orElseGet(()->new int[0]));last=null;
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putInt("rinse_mb",water);if(bathsLedger.total()>0)o.putIntArray("scoped_rinse",bathsLedger.save());staging.persist(o);gantry.save(o);
    }
}
