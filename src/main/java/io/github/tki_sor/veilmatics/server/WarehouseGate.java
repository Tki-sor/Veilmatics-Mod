package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

public final class WarehouseGate extends BlockEntity {
    private static final Codec<List<BlockPos>> PATH=BlockPos.CODEC.listOf();
    private ItemStack cargo=ItemStack.EMPTY;
    private Item sample=Items.AIR;
    private @Nullable Journey journey;
    private @Nullable VisibleFlight display;

    /// The cargo is owned by this gate throughout travel, not copied into a moving entity.
    record Journey(BlockPos shelf,List<BlockPos> path,boolean output,long since,long arrival){}
    public record VisibleFlight(List<BlockPos> points,boolean output,long since,long arrival,Item item,AABB bounds){
        VisibleFlight(List<BlockPos> points,boolean output,long since,long arrival,Item item){
            this(points,output,since,arrival,item,outline(points));
        }
        private static AABB outline(List<BlockPos> points){
            var volume=new AABB(points.getFirst());
            for(var point:points)volume=volume.minmax(new AABB(point));
            return volume.inflate(.2);
        }
    }

    public WarehouseGate(BlockPos p,BlockState s){super(ContentRegistry.WAREHOUSE_GATE.get(),p,s);}
    boolean empty(){return cargo.isEmpty();}
    ItemStack offer(){return cargo;}
    Item sample(){return sample;}
    boolean allows(ItemStack item){return sample==Items.AIR||item.is(sample);}
    void sample(Item item){if(sample!=item){sample=item;setChanged();}}
    @Nullable Journey journey(){return journey;}
    public @Nullable VisibleFlight railFlight(){return display;}
    boolean advertised(){return display!=null;}
    void launch(BlockPos shelf,WarehouseRails.Route route,boolean output,long time){
        journey=new Journey(shelf,route.points(),output,time,time+route.duration());
        display=new VisibleFlight(route.points(),output,time,journey.arrival(),cargo.getItem());
        publish(true);
    }
    void hide(){if(display!=null){display=null;publish(false);}}
    void land(){journey=null;display=null;publish(true);}
    private void publish(boolean save){
        if(save)setChanged();
        if(level instanceof ServerLevel l){
            var state=getBlockState();
            l.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_CLIENTS);
        }
    }
    void park(ItemStack stack){
        cargo=stack;
        if(stack.isEmpty()&&journey!=null)land();else setChanged();
    }
    void recover(Player player){
        var one=cargo;park(ItemStack.EMPTY);
        if(!one.isEmpty())player.getInventory().placeItemBackInInventory(one,Prediction.SERVER_ONLY);
    }
    boolean admits(ServerLevel l,Direction side,ItemStack one,boolean commit){
        if(isRemoved()||level!=l||!empty()||one.getCount()!=1||!allows(one)
                ||WarehouseDispatch.mouth(l,this,side,false)==null)return false;
        if(commit){park(one);WarehouseDispatch.wake(l,worldPosition);}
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
        if(in.getBooleanOr("rail_visual",false)){
            var path=in.read("rail",Codec.LONG_STREAM).map(v->v.mapToObj(BlockPos::of).limit(VoxelPlant.PART_LIMIT+2L).toList()).orElse(List.of());
            var icon=in.read("icon",Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            display=path.size()>=3&&icon!=Items.AIR?new VisibleFlight(path,in.getBooleanOr("rail_out",false),
                    in.getLongOr("rail_since",0),in.getLongOr("rail_end",0),icon):null;
            return;
        }
        cargo=in.read("parcel",ItemStack.CODEC).filter(s->s.getCount()==1).orElse(ItemStack.EMPTY);
        sample=in.read("filter",Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::get).map(ref->ref.value()).orElse(Items.AIR);
        journey=null;display=null;
        if(cargo.isEmpty())return;
        var path=in.read("rail_transit",PATH).orElse(List.of());
        if(path.size()>=3&&path.size()<=VoxelPlant.PART_LIMIT+2&&path.getFirst().equals(worldPosition))
            journey=new Journey(path.getLast(),path,in.getBooleanOr("rail_out",false),0,0);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(!empty())out.store("parcel",ItemStack.CODEC,cargo);
        if(sample!=Items.AIR)out.store("filter",Identifier.CODEC,BuiltInRegistries.ITEM.getKey(sample));
        if(journey!=null&&!cargo.isEmpty()){
            out.store("rail_transit",PATH,journey.path());
            out.putBoolean("rail_out",journey.output());
        }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();
        tag.putBoolean("rail_visual",true);
        var flight=display;
        if(flight!=null){
            tag.putLongArray("rail",flight.points().stream().mapToLong(BlockPos::asLong).toArray());
            tag.putString("icon",BuiltInRegistries.ITEM.getKey(flight.item()).toString());
            tag.putBoolean("rail_out",flight.output());
            tag.putLong("rail_since",flight.since());
            tag.putLong("rail_end",flight.arrival());
        }
        return tag;
    }
}
