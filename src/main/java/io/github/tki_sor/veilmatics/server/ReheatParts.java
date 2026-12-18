package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

public class ReheatParts extends VoxelPlantBlock {
    static final String K="status.veilmatics.reheat.";
    ReheatParts(Properties p,String role,boolean core){super(p,"reheat_furnace",role,core);}
    public static ReheatParts floor(Properties p){return new Bed(p,false);}
    public static ReheatParts lift(Properties p){return new Bed(p,true);}
    public static ReheatParts hood(Properties p){return new Hood(p);}
    private static final class Hood extends ReheatParts{
        Hood(Properties p){super(p,"soak_arch",false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(s.getValue(FORMED))for(var d:Direction.Plane.HORIZONTAL){var n=near.apply(p.relative(d));s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),n!=null&&n.getBlock() instanceof Hood);}
            return s;
        }
    }
    private static final class Bed extends ReheatParts{
        final boolean lift;
        Bed(Properties p,boolean lift){super(p,lift?"hearth_lift":"walking_hearth",false);this.lift=lift;}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(s.getValue(FORMED))for(var d:Direction.values()){
                if(d.getAxis().isVertical()&&!lift)continue;var n=near.apply(p.relative(d));
                s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),n!=null&&n.getBlock() instanceof Bed b&&(d.getAxis().isHorizontal()||b.lift));
            }
            return s;
        }
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){var v=VoxelPlant.read(l,p);
        return v.formed()&&v.core()!=null&&TransportBlockEntity.present(l,v.core()) instanceof WalkingHearth core?core.reading():Component.translatable(K+"form");
    }
    public static class Port extends ReheatParts{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        Port(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        public static Port firebox(Properties p){return new Port(p,"hearth_firebox",false);}
        public static Port exit(Properties p){return new Discharge(p);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACING)!=d;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){var d=c.getClickedFace();return defaultBlockState().setValue(FACING,d.getAxis().isHorizontal()?d:c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    }
    /// A replaceable physical sizing gauge. A held forging is a sample, never a
    /// consumed filter item. The default open position accepts both stock sizes.
    public static final class Discharge extends Port{
        public static final IntegerProperty GAUGE=IntegerProperty.create("caliber",0,2);
        Discharge(Properties p){super(p,"hearth_exit",false);registerDefaultState(defaultBlockState().setValue(GAUGE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(GAUGE);}
        static Component description(int gauge){return Component.translatable(K+(gauge==1?"shaft_port":gauge==2?"ring_port":"mixed_port"));}
        private static InteractionResult set(BlockState s,Level w,BlockPos p,Player who,int gauge){
            if(w instanceof ServerLevel l&&who instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)){
                if(s.getValue(GAUGE)!=gauge){l.setBlockAndUpdate(p,s.setValue(GAUGE,gauge));VoxelPlant.changed(l,p);}
                actor.sendOverlayMessage(description(gauge));
            }return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level w,BlockPos p,Player who,InteractionHand hand,BlockHitResult hit){
            var a=io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEPPED_SHAFT;
            var b=io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FORGED_RING;
            if(stack.is(a.get())||stack.is(b.get()))return set(s,w,p,who,stack.is(a.get())?1:2);
            return super.useItemOn(stack,s,w,p,who,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player who,BlockHitResult hit){
            if(who.isSecondaryUseActive()&&MachineHints.handsEmpty(who))return set(s,w,p,who,0);
            return super.useWithoutItem(s,w,p,who,hit);
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return description(s.getValue(GAUGE));}
    }
    public static final class Charger extends Port implements EnergyBuffer.Host,PowerInlet{
        public Charger(Properties p){super(p,"hearth_charger",true);}
        @Override public WalkingHearth newBlockEntity(BlockPos p,BlockState s){return new WalkingHearth(p,s);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return d!=s.getValue(FACING)&&!joined(s,d);}
        @Override protected boolean accepts(VoxelPlant.Snapshot v){return ReheatRoute.read(v)!=null;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot v){return v.formed()?null:Component.translatable(K+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot v){if(TransportBlockEntity.present(l,p) instanceof WalkingHearth h){h.bind(l,v);if(v.formed()&&!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,3);}}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){super.tick(s,l,p,r);if(s.getValue(FORMED)&&TransportBlockEntity.present(l,p) instanceof WalkingHearth h){h.step(l);l.scheduleTick(p,this,h.charges()>0?10:20);}}
    }
}
