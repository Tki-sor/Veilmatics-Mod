package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
public final class BarFeedTray extends BlockEntity implements WorldlyContainer{
    private static final int[] SLOT={0};
    private ItemStack stock=ItemStack.EMPTY;private long moved=Long.MIN_VALUE,arrival=Long.MIN_VALUE;
    public BarFeedTray(BlockPos p,BlockState s){super(BAR_FEED_TRAY.get(),p,s);}
    @Override public int getContainerSize(){return 1;} @Override public int getMaxStackSize(){return 1;}
    @Override public boolean isEmpty(){return stock.isEmpty();} @Override public ItemStack getItem(int i){return i==0?stock:ItemStack.EMPTY;}
    @Override public boolean stillValid(Player p){return Container.stillValidBlockEntity(this,p);}
    @Override public ItemStack removeItem(int i,int n){if(i!=0||n<1||stock.isEmpty())return ItemStack.EMPTY;var out=stock.split(n);setChanged();return out;}
    @Override public ItemStack removeItemNoUpdate(int i){if(i!=0)return ItemStack.EMPTY;var out=stock;stock=ItemStack.EMPTY;return out;}
    @Override public void setItem(int i,ItemStack v){if(i==0){stock=v;if(level!=null)arrival=level.getGameTime();setChanged();}}
    @Override public boolean canPlaceItem(int i,ItemStack v){return i==0&&stock.isEmpty()&&BarFeedCradle.shape(v)!=0&&ItemStack.isSameItemSameComponents(v,new ItemStack(v.getItem()));}
    @Override public int[] getSlotsForFace(Direction d){return SLOT;}
    @Override public boolean canPlaceItemThroughFace(int i,ItemStack s,Direction d){return canPlaceItem(i,s);}
    @Override public boolean canTakeItemThroughFace(int i,ItemStack s,Direction d){return i==0;}
    @Override public void clearContent(){setItem(0,ItemStack.EMPTY);}
    @Override public void setChanged(){super.setChanged();
        if(level instanceof ServerLevel l&&!isRemoved()&&TransportBlockEntity.present(l,worldPosition)==this){
            var st=getBlockState();if(!(st.getBlock() instanceof BarFeedCradle))return;int look=BarFeedCradle.shape(stock);
            if(st.is(BAR_TURN_RACK.get())&&(stock.isEmpty()||look!=st.getValue(BarFeedCradle.STOCK))){
                st=st.setValue(BarTurnRack.INDEX,0);if(stock.isEmpty())st=st.setValue(BarTurnRack.TURN_LEFT,false);l.setBlock(worldPosition,st,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                var face=st.getValue(BarFeedCradle.FACING);wake(l,worldPosition.relative(face.getClockWise()),3);wake(l,worldPosition.relative(face.getCounterClockWise()),3);
            }
            if(st.getValue(BarFeedCradle.STOCK)!=look){l.setBlock(worldPosition,st.setValue(BarFeedCradle.STOCK,look),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                l.updateNeighbourForOutputSignal(worldPosition,st.getBlock());}
            var back=worldPosition.relative(st.getValue(BarFeedCradle.FACING).getOpposite());
            wake(l,back,5);
            if(st.is(BAR_FEED_SLIDE.get()))wake(l,worldPosition.above(),5);
            if(!stock.isEmpty())wake(l,worldPosition,st.is(BAR_FEED_SLIDE.get())?9:5);
        }
    }
    static void wake(ServerLevel l,BlockPos p,int delay){
        if(TransportBlockEntity.present(l,p) instanceof BarFeedTray t&&!t.isEmpty())l.scheduleTick(p,t.getBlockState().getBlock(),delay);
    }
    void admit(ServerLevel level,ItemStack billet,Direction into){
        var st=getBlockState();
        if(BarTurnRack.inlet(st,into)){
            var posed=st.setValue(BarTurnRack.INDEX,0).setValue(BarTurnRack.TURN_LEFT,BarTurnRack.fromLeft(st,into));
            if(posed!=st)level.setBlock(worldPosition,posed,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        setItem(0,billet);
    }
    void advance(ServerLevel l){
        if(stock.isEmpty()||moved==l.getGameTime())return;
        var st=getBlockState();Direction d=st.getValue(BarFeedCradle.FACING);var next=worldPosition.relative(d);
        var v=VoxelPlant.read(l,worldPosition);if(!v.formed())return;
        // A descending workpiece may stop on the real slide when a downstream slot fills.
        if(st.is(BAR_TURN_RACK.get())){
            long since=l.getGameTime()-arrival;int index=since<6?0:since<12?1:2;
            if(st.getValue(BarTurnRack.INDEX)!=index){st=st.setValue(BarTurnRack.INDEX,index);l.setBlock(worldPosition,st,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
            if(since<13){wake(l,worldPosition,(int)(since<6?6-since:since<12?12-since:1));return;}
        }else if(st.is(BAR_FEED_SLIDE.get())){
            if(l.getGameTime()<arrival+8){wake(l,worldPosition,(int)(arrival+8-l.getGameTime()));return;}
            if(!BarDropSlide.sync(l,worldPosition,v))return;
        }else if(TransportBlockEntity.present(l,worldPosition.below()) instanceof BarFeedTray ramp
              &&ramp.getBlockState().is(BAR_FEED_SLIDE.get())&&BarDropSlide.sync(l,ramp.getBlockPos(),v)){
            next=ramp.getBlockPos();d=Direction.DOWN;
        }
        if(!(TransportBlockEntity.present(l,next) instanceof BarFeedTray t)||!t.canPlaceItem(0,stock))return;
        if(d!=Direction.DOWN&&!BarRackCall.port(t,d))return;
        var a=v.parts().get(worldPosition);var b=v.parts().get(next);if(a==null||b==null||a.exposed(d)||b.exposed(d.getOpposite()))return;
        t.moved=moved=l.getGameTime();t.admit(l,stock.split(1),d);setChanged();
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){if(level instanceof ServerLevel l)Containers.dropContents(l,p,this);super.preRemoveSideEffects(p,state);}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putLong("stock_entered",arrival);o.store("billet",ItemStack.OPTIONAL_CODEC,stock);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);arrival=i.getLongOr("stock_entered",Long.MIN_VALUE);stock=i.read("billet",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);}
}
