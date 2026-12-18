package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.DressingMill.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import org.jspecify.annotations.Nullable;

/// No private copy of vanilla recipes: match the real input and persist the
/// chosen recipe ID. Reloaded recipes must still match before any block changes.
public final class DressingTable extends BlockEntity {
    private record Cut(ResourceKey<Recipe<?>> id,ItemStack out){}
    private ItemStack sample=ItemStack.EMPTY,blank=ItemStack.EMPTY,finished=ItemStack.EMPTY;
    private @Nullable ResourceKey<Recipe<?>> job;private int paid;private String reason="idle";
    private long moving;private ItemStack clientStock=ItemStack.EMPTY;private boolean viewPacket,clientFinished;
    private Object lastSet;private ItemStack lastBlank=ItemStack.EMPTY;private List<Cut> lastOptions=List.of();
    public DressingTable(BlockPos p,BlockState s){super(ContentRegistry.DRESSING_TABLE_ENTITY.get(),p,s);}
    private Direction out(){return getBlockState().getValue(FACE);}
    private boolean enabled(){
        var s=getBlockState();if(!s.getValue(VoxelPlantBlock.FORMED)||level==null||!level.hasChunkAt(worldPosition.above()))return false;
        var d=out();var head=level.getBlockState(worldPosition.above());
        if(VoxelPlantBlock.joined(s,d)||VoxelPlantBlock.joined(s,d.getOpposite()))return false;
        if(head.is(ContentRegistry.DRESSING_SAW.get()))return VoxelPlantBlock.joined(s,Direction.UP)&&head.getValue(FACE)==d;
        if(!head.isAir()||!(level instanceof ServerLevel l))return false;
        var overhead=PowerCableBlock.loaded(l,worldPosition.above(2));
        if(overhead==null||!(overhead.getBlock() instanceof DressingBridge.Runway||overhead.getBlock() instanceof DressingBridge.Drive))return false;
        var core=VoxelPlant.read(l,worldPosition).core();
        return core!=null&&l.getBlockEntity(core) instanceof DressingDrive drive&&drive.mobileBed(worldPosition);
    }
    Component release(ServerLevel l,ServerPlayer user){
        if(blank.isEmpty()||!finished.isEmpty())return nextPattern(l);
        var raw=blank;blank=ItemStack.EMPTY;job=null;paid=0;moving=0;reason="idle";publish();
        user.getInventory().placeItemBackInInventory(raw,net.minecraft.util.Prediction.SERVER_ONLY);return word("unloaded");
    }
    /// Cache only this table's last real stock. Data reload replaces the recipe
    /// index object; component-sensitive ingredients still match exact blanks.
    private List<Cut> choices(ServerLevel l,ItemStack input){
        if(input.isEmpty())return List.of();var index=l.recipeAccess().stonecutterRecipes();
        if(index==lastSet&&ItemStack.isSameItemSameComponents(input,lastBlank))return lastOptions;
        var single=new SingleRecipeInput(input.copyWithCount(1));var list=new ArrayList<Cut>();
        for(var choice:index.selectByInput(single.item()).entries()){
            var h=choice.recipe().recipe().orElse(null);if(h==null||!h.value().matches(single,l))continue;
            var result=h.value().assemble(single);if(result.isEmpty()||result.getCount()>result.getMaxStackSize())continue;
            list.add(new Cut(h.id(),result.copy()));
        }
        list.sort(Comparator.comparing(c->c.id().identifier().toString()));lastSet=index;lastBlank=input.copyWithCount(1);lastOptions=List.copyOf(list);return lastOptions;
    }
    private @Nullable Cut recipe(ServerLevel l,ItemStack input){
        if(sample.isEmpty())return null;
        for(var c:choices(l,input))if(ItemStack.isSameItemSameComponents(sample,c.out())&&(job==null||job.equals(c.id())))return c;
        return null;
    }
    private record Source(Container box,int slot,ItemStack expect){}
    private @Nullable Source source(ServerLevel l,boolean match){
        var p=worldPosition.relative(out().getOpposite());var box=MechanicalPressBlock.inventory(l,p);if(box==null)return null;
        for(int i=0;i<box.getContainerSize();i++){
            var raw=box.getItem(i);if(!raw.isEmpty()&&(match?recipe(l,raw)!=null:!choices(l,raw).isEmpty()))return new Source(box,i,raw.copyWithCount(1));
        }return null;
    }
    private void publish(){setChanged();if(level instanceof ServerLevel l)l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);}
    Component program(ServerLevel l,ItemStack desired){
        if(isRemoved()||!enabled())return word("layout");if(job!=null||paid!=0)return word("locked");
        if(!desired.isEmpty()&&!(desired.getItem() instanceof BlockItem))return word("block_sample");
        if(!blank.isEmpty()&&choices(l,blank).stream().noneMatch(x->ItemStack.isSameItemSameComponents(x.out(),desired)))return word("no_recipe",blank.getHoverName(),desired.getHoverName());
        sample=desired.copyWithCount(1);publish();wake(l,worldPosition);return word("set",sample.getHoverName());
    }
    Component nextPattern(ServerLevel l){
        if(!enabled())return word("layout");if(job!=null||paid!=0)return word("locked");
        ItemStack stock=blank;if(stock.isEmpty()){var s=source(l,false);if(s!=null)stock=s.expect();}
        var cuts=choices(l,stock);if(cuts.isEmpty())return word("choose");
        var list=new ArrayList<Cut>();for(var c:cuts)if(list.stream().noneMatch(x->ItemStack.isSameItemSameComponents(c.out(),x.out())))list.add(c);
        int idx=-1;for(int i=0;i<list.size();i++)if(ItemStack.isSameItemSameComponents(list.get(i).out(),sample)){idx=i;break;}
        var c=list.get((idx+1)%list.size());sample=c.out().copyWithCount(1);publish();wake(l,worldPosition);
        return word("yield",stock.getHoverName(),c.out().getCount(),sample.getHoverName());
    }
    Component status(){return !enabled()?word("layout"):sample.isEmpty()?word("choose"):word("status",sample.getHoverName(),word(reason),paid,CUT_J);}
    boolean admit(ServerLevel l,Direction face,ItemStack one,boolean commit){
        if(!enabled()||isRemoved()||face!=out().getOpposite()||one.isEmpty()||one.getCount()!=1||!blank.isEmpty()||!finished.isEmpty()||job!=null)return false;
        if(sample.isEmpty()?choices(l,one).isEmpty():recipe(l,one)==null)return false;
        if(commit){blank=one.copy();reason=sample.isEmpty()?"unselected":"idle";publish();wake(l,worldPosition);}return true;
    }
    private int room(Container box,ItemStack item,int slot){
        var there=box.getItem(slot);
        return (there.isEmpty()||ItemStack.isSameItemSameComponents(there,item))&&box.canPlaceItem(slot,item)?Math.max(0,Math.min(item.getMaxStackSize(),box.getMaxStackSize(item))-there.getCount()):0;
    }
    /// An adjacent belt reserves a single surface position. A full finished
    /// stack may then wait openly on the table; never start another blank above it.
    private boolean outlet(ServerLevel l,ItemStack item,boolean commit){
        if(!enabled()||item.isEmpty()||isRemoved())return false;var d=out();var at=worldPosition.relative(d);
        if(!ComparatorOutput.canNotify(l,at))return false;
        if(TransportBlockEntity.present(l,at) instanceof TransportBlockEntity belt){
            var one=item.copyWithCount(1);if(!belt.receivePick(l,worldPosition,d,one,false))return false;
            if(commit){var old=finished;finished=old.copyWithCount(old.getCount()-1);publish();
                if(!belt.receivePick(l,worldPosition,d,one,true)){if(isRemoved())Block.popResource(l,worldPosition,one);else{finished=old;publish();}return false;}}
            return true;
        }
        var box=MechanicalPressBlock.inventory(l,at);if(box==null)return false;int slot=-1;
        for(int i=0;i<box.getContainerSize();i++)if(room(box,item,i)>0){slot=i;break;}
        if(slot<0)return false;
        if(commit){var there=box.getItem(slot);int amount=Math.min(room(box,item,slot),item.getCount());
            finished=item.copyWithCount(item.getCount()-amount);publish();
            box.setItem(slot,item.copyWithCount(there.getCount()+amount));box.setChanged();}
        return true;
    }
    void dispatch(ServerLevel l){if(!finished.isEmpty()&&!outlet(l,finished,true)){reason="blocked";}}
    boolean ownsJob(){return job!=null;}
    boolean wantsService(ServerLevel l){
        if(!finished.isEmpty()||sample.isEmpty()||isRemoved()||!enabled())return false;
        var src=blank.isEmpty()?source(l,true):null;var c=recipe(l,src==null?blank:src.expect());
        return c!=null&&outlet(l,c.out(),false);
    }
    boolean prepare(ServerLevel l){
        if(!finished.isEmpty()||!enabled()||isRemoved())return false;
        if(sample.isEmpty()){reason="unselected";return false;}
        var src=blank.isEmpty()?source(l,true):null;var stock=src==null?blank:src.expect();var c=recipe(l,stock);
        if(c==null){reason=stock.isEmpty()?"no_stock":"mismatch";return false;}if(!outlet(l,c.out(),false)){reason="blocked";return false;}
        if(blank.isEmpty()){
            if(src==null||!ItemStack.isSameItemSameComponents(src.box().getItem(src.slot()),src.expect()))return false;
            var removed=src.box().removeItem(src.slot(),1);if(removed.isEmpty())return false;
            if(isRemoved()){Block.popResource(l,worldPosition,removed);return false;}blank=removed;src.box().setChanged();
            if(!ItemStack.isSameItemSameComponents(blank,stock)){publish();return false;}
        }
        if(job==null){job=c.id();publish();}reason="waiting";return true;
    }
    int demand(){return Math.min(STROKE_J,Math.max(0,CUT_J-paid));}
    void work(ServerLevel l,int j){if(j<=0)return;paid+=j;moving=l.getGameTime()+12;reason="cutting";publish();if(paid>=CUT_J)finish(l);}
    void finish(ServerLevel l){
        if(paid<CUT_J||blank.isEmpty()||!finished.isEmpty()||!enabled()||isRemoved())return;
        var c=recipe(l,blank);if(c==null||job==null||!c.id().equals(job)){reason="mismatch";return;}
        if(!outlet(l,c.out(),false)){reason="blocked";return;}
        blank=ItemStack.EMPTY;finished=c.out().copy();paid=0;job=null;reason="complete";publish();dispatch(l);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l){var a=blank;var b=finished;blank=finished=ItemStack.EMPTY;job=null;paid=0;
            if(!a.isEmpty())Block.popResource(l,p,a);if(!b.isEmpty())Block.popResource(l,p,b);}
        super.preRemoveSideEffects(p,s);
    }
    int paid(){return paid;} public ItemStack visible(){return viewPacket?clientStock:blank.isEmpty()?finished:blank;}
    public boolean discharging(){return viewPacket?clientFinished:!finished.isEmpty();}
    public int progress(){return paid;}public long movingUntil(){return moving;}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);
        if(!sample.isEmpty())o.store("pattern",ItemStack.CODEC,sample);if(!blank.isEmpty())o.store("blank",ItemStack.CODEC,blank);
        if(!finished.isEmpty())o.store("finished",ItemStack.CODEC,finished);if(job!=null)o.putString("cut",job.identifier().toString());if(paid>0)o.putInt("paid",paid);}
    @Override protected void loadAdditional(ValueInput i){
        if(i.getBooleanOr("saw_view",false)){viewPacket=true;clientStock=i.read("view_stock",Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).map(Item::getDefaultInstance).orElse(ItemStack.EMPTY);
            paid=Math.clamp(i.getIntOr("cut_paid",0),0,CUT_J);moving=i.getLongOr("blade_until",0);clientFinished=i.getBooleanOr("outgoing",false);return;}
        super.loadAdditional(i);sample=i.read("pattern",ItemStack.CODEC).orElse(ItemStack.EMPTY);blank=i.read("blank",ItemStack.CODEC).orElse(ItemStack.EMPTY);
        finished=i.read("finished",ItemStack.CODEC).orElse(ItemStack.EMPTY);var id=Identifier.tryParse(i.getStringOr("cut",""));job=blank.isEmpty()||id==null?null:ResourceKey.create(Registries.RECIPE,id);paid=job==null?0:Math.clamp(i.getIntOr("paid",0),0,CUT_J);moving=i.getLongOr("blade_until",0);lastSet=null;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){var t=new CompoundTag();t.putBoolean("saw_view",true);var v=visible();if(!v.isEmpty())t.putString("view_stock",BuiltInRegistries.ITEM.getKey(v.getItem()).toString());t.putBoolean("outgoing",!finished.isEmpty());t.putInt("cut_paid",paid);t.putLong("blade_until",moving);return t;}
}
