package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A second cage descends after an actual ore skip unloads. A rail or machine
/// fitting earns braking work only on reaching its own lower receiving store.
/// The item inside a stopped cage is inventory, not a machine's output forecast.
public final class PitBackhaul extends VoxelPlantBlock {
    public static final String ROLE="countercage";
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LOWER=BooleanProperty.create("lower");
    static final int MAX_WORK=1200;
    private static final VoxelShape SHAPE=Shapes.or(box(0,0,0,3.9,4,16),box(12.1,0,0,16,4,16),
            box(.5,0,11,3.3,13,14),box(12.7,0,11,15.5,13,14),box(2,10,12.3,14,13,15));
    private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(SHAPE);
    public PitBackhaul(Properties p){super(p,PitWorks.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH).setValue(LOWER,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACE,LOWER);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPES.get(s.getValue(FACE));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return a.getValue(FACE)!=b.getValue(FACE);}
    @Override protected BlockState planState(BlockState s){return super.planState(s);}
    @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
        var back=near.apply(p.relative(s.getValue(FACE).getOpposite()));
        return s.setValue(LOWER,s.getValue(FORMED)&&back!=null&&back.getBlock() instanceof MineDrifts.Gallery);
    }
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable(s.getValue(LOWER)?"status.veilmatics.cage.out":"status.veilmatics.cage.in"));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);if(!shape.formed())return shape.message();
        for(var shaft:PitWorks.geometry(l,shape).shafts())for(var r:shaft.returnDocks())if(r.upper().equals(p)||r.lower().equals(p)){
            var h=ProcessBuffer.get(l,shaft.pit(),false);var c=h==null?null:h.pitCargo;
            if(c!=null&&c.route.equals(r))return Component.translatable(c.moving?"status.veilmatics.cage.descending":"status.veilmatics.cage.held",c.item.getHoverName());
            return Component.translatable("status.veilmatics.cage.ready",r.drop(),h==null?0:h.pitBrakeJ);
        }return Component.translatable("status.veilmatics.cage.build");
    }
    record Route(BlockPos tip,BlockPos upper,BlockPos lower,Direction side){
        int drop(){return upper.getY()-lower.getY();}
        BlockPos input(){return upper.relative(side);}BlockPos output(){return lower.relative(side);}
    }
    private static boolean port(VoxelPlant.Snapshot s,BlockPos p,Direction d){
        var n=s.parts().get(p);return n!=null&&n.state().getBlock() instanceof PitBackhaul&&n.exposed(d)&&n.state().getValue(FACE)==d;
    }
    /// Precompute only installed docks. An exposed frame on the other side
    /// of a wall or a parallel shaft must never act as a remote freight port.
    static List<Route> routes(VoxelPlant.Snapshot s,BlockPos collar,List<BlockPos> tips){
        var out=new ArrayList<Route>();
        for(var tip:tips){var n=s.parts().get(tip);var side=n.state().getValue(PitWorks.Tippler.FACE).getOpposite();
            var upper=collar.atY(tip.getY()).relative(side);if(!port(s,upper,side))continue;
            for(var p=collar.below();MineDrifts.drift(s,p);p=p.below()){
                var lower=p.relative(side);if(port(s,lower,side))out.add(new Route(tip,upper,lower,side));
            }
        }return List.copyOf(out);
    }
    static int assist(ProcessBuffer h,int requested){return Math.min(h.pitBrakeJ,Math.max(0,requested/2));}
    private static boolean heavy(ItemStack s){
        return s.is(MINE_GALLERY_ITEM.get())||s.is(ORE_DRAWBELL_ITEM.get())||s.is(COUNTERCAGE_DOCK_ITEM.get())||
            s.is(SHAFT_COLLAR_ITEM.get())||s.is(SKIP_GUIDE_ITEM.get())||s.is(HEAD_SHEAVE_ITEM.get())||
            s.is(PIT_CAPSTAN_ITEM.get())||s.is(ORE_TIPPLER_ITEM.get())||s.is(Items.RAIL)||s.is(STEEL_PLATE.get());
    }
    static final class Cargo{
        final Route route;final ItemStack item;final int time;int elapsed;boolean moving;long at;
        Cargo(Route r,ItemStack i){route=r;item=i;time=20+4*r.drop();}
        void save(ValueOutput o){
            o.putLong("cage_top",route.upper.asLong());o.putLong("cage_foot",route.lower.asLong());o.putLong("cage_tip",route.tip.asLong());
            o.putInt("cage_way",route.side.get3DDataValue());o.putInt("cage_elapsed",elapsed);o.store("cage_actual_item",ItemStack.CODEC,item);
        }
        static @Nullable Cargo load(ValueInput i){
            var stk=i.read("cage_actual_item",ItemStack.CODEC).orElse(ItemStack.EMPTY);if(stk.isEmpty()||stk.getCount()!=1)return null;
            var upper=BlockPos.of(i.getLongOr("cage_top",0L));var lower=BlockPos.of(i.getLongOr("cage_foot",0L));
            if(upper.getX()!=lower.getX()||upper.getZ()!=lower.getZ()||upper.getY()<=lower.getY()||upper.getY()-lower.getY()>VoxelPlant.PART_LIMIT)return null;
            int d=i.getIntOr("cage_way",-1);if(d<2||d>5)return null;
            var r=new Route(BlockPos.of(i.getLongOr("cage_tip",0L)),upper,lower,Direction.from3DDataValue(d));var c=new Cargo(r,stk);c.elapsed=Math.clamp(i.getIntOr("cage_elapsed",0),0,c.time);return c;
        }
    }
    /// Only the public item model is sent. Never replicate a named item or
    /// stored inventory components merely to draw a small moving load.
    public record View(int x,int z,int top,int bottom,int time,int clock,long at,boolean moving,int model){
        public float y(double now){double t=Math.clamp((clock+(moving?Math.max(0,now-at):0))/time,0.,1.);return (float)(top+(bottom-top)*t);}
        static @Nullable View read(ValueInput i){
            int t=i.getIntOr("cage_time",0);if(t<=0)return null;
            return new View(i.getIntOr("cage_x",0),i.getIntOr("cage_z",0),i.getIntOr("cage_hi",0),i.getIntOr("cage_lo",0),t,
                    Math.clamp(i.getIntOr("cage_clock",0),0,t),i.getLongOr("cage_at",0L),i.getBooleanOr("cage_moving",false),i.getIntOr("cage_model",0));
        }
    }
    static void viewTag(ProcessBuffer h,CompoundTag n){
        var c=h.pitCargo;if(c==null)return;var q=c.route;var p=h.getBlockPos();
        n.putInt("cage_x",q.upper.getX()-p.getX());n.putInt("cage_z",q.upper.getZ()-p.getZ());n.putInt("cage_hi",q.upper.getY()-p.getY());
        n.putInt("cage_lo",q.lower.getY()-p.getY());n.putInt("cage_clock",c.elapsed);n.putInt("cage_time",c.time);n.putLong("cage_at",c.at);
        n.putBoolean("cage_moving",c.moving);n.putInt("cage_model",Item.getId(c.item.getItem()));
    }
    static void event(ServerLevel l,ProcessBuffer h){
        h.setChanged();var s=h.getBlockState();l.sendBlockUpdated(h.getBlockPos(),s,s,Block.UPDATE_CLIENTS);
    }
    private static boolean clear(ServerLevel l,BlockPos p){
        var s=PowerCableBlock.loaded(l,p);return s!=null&&(s.getBlock() instanceof PitBackhaul||s.getCollisionShape(l,p).isEmpty());
    }
    private static int where(Container a,ItemStack s){
        int empty=-1;
        for(int i=0;i<a.getContainerSize();i++){if(!a.canPlaceItem(i,s))continue;
            var old=a.getItem(i);if(old.isEmpty()){if(empty<0)empty=i;}
            else if(ItemStack.isSameItemSameComponents(old,s)&&old.getCount()<a.getMaxStackSize(old))return i;
        }return empty;
    }
    static boolean lastUnit(DeepLodeReserves.Observation site){
        int remaining=site.remaining()-1;return remaining==0||(site.lode().initialUnits()-remaining)%site.lode().grade()==0;
    }
    static void launch(ServerLevel l,ProcessBuffer h,PitWorks.Shaft shaft,BlockPos paidTip){
        if(h.pitCargo!=null||h.isRemoved())return;
        for(var r:shaft.returnDocks()){
            if(!paidTip.equals(r.tip)||SignalLanes.held(l,r.upper)||SignalLanes.held(l,r.lower))continue;
            var a=MechanicalPressBlock.inventory(l,r.input());var b=MechanicalPressBlock.inventory(l,r.output());if(a==null||b==null||a==b)continue;
            for(int i=0;i<a.getContainerSize();i++){
                var stock=a.getItem(i);if(stock.isEmpty()||where(b,stock)<0)continue;
                if(!clear(l,r.upper.below()))break;
                var one=a.removeItem(i,1);if(one.isEmpty())continue;
                if(h.isRemoved()){Block.popResource(l,h.getBlockPos(),one);a.setChanged();return;}
                var cargo=new Cargo(r,one);h.pitCargo=cargo;cargo.moving=true;cargo.at=l.getGameTime();
                a.setChanged();event(l,h);return;
            }
        }
    }
    static void pause(ServerLevel l,ProcessBuffer h){
        var c=h.pitCargo;if(c!=null&&c.moving){c.moving=false;c.at=l.getGameTime();event(l,h);}
    }
    static void pulse(ServerLevel l,ProcessBuffer h,PitWorks.Shaft shaft,boolean stop){
        var c=h.pitCargo;if(c==null)return;var r=c.route;
        if(stop||!shaft.returnDocks().contains(r)||SignalLanes.held(l,r.upper)||SignalLanes.held(l,r.lower)){pause(l,h);return;}
        int step=Math.min(c.time,c.elapsed+10);
        int old=r.upper.getY()-(r.drop()*c.elapsed/c.time),now=r.upper.getY()-(r.drop()*step/c.time);
        for(int y=old;y>=now;y--)if(!clear(l,r.upper.atY(y))){pause(l,h);return;}
        if(c.elapsed<c.time){
            boolean resumed=!c.moving;c.elapsed=step;c.at=l.getGameTime();c.moving=true;h.setChanged();if(resumed)event(l,h);
            if(c.elapsed<c.time)return;
        }
        var box=MechanicalPressBlock.inventory(l,r.output());int slot=box==null?-1:where(box,c.item);
        if(slot<0){pause(l,h);return;}
        var prev=box.getItem(slot);var out=prev.isEmpty()?c.item.copy():prev.copyWithCount(prev.getCount()+1);
        h.pitCargo=null;if(heavy(c.item))h.pitBrakeJ=Math.min(MAX_WORK,h.pitBrakeJ+Math.min(MAX_WORK,100*r.drop()));
        box.setItem(slot,out);box.setChanged();event(l,h);
    }
    static boolean retrieve(ServerLevel l,ProcessBuffer h,net.minecraft.server.level.ServerPlayer actor){
        var c=h.pitCargo;if(c==null||c.moving)return false;h.pitCargo=null;event(l,h);actor.getInventory().placeItemBackInInventory(c.item,net.minecraft.util.Prediction.SERVER_ONLY);return true;
    }
    static void drop(ServerLevel l,ProcessBuffer h){
        var c=h.pitCargo;h.pitCargo=null;if(c!=null)Block.popResource(l,h.getBlockPos(),c.item);
    }
}
