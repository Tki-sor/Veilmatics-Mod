package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Paver beside an actual finished-grade stake. A stone slab stays a slab;
/// the rack does not create surfaces by painting/replacing existing terrain.
public final class QuarryPaving extends VoxelPlantBlock{
    static final String ROLE="paving_rack";static final int PRICE=200;
    public QuarryPaving(Properties p){super(p,WireQuarry.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    private static final Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(
        box(.65,0,1,3.1,7.75,15),box(12.9,0,1,15.35,7.75,15),box(3.1,1.4,1.3,12.9,3.4,14.9),
        box(1.2,6.65,11.6,14.8,8.35,14.95),box(5.95,7.7,11.5,10.05,9.1,14.45)));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACE));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text("paving_stock"));}
    private static final Set<Item> PAVERS=Set.of(Items.SMOOTH_STONE_SLAB,Items.STONE_BRICK_SLAB,Items.STONE_SLAB,Items.BRICK_SLAB,
            Items.ANDESITE_SLAB,Items.POLISHED_ANDESITE_SLAB,Items.GRANITE_SLAB,Items.POLISHED_GRANITE_SLAB,Items.DIORITE_SLAB,Items.POLISHED_DIORITE_SLAB,
            Items.DEEPSLATE_TILE_SLAB,Items.STONE_BRICKS,Items.BRICKS,Items.SMOOTH_STONE,Items.POLISHED_ANDESITE,Items.POLISHED_GRANITE,Items.POLISHED_DIORITE,Items.DEEPSLATE_TILES);
    static boolean accepts(Item i){return PAVERS.contains(i)||i==ContentRegistry.MILL_FLOOR_ITEM.get();}
    static QuarryGradePost.@Nullable Bay bay(BlockPos rack,Map<BlockPos,QuarryGradePost.Bay> pairs){
        QuarryGradePost.Bay match=null;for(var d:Direction.values()){var b=pairs.get(rack.relative(d));if(b==null)continue;
            if(match!=null&&!match.equals(b))return null;match=b;}return match;
    }
    static boolean inside(QuarryGradePost.Bay f,BlockPos q){
        if(q.getY()!=f.first().getY())return false;var r=f.line();
        int x=(q.getX()-r.start().getX())*r.along().getStepX()+(q.getZ()-r.start().getZ())*r.along().getStepZ();
        return x>0&&x<=r.reach()&&q.equals(r.stone(x,r.start().getY()-q.getY()));
    }
    record Run(List<BlockPos> cells,int protectedColumns){}
    static Run top(ServerLevel l,QuarryGradePost.Bay bay,@Nullable ServerPlayer user){
        var targets=new ArrayList<BlockPos>();int omitted=0;var line=bay.line();int drop=line.start().getY()-bay.first().getY();
        for(int x=1;x<=line.reach();x++){var q=line.stone(x,drop);boolean clear=QuarryGradePost.safeBelow(l,q,line);
            for(int y=0;clear&&y<=drop;y++){var air=line.stone(x,y);var state=PowerCableBlock.loaded(l,air);
                clear=state!=null&&state.isAir()&&state.getFluidState().isEmpty()&&l.isInWorldBounds(air)&&l.getWorldBorder().isWithinBounds(air)
                     &&(user==null||QuarryLedger.permitted(l,user,air));}
            if(clear)targets.add(q);else omitted++;
        }return new Run(List.copyOf(targets),omitted);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var g=VoxelPlant.read(l,p);
        return g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b?b.fill.pave(l,b,p,null,false):text("shape");}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult hit){
        if(!MachineHints.handsEmpty(u))return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p)){var g=VoxelPlant.read(l,p);
            player.sendOverlayMessage(g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b?
                    b.fill.pave(l,b,p,player,u.isSecondaryUseActive()):text("shape"));}
        return InteractionResult.SUCCESS;
    }
}
