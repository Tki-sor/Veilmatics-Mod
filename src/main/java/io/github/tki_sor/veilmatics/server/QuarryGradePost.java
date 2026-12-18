package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Two facing survey staffs give a foundation strip its width and finished
/// level. They can lean against the original pylons or a paired cross-slide.
/// One marker, two markers at different heights, or a missing rail, is not
/// a permission to perform earthworks.
public final class QuarryGradePost extends VoxelPlantBlock {
    static final String ROLE="grade_post";
    public QuarryGradePost(Properties p){super(p,WireQuarry.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    private static final Map<Direction,VoxelShape> POLE=Shapes.rotateHorizontal(Shapes.or(box(2,0,5,14,1.25,11),
        box(6,1.25,6,9.3,15.6,9.3),box(3.4,3.1,.5,12.6,4.7,9.3),box(6.3,9,4.65,9.1,14.1,6.4)));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return POLE.get(s.getValue(FACE));}
    record Bay(BlockPos first,BlockPos second,Span line){
        int grade(){return first.getY()-1;}
        boolean contains(BlockPos p){
            int y=line.start().getY()-p.getY();if(y<1||y>line.depth()||p.getY()>grade())return false;
            int x=(p.getX()-line.start().getX())*line.along().getStepX()+(p.getZ()-line.start().getZ())*line.along().getStepZ();
            return x>0&&x<=line.reach()&&line.stone(x,y).equals(p);
        }
        boolean has(BlockPos p){return first.equals(p)||second.equals(p);}
    }
    private static boolean marker(VoxelPlant.Snapshot g,BlockPos p,Direction d){var s=g.parts().get(p);return s!=null&&s.role().equals(ROLE)&&s.state().getValue(FACE)==d;}
    static Map<BlockPos,Bay> markers(VoxelPlant.Snapshot g){
        if(!g.formed()||g.count(ROLE)<2)return Map.of();var map=new HashMap<BlockPos,Bay>();var ambiguous=new HashSet<BlockPos>();
        for(var row:WireQuarry.spans(g)){
            var d=row.along();
            for(int height=0;height<row.depth();height++){
                var a=row.start().relative(d.getOpposite()).below(height);var b=row.end().relative(d).below(height);
                if(!marker(g,a,d)||!marker(g,b,d.getOpposite()))continue;
                var pair=new Bay(a,b,row);if(map.putIfAbsent(a,pair)!=null)ambiguous.add(a);if(map.putIfAbsent(b,pair)!=null)ambiguous.add(b);
            }
        }
        map.values().removeIf(b->ambiguous.contains(b.first())||ambiguous.contains(b.second()));return Map.copyOf(map);
    }
    private static boolean natural(ServerLevel l,BlockPos p,BlockState s){
        return s.getFluidState().isEmpty()&&!s.hasBlockEntity()&&s.isFaceSturdy(l,p,UP)&&
               (QuarryLedger.Stone.of(s)!=null||s.is(BlockTags.DIRT)||s.is(BlockTags.SAND)||s.is(Blocks.GRAVEL)
                ||s.is(Blocks.STONE)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.COBBLED_DEEPSLATE)||s.is(Blocks.GRASS_BLOCK)
                ||s.is(Blocks.SANDSTONE)||s.is(Blocks.RED_SANDSTONE));
    }
    static boolean safeBelow(ServerLevel l,BlockPos p,Span row){
        // Re-evaluate actual terrain at commit, not only in the original quote.
        var support=p.below();var actual=PowerCableBlock.loaded(l,support);
        return actual!=null&&natural(l,support,actual);
    }
    record Survey(List<BlockPos> cells,List<BlockPos> finished,int omitted, int level,int reach){}
    static Survey measure(ServerLevel l,Bay bay,@Nullable ServerPlayer player){
        return measure(l,bay,player,Set.of());
    }
    static Survey measure(ServerLevel l,Bay bay,@Nullable ServerPlayer player,Set<BlockPos> signedCuts){
        var cells=new ArrayList<BlockPos>();var tops=new ArrayList<BlockPos>();int skipped=0;var row=bay.line();
        for(int i=1;i<=row.reach();i++){
            var high=row.stone(i,0);int bottom=high.getY()-row.depth();boolean clear=true,grounded=false;
            var local=new ArrayList<BlockPos>();
            for(int y=high.getY();y>=bottom-1;y--){
                var q=new BlockPos(high.getX(),y,high.getZ());var s=PowerCableBlock.loaded(l,q);
                if(s==null||!l.isInWorldBounds(q)||!l.getWorldBorder().isWithinBounds(q)||player!=null&&!QuarryLedger.permitted(l,player,q)){clear=false;break;}
                if(!signedCuts.contains(q)&&(!s.isAir()||!s.getFluidState().isEmpty())){
                    if(y>bay.grade()||!natural(l,q,s)){clear=false;break;}
                    grounded=true;break;
                }
                if(y<=bay.grade()&&y>=bottom)local.add(q);
            }
            // Never deck over a shaft, cut through an overhang or infill a
            // utility trench using a pipe, full machine, or water as ground.
            if(!clear||!grounded){skipped++;continue;}
            cells.addAll(local);tops.add(new BlockPos(high.getX(),bay.grade()+1,high.getZ()));
        }
        cells.sort(QuarryBackfill.LOWEST);return new Survey(List.copyOf(cells),List.copyOf(tops),skipped,bay.grade(),row.reach());
    }
    private static final DustParticleOptions PEG_INK=new DustParticleOptions(0x77c3bc,.65f);
    static void show(ServerLevel l,ServerPlayer u,Survey s){
        for(var p:s.finished())l.sendParticles(u,PEG_INK,false,false,p.getX()+.5,p.getY()+.06,p.getZ()+.5,2,.16,.005,.16,0);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var g=VoxelPlant.read(l,p);return g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b?b.fill.post(l,b,p,null,false):text("grade_unpaired");
    }
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack item,BlockState s,Level w,BlockPos p,Player u,net.minecraft.world.InteractionHand hand,BlockHitResult hit){
        if(!QuarryEarthwork.handled(item))return super.useItemOn(item,s,w,p,u,hand,hit);
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p)){
            var g=VoxelPlant.read(l,p);
            if(g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b)return QuarryEarthwork.use(l,b,p,player,hand);
            u.sendOverlayMessage(text("grade_unpaired"));
        }return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player player,BlockHitResult hit){
        if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
        if(level instanceof ServerLevel l&&player instanceof ServerPlayer u&&MachinePorts.permitted(u,l,p)){
            var g=VoxelPlant.read(l,p);
            if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof QuarryLedger b))u.sendOverlayMessage(text("grade_unpaired"));
            else u.sendOverlayMessage(b.fill.post(l,b,p,u,u.isSecondaryUseActive()));
        }return InteractionResult.SUCCESS;
    }
}
