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
import org.jspecify.annotations.Nullable;

/// A wash floor can bend, split or step down. Above the filter sits the wet
/// charge, below it the drain; the optional cutoff fits across the exit.
public class ClayWorks extends VoxelPlantBlock {
    public static final String FAMILY="clay_wash",HEAD="wash",BED="settling",PLATE="filter",WIRE="cutoff",K="status.veilmatics.clayworks.";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty STAGE=IntegerProperty.create("stage",0,3);
    public static final BooleanProperty RINSED=BooleanProperty.create("rinsed"),RUNNING=BooleanProperty.create("turning");
    public static final int STEP=40,WASH_MB=250,PIECES=4;
    protected ClayWorks(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    public static Component say(String id,Object... values){return Component.translatable(K+id,values);}
    static abstract class Oriented extends ClayWorks {
        Oriented(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    }
    public static final class Washer extends Oriented implements ProcessBuffer.Host {
        public Washer(Properties p){super(p,HEAD,true);registerDefaultState(defaultBlockState().setValue(RUNNING,false));}
        @Override public int tankCapacity(){return 0;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(RUNNING);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(RUNNING,false),next.setValue(RUNNING,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(RUNNING,false);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return (s.count(BED)>0||s.count(PaperMill.WIRE_BED)>0)&&s.count(PLATE)>0;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:say("form");}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING).getOpposite(),say("soil_mouth"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(1,0,1,15,14,15);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())wake(l,p,2);}
        private static void wake(ServerLevel l,BlockPos p,int ticks){if(l.getBlockState(p).getBlock() instanceof Washer w&&!l.getBlockTicks().hasScheduledTick(p,w))l.scheduleTick(p,w,ticks);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
            var snap=VoxelPlant.read(l,p);boolean running=snap.formed()&&ClayWashFloor.run(l,p,snap);var now=PowerCableBlock.loaded(l,p);
            if(now!=null&&now.getBlock()==this&&now.getValue(RUNNING)!=running)l.setBlock(p,now.setValue(RUNNING,running),UPDATE_CLIENTS);
            if(snap.formed())wake(l,p,STEP);
        }
        static WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer b,Direction d,ItemStack st,boolean commit){
            var s=b.getBlockState();if(!s.getValue(FORMED)||d!=Direction.UP&&d!=s.getValue(FACING).getOpposite())return WorkshopHatch.Admission.WRONG_FACE;
            if(!st.is(Items.DIRT)&&!st.is(Items.MUD)&&!PaperMill.raw(st))return WorkshopHatch.Admission.WRONG_RECIPE;
            var snap=VoxelPlant.read(l,b.getBlockPos());if(!snap.formed())return WorkshopHatch.Admission.WRONG_FACE;var plan=ClayWashFloor.survey(b,snap);boolean pulp=PaperMill.raw(st);
            if(plan.lines().stream().noneMatch(line->line.paper()==pulp))return WorkshopHatch.Admission.WRONG_RECIPE;
            return WorkshopHatch.collect(b,MachinePorts.Role.FEED,st,8,commit);
        }
        @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player player,InteractionHand hand,BlockHitResult h){
            if((!st.is(Items.DIRT)&&!st.is(Items.MUD)&&!PaperMill.raw(st))||player.isSecondaryUseActive())return super.useItemOn(st,s,w,p,player,hand,h);
            if(w instanceof ServerLevel l&&player instanceof ServerPlayer sp){
                var b=ProcessBuffer.get(l,p,false);if(b==null||!MachinePorts.permitted(sp,l,p)||b.isRemoved()||SignalLanes.held(l,p)||!st.isComponentsPatchEmpty()||admit(l,b,h.getDirection(),st,true)!=WorkshopHatch.Admission.OPEN)return InteractionResult.FAIL;
                if(!sp.hasInfiniteMaterials())st.shrink(1);
            }return InteractionResult.SUCCESS;
        }
    }
    public static final class Bed extends ClayWorks {
        public Bed(Properties p){super(p,BED,false);registerDefaultState(defaultBlockState().setValue(STAGE,0).setValue(RINSED,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(STAGE,RINSED);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(STAGE,0).setValue(RINSED,false),b.setValue(STAGE,0).setValue(RINSED,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(STAGE,0).setValue(RINSED,false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> peek){
            if(!s.getValue(FORMED))return s;for(var d:Direction.values()){var n=peek.apply(p.relative(d));if(!joined(s,d)||n==null)continue;
                boolean active=n.getBlock() instanceof Bed || n.getBlock() instanceof PaperMill.Wire || d==Direction.DOWN&&n.getBlock() instanceof Platen || d.getAxis().isHorizontal()&&n.getBlock() instanceof Washer&&n.getValue(FACING)==d.getOpposite();
                if(!active)s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);
            }return s;
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,0,0,16,7,16);}
    }
    public static final class Platen extends Oriented implements ProcessBuffer.Host {
        public Platen(Properties p){super(p,PLATE,false);}
        @Override public int tankCapacity(){return 0;}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),say("clay_mouth"));}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,1,0,16,16,16);}
        static void wake(ServerLevel l,BlockPos p,int ticks){var a=PowerCableBlock.loaded(l,p);if(a!=null&&a.getBlock() instanceof Platen w&&!l.getBlockTicks().hasScheduledTick(p,w))l.scheduleTick(p,w,ticks);}
        @Override protected boolean observesPlant(){return true;}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot snap){if(snap.formed())wake(l,p,2);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rng){if(ClayWashFloor.unload(l,p,s))wake(l,p,12);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player a,BlockHitResult hit){
            if(a.isSecondaryUseActive()&&MachineHints.handsEmpty(a)){
                if(w instanceof ServerLevel l&&a instanceof ServerPlayer sp&&MachinePorts.permitted(sp,l,p)){var b=ProcessBuffer.get(l,p,false);if(b!=null&&b.hatch!=null)b.hatch.collect(sp);}
                return InteractionResult.SUCCESS;
            }return super.useWithoutItem(s,w,p,a,hit);
        }
    }
    public static final class Cutter extends Oriented {
        public Cutter(Properties p){super(p,WIRE,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(1,0,1,15,10,15);}
    }
    /// The platen has one real discharge tray, not configurable machine-face slots.
    static int held(@Nullable ProcessBuffer body,Item item){
        return body==null||body.hatch==null?0:body.hatch.tray(MachinePorts.Role.PRODUCT).countItem(item);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(s.getBlock() instanceof Bed)return say("bed."+s.getValue(STAGE));
        if(s.getBlock() instanceof Platen){var b=ProcessBuffer.get(l,p,false);return say("platen",held(b,Items.CLAY),held(b,Items.CLAY_BALL),held(b,Items.PAPER));}
        var snap=VoxelPlant.read(l,p);if(!snap.formed())return snap.message();
        var core=ProcessBuffer.get(l,snap.core(),false);if(core==null)return snap.message();
        var plan=ClayWashFloor.survey(core,snap);return say("overview",plan.lines().size(),plan.lines().stream().filter(ClayWashFloor.Line::split).count(),plan.lines().stream().filter(ClayWashFloor.Line::paper).count());
    }
}
