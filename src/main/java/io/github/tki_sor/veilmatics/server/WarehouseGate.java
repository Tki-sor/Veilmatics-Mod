package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class WarehouseGate extends BlockEntity {
    private ItemStack cargo=ItemStack.EMPTY;
    private Item sample=Items.AIR;
    public WarehouseGate(BlockPos p,BlockState s){super(ContentRegistry.WAREHOUSE_GATE.get(),p,s);}
    boolean empty(){return cargo.isEmpty();}
    ItemStack offer(){return cargo;}
    Item sample(){return sample;}
    boolean allows(ItemStack item){return sample==Items.AIR||item.is(sample);}
    void sample(Item item){if(sample!=item){sample=item;setChanged();}}
    void park(ItemStack stack){cargo=stack;setChanged();}
    void recover(Player player){
        var one=cargo;park(ItemStack.EMPTY);
        if(!one.isEmpty())player.getInventory().placeItemBackInInventory(one,Prediction.SERVER_ONLY);
    }
    boolean admits(ServerLevel l,Direction side,ItemStack one,boolean commit){
        if(isRemoved()||level!=l||!empty()||one.getCount()!=1||!allows(one)
                || WarehouseDispatch.mouth(l,this,side,false)==null)return false;
        if(commit){
            park(one);
            WarehouseDispatch.wake(l,worldPosition);
        }
        return true;
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l&&!empty()){
            var item=cargo;cargo=ItemStack.EMPTY;Block.popResource(l,p,item);
        }
        super.preRemoveSideEffects(p,s);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        cargo=in.read("parcel",ItemStack.CODEC).filter(s->s.getCount()==1).orElse(ItemStack.EMPTY);
        sample=in.read("filter",Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::get).map(ref->ref.value()).orElse(Items.AIR);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(!empty())out.store("parcel",ItemStack.CODEC,cargo);
        if(sample!=Items.AIR)out.store("filter",Identifier.CODEC,BuiltInRegistries.ITEM.getKey(sample));
    }
}
