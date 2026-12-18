package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// A geometric, moonlight-paid source. Open space under an installed lens is
/// part of the machine; neither a square outline nor a water source is needed.
public class LunarSpring extends VoxelPlantBlock {
    static final String LENS="spring_lens", CUP="spring_bowl";
    public static final int DOSES=2, BASE_MB=250, EXTRA_MB=125, MAX_BOWLS=4;
    public static final BooleanProperty ACTIVE=BooleanProperty.create("active");
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public LunarSpring(Properties p){this(p,LENS);}
    protected LunarSpring(Properties p,String role){super(p,LunariumPart.FAMILY,role,false);registerDefaultState(defaultBlockState().setValue(ACTIVE,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(ACTIVE);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(ACTIVE,false),b.setValue(ACTIVE,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(ACTIVE,false);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        var shape=VoxelPlant.read(l,p);
        if(shape.formed()&&TransportBlockEntity.present(l,shape.core()) instanceof LunariumStore store){
            long until=store.springUntil(p)-l.getGameTime();if(until>0){l.scheduleTick(p,this,(int)Math.min(30,until));return;}
        }
        if(s.getValue(ACTIVE))l.setBlock(p,s.setValue(ACTIVE,false),UPDATE_CLIENTS);
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,net.minecraft.world.level.BlockGetter w,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){
        return this instanceof Bowl?BOWL_SHAPE:LENS_SHAPE;
    }
    private static final net.minecraft.world.phys.shapes.VoxelShape BOWL_SHAPE=box(0,.25,0,16,6,16);
    private static final net.minecraft.world.phys.shapes.VoxelShape LENS_SHAPE=net.minecraft.world.phys.shapes.Shapes.or(box(1,9,1,15,16,15),box(3,6,3,13,9,13));
    @Override public void animateTick(BlockState s,net.minecraft.world.level.Level l,BlockPos p,RandomSource r){
        if(!s.getValue(ACTIVE)||r.nextInt(4)!=0)return;
        if(this instanceof Bowl){
            var d=s.getValue(FACING);
            if(l.isEmptyBlock(p.relative(d)))l.addParticle(net.minecraft.core.particles.ParticleTypes.FALLING_WATER,
                    p.getX()+.5+d.getStepX()*.49,p.getY()+.24,p.getZ()+.5+d.getStepZ()*.49,d.getStepX()*.025,-.03,d.getStepZ()*.025);
        }else if(l.isEmptyBlock(p.below()))l.addParticle(net.minecraft.core.particles.ParticleTypes.FALLING_WATER,
                p.getX()+.46+r.nextFloat()*.08,p.getY()+.35,p.getZ()+.46+r.nextFloat()*.08,0,-.055,0);
    }
    public static final class Bowl extends LunarSpring {
        public Bowl(Properties p){super(p,CUP);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){
            var face=c.getClickedFace();if(!face.getAxis().isHorizontal())face=c.getHorizontalDirection();
            return defaultBlockState().setValue(FACING,face);
        }
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.spring.outlet"));}
    }
    record Run(List<BlockPos> cups,BlockPos mouth,Direction face){
        int amount(){return BASE_MB+(cups.size()-1)*EXTRA_MB;}
    }
    static boolean focus(VoxelPlant.Part p){return p.role().equals(LENS)&&p.exposed(Direction.DOWN);}
    /// Search the one vertical gap, then follow at most four real downhill
    /// spouts. Unloaded or obstructed grid positions are never substituted.
    static @Nullable Run trace(ServerLevel l,VoxelPlant.Snapshot shape,VoxelPlant.Part head){
        if(!focus(head)||SignalLanes.held(l,head.pos()))return null;
        BlockPos cup=null;
        for(int depth=1;depth<=5;depth++){
            var p=head.pos().below(depth);var s=PowerCableBlock.loaded(l,p);
            if(s==null)return null;
            if(s.getBlock() instanceof Bowl){if(depth>=2)cup=p;break;}
            if(!s.isAir())return null;
        }
        if(cup==null)return null;
        var cups=new ArrayList<BlockPos>(MAX_BOWLS);
        while(cups.size()<MAX_BOWLS){
            var part=shape.parts().get(cup);var s=PowerCableBlock.loaded(l,cup);
            if(s==null||!(s.getBlock() instanceof Bowl)||part==null||!part.exposed(Direction.UP)||SignalLanes.held(l,cup))return null;
            cups.add(cup);var side=s.getValue(FACING);
            if(!part.exposed(side))return null;
            var mouth=cup.relative(side);var front=PowerCableBlock.loaded(l,mouth);if(front==null)return null;
            if(front.isAir()){
                var down=mouth.below();var lower=PowerCableBlock.loaded(l,down);
                if(lower!=null&&lower.getBlock() instanceof Bowl){cup=down;continue;}
                if(lower!=null&&lower.getBlock() instanceof AqueductBlock)
                    return new Run(List.copyOf(cups),down,Direction.UP);
            }
            return new Run(List.copyOf(cups),mouth,side.getOpposite());
        }
        return null;
    }
    static boolean pay(ServerLevel l,VoxelPlant.Snapshot shape,VoxelPlant.Part head,LunariumStore store,
            Set<BlockPos> used,Map<BlockPos,Long> marks){
        var run=trace(l,shape,head);if(run==null||run.cups.stream().anyMatch(used::contains))return false;
        var out=FluidLine.makeup(l,run.mouth,run.face);int n=run.amount();
        var lip=run.cups.getLast();
        if(out.exhausted()||out.hot()||out.room()<n||out.openWaterHeight16(run.mouth,head.pos(),n)>lip.getY()*16+12)return false;
        try(var tx=Transaction.openRoot()){
            if(!store.spend(l,shape,DOSES,tx)||out.supply(n,tx)!=n)return false;
            tx.commit();
        }
        used.addAll(run.cups);active(l,marks,head.pos());for(var pos:run.cups)active(l,marks,pos);
        return true;
    }
    static void active(ServerLevel l,Map<BlockPos,Long> marks,BlockPos p){
        var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof LunarSpring b))return;
        marks.put(p,l.getGameTime()+22);
        if(!s.getValue(ACTIVE))l.setBlock(p,s.setValue(ACTIVE,true),UPDATE_CLIENTS);
        if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,22);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);if(!shape.formed())return shape.message();
        if(this instanceof Bowl)return Component.translatable(s.getValue(ACTIVE)?"status.veilmatics.spring.catching":"status.veilmatics.spring.idle");
        var head=shape.parts().get(p);var run=head==null?null:trace(l,shape,head);
        if(run==null)return Component.translatable("status.veilmatics.spring.path");
        if(!(TransportBlockEntity.present(l,shape.core()) instanceof LunariumStore store))return shape.message();
        var out=FluidLine.makeup(l,run.mouth,run.face);
        if(out.hot()||out.exhausted()||out.room()<run.amount()||out.openWaterHeight16(run.mouth,p,run.amount())>run.cups.getLast().getY()*16+12)return Component.translatable("status.veilmatics.spring.blocked",run.amount());
        return Component.translatable(store.reserve()<DOSES?"status.veilmatics.spring.wait":"status.veilmatics.spring.ready",run.amount(),run.cups.size());
    }
}
