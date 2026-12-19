package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.simulation.IndexCarousel.*;
import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

public final class IndexCarrier extends BlockEntity {
    private final IndexCarousel deck=new IndexCarousel();
    private Direction feed=Direction.NORTH;
    private boolean reversed,formed,running;
    private IndexFrame cached;
    private long checked=Long.MIN_VALUE;
    private boolean registered;
    void topologyChanged(){cached=null;}
    private IndexFrame structure(ServerLevel l,boolean beforeHandoff){
        long t=l.getGameTime();
        if(!registered){IndexFrameWatch.track(l,worldPosition);registered=true;}
        if(cached==null || t-checked>=20 || beforeHandoff && t!=checked){
            cached=IndexFrame.inspect(l,worldPosition);checked=t;
        }
        return cached;
    }
    @Override public void setRemoved(){
        if(registered&&level instanceof ServerLevel l)IndexFrameWatch.forget(l,worldPosition);
        registered=false;cached=null;super.setRemoved();
    }
    // A render sample represents one *completed* servo step, not time spent
    // waiting since the first step. Redstone or missing structure may hold it.
    private long sampledSweep=Long.MIN_VALUE;
    private int sweepStep;
    private int sync=-1,oldPlaten;
    private String fault="nests";
    private Status phase=Status.IDLE;
    public IndexCarrier(BlockPos p,BlockState s){super(ASSEMBLY_INDEX_CARRIER.get(),p,s);}
    public int nest(int i){return deck.pieces[i];}
    public int angle(){return deck.offset;}
    public int job(){return deck.recipe;}
    public int ram(){return deck.work[deck.at(2)];}
    public int previousRam(){return oldPlaten;}
    public int stationWork(int station){return deck.work[deck.at(station)];}
    // Interpolate two real paid samples, never project beyond the acknowledged
    // joules. An offset change moves a new pallet into the station, so snap to it.
    private final int[] lastWork=new int[4];
    private long sampledWork=Long.MIN_VALUE;
    private boolean observedWork;
    public float visualWork(int station,long tick,float partial){
        float t=sampledWork==Long.MIN_VALUE?1:Math.clamp(tick-sampledWork+partial,0,1);
        return lastWork[station]+(stationWork(station)-lastWork[station])*t;
    }
    public boolean reverse(){return reversed;}
    public boolean formed(){return formed;}
    public Direction main(){return feed;}
    public float turnPose(long tick,float partial){
        float blend=sweepStep==0?1:Math.clamp((float)(tick-sampledSweep)+partial,0,1);
        return visualTurns(deck.offset,deck.turn,sweepStep,blend);
    }
    public boolean turning(){return deck.turn>0;}
    boolean select(ServerLevel l,int r){if(!deck.select(r))return false;publish(l);setChanged();return true;}
    Component describe(){
        if("sweep".equals(fault)&&cached!=null&&cached.issueAt()!=null)
            return Component.translatable("status.veilmatics.assembly_indexer.sweep_at",cached.issueAt().toShortString());
        return Component.translatable("status.veilmatics.assembly_indexer."+
        (fault.isEmpty()?phase.name().toLowerCase(Locale.ROOT):fault));}
    void inspect(net.minecraft.server.level.ServerPlayer player){
        if(cached!=null && cached.issueAt()!=null)WorkshopClearanceMark.show(player,cached.issueAt());
        player.sendOverlayMessage(describe());
    }
    static Item stock(int job,boolean insert){return job==CELLS?(insert?ETCHED_CRYSTAL.get():STEEL_PLATE.get()):(insert?IRON_PLATE.get():Items.COPPER_INGOT);}
    static Item product(int job){return job==CELLS?MOON_CELL.get():POWER_CABLE_ITEM.get();}
    static int yield(int job){return job==CELLS?2:8;}
    private void publish(ServerLevel l){
        l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }
    private static Container storage(ServerLevel l,BlockPos p){
        var box=FreightBay.find(l,p);if(box!=null)return box;
        var be=TransportBlockEntity.present(l,p);
        if(be instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity b && b.isLocked())return null;
        return TransportBlockEntity.storage(l,be);
    }
    private static boolean canDischarge(ServerLevel l,BlockPos fork,ItemStack requested){
        var store=storage(l,fork);return store!=null && FreightBay.landing(store,requested)>=0;
    }
    private static boolean discharge(ServerLevel l,BlockPos fork,int recipe){
        var box=storage(l,fork);if(box==null)return false;
        var item=new ItemStack(product(recipe),IndexCarrier.yield(recipe));
        int i=FreightBay.landing(box,item);if(i<0)return false;
        item.grow(box.getItem(i).getCount());box.setItem(i,item);box.setChanged();return true;
    }
    int advance(ServerLevel l){
        if(running)return 1;
        running=true;
        try{
            // Only this small, bounded physical frame. No network graph / factory
            // sweep and no timers attached to individual nests or rail joints.
            var f=structure(l,false);
            fault=f.fault();
            if(f.ok() && (!deck.empty() || deck.turn>0) && (feed!=f.main()||reversed!=f.reverse()))
                fault="restore";
            boolean free=fault.isEmpty();
            // Keep a formed table and the exact loaded pallet pose when an
            // obstruction is introduced mid-cycle; no motor pulse is issued.
            formed=free || "sweep".equals(fault) && (formed || !deck.empty() || deck.turn>0);
            if(free){
                feed=f.main();reversed=f.reverse();
                if(!l.hasNeighborSignal(worldPosition)){
                    var io=new IndexCarousel.IO(){
                        public boolean feed(int recipe,boolean side){
                            var p=side?f.insert():f.primary();
                            if(l.hasNeighborSignal(p.above()))return false;
                            var box=storage(l,p);if(box==null)return false;
                            var draft=new ElectricWorkshopBlock.Batch(l);
                            if(!draft.reserve(box,stock(recipe,side),side?-1:-2))return false;
                            // A command or automation may have changed a remote
                            // rail without raising a player-placement notification.
                            if(!f.equals(structure(l,true)))return false;
                            draft.release();return true;
                        }
                        public boolean acceptsOutput(int recipe){
                            var offer=new ItemStack(product(recipe),IndexCarrier.yield(recipe));
                            return canDischarge(l,f.fork(),offer)||(f.secondFork()!=null && canDischarge(l,f.secondFork(),offer));
                        }
                        public boolean deliver(int recipe){
                            if(!f.equals(structure(l,true)))return false;
                            if(!discharge(l,f.fork(),recipe) && (f.secondFork()==null || !discharge(l,f.secondFork(),recipe)))return false;
                            if(recipe==CELLS)FrontierOrders.assembledCells(l);
                            return true;
                        }
                        public int power(int want){
                            return PowerCableBlock.transfer(l,worldPosition,null,want,4*(STAGE_J/DWELL_TICKS),true);
                        }
                    };
                    int before=deck.turn;oldPlaten=ram();phase=deck.step(io);
                    if(before>0 && deck.turn==before-1){
                        sweepStep=TURN_TICKS-deck.turn;sampledSweep=l.getGameTime();
                    }else if(before==0 && deck.turn>0)sweepStep=0;
                    if(phase==Status.TURN||phase==Status.WORK||!deck.empty())setChanged();
                }else fault="signal";
            }
            int key=Objects.hash(formed,fault,phase,feed,reversed,deck.recipe,deck.offset,deck.turn,Arrays.hashCode(deck.pieces),stationWork(0),stationWork(1),ram(),stationWork(3));
            if(key!=sync){sync=key;publish(l);}
            return free && (phase==Status.TURN || phase==Status.WORK || !deck.empty())?1:5;
        } finally {running=false;}
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(level instanceof ServerLevel l){
            for(int n=0;n<4;n++){
                int p=deck.pieces[n];deck.pieces[n]=EMPTY;
                if(p==PLATES||p==INSERT)Block.popResource(l,pos,new ItemStack(stock(deck.recipe,false),2));
                if(p==INSERT)Block.popResource(l,pos,new ItemStack(stock(deck.recipe,true)));
                if(p==PRODUCT)Block.popResource(l,pos,new ItemStack(product(deck.recipe),IndexCarrier.yield(deck.recipe)));
            }
        }
        super.preRemoveSideEffects(pos,s);
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putBoolean("formed",formed);o.putInt("job",deck.recipe);o.putInt("offset",deck.offset);o.putInt("index",deck.turn);
        o.putInt("feed",feed.get3DDataValue());o.putBoolean("mirror",reversed);
        for(int i=0;i<4;i++){o.putInt("nest"+i,deck.pieces[i]);o.putInt("joules"+i,deck.work[i]);}
    }
    @Override protected void loadAdditional(ValueInput v){
        int oldOffset=deck.offset;
        for(int i=0;i<4;i++)lastWork[i]=stationWork(i);
        super.loadAdditional(v);deck.recipe=Math.clamp(v.getIntOr("job",0),0,2);deck.offset=v.getIntOr("offset",0)&3;
        deck.turn=Math.clamp(v.getIntOr("index",0),0,TURN_TICKS);feed=Direction.from3DDataValue(v.getIntOr("feed",2));
        if(!feed.getAxis().isHorizontal())feed=Direction.NORTH;
        reversed=v.getBooleanOr("mirror",false);formed=v.getBooleanOr("formed",false);
        sweepStep=Math.clamp(v.getIntOr("sweepStep",0),0,TURN_TICKS);sampledSweep=v.getLongOr("sweepAt",Long.MIN_VALUE);oldPlaten=v.getIntOr("oldRam",0);
        for(int i=0;i<4;i++){deck.pieces[i]=Math.clamp(v.getIntOr("nest"+i,0),0,EJECTED);deck.work[i]=Math.clamp(v.getIntOr("joules"+i,0),0,STAGE_J);}
        if(level!=null&&level.isClientSide()){
            sampledWork=observedWork && oldOffset==deck.offset ? level.getGameTime() : Long.MIN_VALUE;
            observedWork=true;
        }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var t=new CompoundTag();t.putInt("job",deck.recipe);t.putInt("offset",deck.offset);t.putInt("index",deck.turn);
        t.putInt("feed",feed.get3DDataValue());t.putBoolean("mirror",reversed);t.putBoolean("formed",formed);
        t.putInt("sweepStep",sweepStep);t.putLong("sweepAt",sampledSweep);t.putInt("oldRam",oldPlaten);
        for(int i=0;i<4;i++){t.putInt("nest"+i,deck.pieces[i]);t.putInt("joules"+i,deck.work[i]);}return t;
    }
}
