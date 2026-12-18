package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// A real food tray *after* a charge-bell exhaust. The high-temperature end
/// still gets first use of the heat; air never remembers an unclaimed firing.
public final class KilnDryingRack extends VoxelPlantBlock implements ProcessBuffer.Host {
    static final String ROLE="dryer";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty LOAD=IntegerProperty.create("load",0,3);
    public KilnDryingRack(Properties props){super(props,FiringTower.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LOAD,0));}
    @Override public int tankCapacity(){return 0;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,LOAD);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LOAD,0),b.setValue(LOAD,0));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LOAD,0);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(1,0,1,15,10,15);}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.drying.out"));}
    static boolean couples(BlockState rack,Direction face,@Nullable BlockState next){
        if(!(rack.getBlock() instanceof KilnDryingRack)||next==null||face==rack.getValue(FACING))return false;
        return next.getBlock() instanceof KilnDryingRack ? next.getValue(FACING)!=face.getOpposite()
            : next.getBlock() instanceof FiringTower.Flue && face!=Direction.UP;
    }
    @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> lookup){
        if(!s.getValue(FORMED))return s;
        for(var d:Direction.values())if(joined(s,d)&&!couples(s,d,lookup.apply(p.relative(d))))s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);
        return s;
    }
    static Map<Integer,List<BlockPos>> banks(VoxelPlant.Snapshot snap, Map<BlockPos,Integer> flues){
        var links=new HashMap<Integer,List<BlockPos>>();var seen=new HashSet<BlockPos>();
        for(var part:snap.parts().values()){
            if(!part.role().equals(ROLE)||!seen.add(part.pos()))continue;
            var trays=new ArrayList<BlockPos>();var headers=new HashSet<Integer>();var queue=new ArrayDeque<BlockPos>();queue.add(part.pos());
            while(!queue.isEmpty()){var pos=queue.remove();trays.add(pos);var s=snap.parts().get(pos).state();
                for(var d:Direction.values()){
                    var q=pos.relative(d);var next=snap.parts().get(q);if(next==null||!couples(s,d,next.state()))continue;
                    var header=flues.get(q);if(header!=null)headers.add(header);
                    else if(next.role().equals(ROLE)&&seen.add(q))queue.add(q);
                }}
            for(var id:headers)links.computeIfAbsent(id,k->new ArrayList<>()).addAll(trays);
        }
        var out=new HashMap<Integer,List<BlockPos>>();links.forEach((k,v)->{v.sort(Comparator.comparingLong(BlockPos::asLong));out.put(k,List.copyOf(v));});return Map.copyOf(out);
    }
    static void exhaust(ServerLevel l,FiringTower.Layout layout,FiringTower.Shaft shaft,int budget){
        if(budget<=0||shaft.headers().isEmpty())return;
        var order=new TreeSet<BlockPos>();for(var h:shaft.headers())order.addAll(layout.trays().getOrDefault(h,List.of()));
        var controller=ProcessBuffer.get(l,layout.structure().core(),false);if(order.isEmpty()||controller==null)return;
        var queue=new ArrayList<BlockPos>(order.size());var last=controller.lastDryingRack;
        if(last==null)queue.addAll(order);else{queue.addAll(order.tailSet(last,false));queue.addAll(order.headSet(last,true));}
        for(var p:queue)if(dry(l,p)){controller.lastDryingRack=p;controller.setChanged();if(--budget==0)break;}
    }
    private static boolean dry(ServerLevel l,BlockPos p){
        var b=ProcessBuffer.get(l,p,false);if(b==null||b.isRemoved()||SignalLanes.held(l,p))return false;
        var s=b.getBlockState();if(!(s.getBlock() instanceof KilnDryingRack)||!s.getValue(FORMED))return false;
        var hatch=b.workshop();var from=hatch.tray(MachinePorts.Role.FEED);var out=hatch.tray(MachinePorts.Role.PRODUCT);
        // A physical receiver stays on the cooling end. Do not consume a fresh
        // frond or book more work when the last product hasn't left the tray.
        if(!out.isEmpty())return false;
        var batch=new ElectricWorkshopBlock.Batch(l);
        if(!batch.sharedReserve(from,p,Items.KELP,-1)){
            boolean picked=false;
            for(var side:new Direction[]{Direction.UP,s.getValue(FACING).getOpposite()}){
                var q=p.relative(side);if(!PowerCableBlock.activePosition(l,q)||!ComparatorOutput.canNotify(l,q))continue;
                var c=MechanicalPressBlock.inventory(l,q);
                if(c!=null){batch=new ElectricWorkshopBlock.Batch(l);if(batch.sharedReserve(c,q,Items.KELP,-1)){picked=true;break;}}}
            if(!picked)return false;
        }
        if(!batch.sharedReserve(out,p,Items.DRIED_KELP,1))return false;
        batch.release();redraw(l,p,b);wake(l,p);return true;
    }
    static void wake(ServerLevel l,BlockPos p){var s=PowerCableBlock.loaded(l,p);if(s!=null&&s.getBlock() instanceof KilnDryingRack b&&!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,3);}
    /// Drying trays are physical feed/product slots, not configurable machine ports.
    static int held(ProcessBuffer b,MachinePorts.Role role,net.minecraft.world.item.Item item){
        return b.hatch==null?0:b.hatch.tray(role).countItem(item);
    }
    private static void redraw(ServerLevel l,BlockPos p,ProcessBuffer b){
        var s=PowerCableBlock.loaded(l,p);if(s==null||b.isRemoved()||!(s.getBlock() instanceof KilnDryingRack))return;
        int n=(held(b,MachinePorts.Role.FEED,Items.KELP)>0?1:0)|(held(b,MachinePorts.Role.PRODUCT,Items.DRIED_KELP)>0?2:0);
        if(n!=s.getValue(LOAD))l.setBlock(p,s.setValue(LOAD,n),UPDATE_CLIENTS);
    }
    static WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer b,Direction f,ItemStack item,boolean take){
        var s=b.getBlockState();if(!s.getValue(FORMED)||f!=Direction.UP&&f!=s.getValue(FACING).getOpposite())return WorkshopHatch.Admission.WRONG_FACE;
        if(!item.is(Items.KELP)||!item.isComponentsPatchEmpty())return WorkshopHatch.Admission.WRONG_RECIPE;
        return WorkshopHatch.collect(b,MachinePorts.Role.FEED,item,4,take);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
        var b=ProcessBuffer.get(l,p,false);if(b==null||b.hatch==null)return;redraw(l,p,b);
        var out=b.hatch.tray(MachinePorts.Role.PRODUCT);if(out.isEmpty()||!s.getValue(FORMED))return;
        var f=s.getValue(FACING);var q=p.relative(f);if(!SignalLanes.held(l,p)&&PowerCableBlock.activePosition(l,q)){
            var target=l.getCapability(Capabilities.Item.BLOCK,q,f.getOpposite());if(target==null)target=BeltPortTransfer.at(l,q,f.getOpposite(),true);
            if(target!=null){var dry=ItemResource.of(Items.DRIED_KELP);
                try(var tx=Transaction.openRoot()){for(int i=0;i<target.size();i++)if(target.insert(i,dry,1,tx)==1){
                    var one=out.removeItem(0,1);if(!one.is(Items.DRIED_KELP))return;tx.commit();break;}}}
        }
        redraw(l,p,b);if(!out.isEmpty())l.scheduleTick(p,this,20);
    }
    @Override protected boolean observesPlant(){return true;}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())wake(l,p);}
    @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player a,InteractionHand hand,BlockHitResult hit){
        if(!st.is(Items.KELP)||a.isSecondaryUseActive())return super.useItemOn(st,s,w,p,a,hand,hit);
        if(w instanceof ServerLevel l&&a instanceof ServerPlayer sp){
            var b=ProcessBuffer.get(l,p,false);
            if(b==null||!MachinePorts.permitted(sp,l,p)||admit(l,b,hit.getDirection(),st,true)!=WorkshopHatch.Admission.OPEN)return InteractionResult.FAIL;
            if(!sp.hasInfiniteMaterials())st.shrink(1);
        }return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player a,BlockHitResult h){
        if(a.isSecondaryUseActive()&&MachineHints.handsEmpty(a)){
            if(w instanceof ServerLevel l&&a instanceof ServerPlayer sp&&MachinePorts.permitted(sp,l,p)){var b=ProcessBuffer.get(l,p,false);if(b!=null&&b.hatch!=null)b.hatch.collect(sp);}
            return InteractionResult.SUCCESS;
        }return super.useWithoutItem(s,w,p,a,h);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var snap=VoxelPlant.read(l,p);if(!snap.formed())return snap.message();var core=ProcessBuffer.get(l,snap.core(),false);var b=ProcessBuffer.get(l,p,false);
        if(core==null||b==null)return snap.message();var plan=FiringTower.geometry(core,snap);
        boolean connected=plan.banks().stream().anyMatch(v->v.headers().stream().anyMatch(h->plan.trays().getOrDefault(h,List.of()).contains(p)));
        return Component.translatable("status.veilmatics.drying."+(connected?"rack":"cold"),held(b,MachinePorts.Role.FEED,Items.KELP),held(b,MachinePorts.Role.PRODUCT,Items.DRIED_KELP));
    }
}
