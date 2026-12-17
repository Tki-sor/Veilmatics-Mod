package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class WarehouseStock extends BaseContainerBlockEntity implements WorldlyContainer {
    static final int SLOTS=27;
    private static final int[] CLOSED={};
    private NonNullList<ItemStack> goods=NonNullList.withSize(SLOTS,ItemStack.EMPTY);
    public WarehouseStock(BlockPos p,BlockState s){super(ContentRegistry.WAREHOUSE_STOCK.get(),p,s);}
    @Override protected Component getDefaultName(){return getBlockState().getBlock().getName();}
    @Override protected NonNullList<ItemStack> getItems(){return goods;}
    @Override protected void setItems(NonNullList<ItemStack> next){goods=next;}
    @Override public int getContainerSize(){return SLOTS;}
    @Override protected AbstractContainerMenu createMenu(int id,Inventory player){return ChestMenu.threeRows(id,player,this);}
    @Override public int[] getSlotsForFace(Direction face){return CLOSED;}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack cargo,Direction face){return false;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack cargo,Direction face){return false;}
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(level instanceof ServerLevel l)Containers.dropContents(l,pos,this);
        super.preRemoveSideEffects(pos,s);
    }
    void changeSlot(int slot,ItemStack next){goods.set(slot,next);}
    int signal(){
        double full=0;
        for(var item:goods) if(!item.isEmpty())full+=(double)item.getCount()/getMaxStackSize(item);
        return full==0?0:1+(int)Math.floor(14*full/SLOTS);
    }
    @Override public void setChanged(){
        super.setChanged();
        if(level instanceof ServerLevel l && !isRemoved()){
            WarehouseDispatch.updateStock(l,this);
            int band=Math.ceilDiv(signal()*4,15);
            var s=l.getBlockState(worldPosition);
            if(s.getBlock() instanceof WarehouseBlock.Bay&&s.getValue(WarehouseBlock.Bay.BAND)!=band)
                l.setBlock(worldPosition,s.setValue(WarehouseBlock.Bay.BAND,band),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }
    @Override protected void loadAdditional(ValueInput val){
        super.loadAdditional(val);goods=NonNullList.withSize(SLOTS,ItemStack.EMPTY);ContainerHelper.loadAllItems(val,goods);
    }
    @Override protected void saveAdditional(ValueOutput val){
        super.saveAdditional(val);ContainerHelper.saveAllItems(val,goods);
    }
}
