package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;
import org.jspecify.annotations.Nullable;

/// Every open bed keeps its own real water. Moving it between two courses, or
/// into existing pipework, is a single transaction. No whole-line tick is needed.
public final class AqueductCell extends BlockEntity {
    private int water;private boolean first;
    private long lastMove=Long.MIN_VALUE, splashUntil=Long.MIN_VALUE, supportTick=Long.MIN_VALUE;
    private long supportVersion;private boolean support;
    private final Account account=new Account();
    public AqueductCell(BlockPos pos,BlockState s){super(ContentRegistry.AQUEDUCT_CELL.get(),pos,s);}
    int stored(){return water;}
    private boolean fits(ServerLevel l){
        long v=AqueductBlock.revision(l);if(supportTick!=l.getGameTime()||v!=supportVersion){supportVersion=v;supportTick=l.getGameTime();support=AqueductBlock.supported(l,worldPosition);}
        return support;
    }
    static @Nullable AqueductCell at(ServerLevel l,BlockPos p){
        if(!l.isLoaded(p)||!(l.getBlockEntity(p) instanceof AqueductCell a)||a.isRemoved())return null;return a;}
    static @Nullable Mouth terminal(ServerLevel l,BlockPos p,@Nullable Direction side){
        var a=at(l,p);if(a==null||side==Direction.DOWN||!a.fits(l))return null;
        var s=a.getBlockState();var forward=s.getValue(AqueductBlock.FACING);
        boolean out=side==forward||side!=null&&side==AqueductBlock.branch(l,p,forward);
        return new Mouth(l,a,side,out);
    }
    record Mouth(ServerLevel level,AqueductCell owner,@Nullable Direction side,boolean out) implements ResourceHandler<FluidResource>{
        int room(){return AqueductBlock.CAP-owner.water;} int stock(){return owner.water;}
        boolean live(){if(owner.isRemoved())return false;var h=terminal(level,owner.worldPosition,side);return h!=null&&h.out==out;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return slot==0&&owner.water>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        @Override public long getAmountAsLong(int slot){return slot==0?owner.water:0;}
        @Override public long getCapacityAsLong(int slot,FluidResource r){return isValid(slot,r)?AqueductBlock.CAP:0;}
        @Override public boolean isValid(int slot,FluidResource r){return slot==0&&(r.isEmpty()||r.equals(FluidResource.of(Fluids.WATER)));}
        @Override public int insert(int slot,FluidResource r,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(r,n);if(out||!isValid(slot,r)||!live())return 0;return owner.account.credit(Math.min(n,room()),tx);}
        @Override public int extract(int slot,FluidResource r,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!out||!isValid(slot,r)||!live())return 0;
            if(side!=owner.getBlockState().getValue(AqueductBlock.FACING)&&level.hasNeighborSignal(owner.worldPosition.above()))return 0;
            return -owner.account.credit(-Math.min(n,stock()),tx);}
    }
    void flow(ServerLevel l){
        var s=getBlockState();var actual=AqueductBlock.topology(l,worldPosition,s).setValue(AqueductBlock.WATER,Math.ceilDiv(water,250));
        actual=actual.setValue(AqueductBlock.SPILL,actual.getValue(AqueductBlock.DROP)&&splashUntil>l.getGameTime());
        if(splashUntil>l.getGameTime())AqueductBlock.wake(l,worldPosition,(int)(splashUntil-l.getGameTime()));
        if(s!=actual)l.setBlock(worldPosition,actual,Block.UPDATE_CLIENTS);
        if(water==0)return;
        long now=l.getGameTime();if(lastMove!=Long.MIN_VALUE&&now-lastMove<AqueductBlock.STEP){AqueductBlock.wake(l,worldPosition,(int)(AqueductBlock.STEP-(now-lastMove)));return;}
        if(!fits(l)){AqueductBlock.wake(l,worldPosition,40);return;}
        var main=actual.getValue(AqueductBlock.FACING);var branch=AqueductBlock.branch(l,worldPosition,main);
        if(branch!=null&&l.hasNeighborSignal(worldPosition.above()))branch=null;
        int before=water,stroke=Math.min(water,250);
        if(branch==null)send(l,main,stroke);
        else{
            var a=first?branch:main;var b=first?main:branch;first=!first;
            int x=send(l,a,(stroke+1)/2);int y=send(l,b,stroke-x);
            if(x+y<stroke)send(l,a,stroke-x-y);
        }
        if(before!=water){lastMove=now;setChanged();}
        // A recipient outside the mod can release backpressure without a block
        // update. Only wet beds retry; dry bridges consume no background ticks.
        if(water>0)AqueductBlock.wake(l,worldPosition,before==water?40:AqueductBlock.STEP);
    }
    private int send(ServerLevel l,Direction d,int budget){
        if(budget<=0||water==0)return 0;var q=worldPosition.relative(d);var target=AqueductBlock.state(l,q);
        if(target==null)return 0;boolean lower=false;
        if(AqueductBlock.empty(target)){
            var next=q.below();if(!AqueductBlock.trough(AqueductBlock.state(l,next)))return 0;
            q=next;target=AqueductBlock.state(l,q);lower=true;
        }
        if(AqueductBlock.trough(target)){
            var b=at(l,q);if(b==null||!b.fits(l)||AqueductBlock.points(l,q,target,d.getOpposite()))return 0;
            int limit=lower?water:Math.max(0,(water-b.water)/2);
            int n=Math.min(budget,Math.min(limit,AqueductBlock.CAP-b.water));if(n<=0)return 0;
            try(var tx=Transaction.openRoot()){b.account.credit(n,tx);account.credit(-n,tx);tx.commit();if(lower&&d==getBlockState().getValue(AqueductBlock.FACING))splashUntil=l.getGameTime()+8;return n;}
        }
        // Pipes cannot siphon their way up past the real open-water surface.
        var net=FluidLine.makeup(l,q,d.getOpposite());
        if(net.hot()||net.exhausted()||net.room()<=0||net.feeds(worldPosition))return 0;
        int level16=worldPosition.getY()*16+4+Math.ceilDiv(9*water,AqueductBlock.CAP);
        if(net.openWaterHeight16(q,worldPosition,budget)>level16)return 0;
        try(var tx=Transaction.openRoot()){
            int n=net.supply(Math.min(water,budget),tx);
            if(n>0){account.credit(-n,tx);tx.commit();}return n;}
    }
    private final class Account extends SnapshotJournal<Integer>{
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer original){water=original;}
        int credit(int n,TransactionContext tx){if(n!=0){updateSnapshots(tx);water+=n;}return n;}
        @Override protected void onRootCommit(Integer old){if(old.intValue()==water)return;setChanged();
            if(level instanceof ServerLevel l){AqueductBlock.wake(l,worldPosition,AqueductBlock.STEP);
                for(var d:Direction.Plane.HORIZONTAL){var q=worldPosition.relative(d);AqueductBlock.wake(l,q,AqueductBlock.STEP);AqueductBlock.wake(l,q.above(),AqueductBlock.STEP);}}}
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("water_mb",water);o.putBoolean("second_spill",first);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);water=Math.clamp(i.getIntOr("water_mb",0),0,AqueductBlock.CAP);first=i.getBooleanOr("second_spill",false);lastMove=Long.MIN_VALUE;supportTick=Long.MIN_VALUE;}
}
