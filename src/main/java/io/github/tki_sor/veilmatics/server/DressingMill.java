package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Each table has its own stock, pattern, blade and outfeed. Framing can
/// connect them side by side, upstairs or on a return leg of the factory.
public final class DressingMill extends VoxelPlantBlock implements EntityBlock,PowerInlet{
    public static final String FAMILY="stoneworks",MOTOR="motor",TOOL="cutting_head",TABLE="worktable";
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final int CUT_J=1200,STROKE_J=400;
    static Component word(String s,Object... args){return Component.translatable("status.veilmatics.stoneworks."+s,args);}
    public DressingMill(Properties p){super(p,FAMILY,MOTOR,true);}
    @Override public DressingDrive newBlockEntity(BlockPos p,BlockState s){return new DressingDrive(p,s);}
    @Override public boolean acceptsPower(BlockState s,Direction face){return face==null||!joined(s,face);}
    public static List<BlockPos> stations(VoxelPlant.Snapshot g){
        var all=new TreeSet<>(fixed(g));for(var span:DressingBridge.discover(g))all.addAll(span.bays().values());return List.copyOf(all);
    }
    static List<BlockPos> fixed(VoxelPlant.Snapshot g){
        var result=new ArrayList<BlockPos>();for(var p:g.parts().values()){
            if(!p.role().equals(TABLE))continue;
            var saw=g.parts().get(p.pos().above());var out=p.state().getValue(FACE);
            if(saw!=null&&saw.role().equals(TOOL)&&saw.state().getValue(FACE)==out&&p.exposed(out)&&p.exposed(out.getOpposite()))result.add(p.pos());
        }
        result.sort(BlockPos::compareTo);return List.copyOf(result);
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot g){return !stations(g).isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot g){return word("layout");}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot g){if(l.getBlockEntity(p) instanceof DressingDrive b)b.rebuild(l,g);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(l.getBlockEntity(p) instanceof DressingDrive b)b.cycle(l);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var g=VoxelPlant.read(l,p);return g.formed()?word("drive",stations(g).size()):word("layout");}
    public static class Part extends VoxelPlantBlock{
        static final VoxelShape BED=Shapes.or(box(.55,0,.55,4,7.4,4),box(12,0,.55,15.45,7.4,4),box(.55,0,12,4,7.4,15.45),box(12,0,12,15.45,7.4,15.45),box(.2,6.25,.1,15.8,9.2,15.9)).optimize();
        static final Map<Direction,VoxelShape> SAW=Shapes.rotateHorizontal(Shapes.or(box(.35,11.2,.4,15.65,15.95,15.6),box(6.8,1,2.05,9.2,13.5,13.95)).optimize());
        public Part(Properties p,String role){super(p,FAMILY,role,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return role().equals(TABLE)?BED:SAW.get(s.getValue(FACE));}
    }
    public static final class Bed extends Part implements EntityBlock{
        public Bed(Properties p){super(p,TABLE);}
        @Override public DressingTable newBlockEntity(BlockPos p,BlockState s){return new DressingTable(p,s);}
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level w,BlockPos p,Player u,InteractionHand hand,BlockHitResult h){
            if(stack.isEmpty()||u.isSecondaryUseActive()||hand!=InteractionHand.MAIN_HAND)return super.useItemOn(stack,s,w,p,u,hand,h);
            if(w instanceof ServerLevel l&&u instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)&&l.getBlockEntity(p) instanceof DressingTable b)actor.sendOverlayMessage(b.program(l,stack));
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){
            if(!MachineHints.handsEmpty(u))return InteractionResult.PASS;
            if(w instanceof ServerLevel l&&u instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)&&l.getBlockEntity(p) instanceof DressingTable b)
                actor.sendOverlayMessage(u.isSecondaryUseActive()?(h.getDirection()==s.getValue(FACE)?b.release(l,actor):b.nextPattern(l)):b.status());
            return InteractionResult.SUCCESS;
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return l.getBlockEntity(p) instanceof DressingTable b?b.status():word("layout");}
    }
    static void wake(ServerLevel l,BlockPos table){var g=VoxelPlant.read(l,table);if(g.formed()&&g.core()!=null)l.scheduleTick(g.core(),DRESSING_MOTOR.get(),1);}
}
