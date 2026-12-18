package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The etching room has no size template. Each installed bench must meet
/// a real opposing pair of aimed poles across one of its perpendicular axes.
public class ResonantEtchBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    public static final EnumProperty<Direction> INPUT=EnumProperty.create("input",Direction.class);
    public static final BooleanProperty ACTIVE=BooleanProperty.create("active");
    public static final int DOSES=MoonCycle.CAPACITY/4;
    public static final int STROKES=4;
    static final String TEXT="status.veilmatics.resonant_etch.";
    static final String BED="resonance_bed", POLE="resonance_pole", RELAY="resonance_relay";

    private static final VoxelShape TABLE=Shapes.or(box(1,0,2,4.5,1.5,14),box(11.5,0,2,15,1.5,14),
        box(1.7,1.5,3.1,4.5,11.4,12.9),box(11.5,1.5,3.1,14.4,11.4,12.9),
        box(4,2.2,3.3,12,7.8,12.7));
    private static final VoxelShape PRISM=Shapes.or(box(3,3,4,13,13,14),box(5,5,0,11,11,5));
    private static final java.util.Map<Direction,VoxelShape> PRISMS=Shapes.rotateAll(PRISM);

    private ResonantEtchBlock(Properties props,String role){
        super(props,LunariumPart.FAMILY,role,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(ACTIVE,false));
    }
    public static final class Bed extends ResonantEtchBlock implements EntityBlock {
        public Bed(Properties props){super(props,BED);}
        @Override public ResonantEtchWork newBlockEntity(BlockPos p,BlockState s){return new ResonantEtchWork(p,s);}
        @Override protected LayoutPort layoutPort(BlockState s){
            return new LayoutPort(s.getValue(FACING),Component.translatable(TEXT+"output"));
        }
    }
    public static final class Pole extends ResonantEtchBlock {
        public Pole(Properties props){super(props,POLE);}
    }
    /// Inward and outward apertures are independently installed in real space.
    /// The relay carries at most one path and does not store or generate light.
    public static final class Relay extends ResonantEtchBlock {
        private static final VoxelShape HUB=box(3.5,3.5,3.5,12.5,12.5,12.5);
        private static final java.util.Map<Direction,VoxelShape> SOCKETS=Shapes.rotateAll(box(5,5,0,11,11,4));
        public Relay(Properties props){
            super(props,RELAY);
            registerDefaultState(defaultBlockState().setValue(INPUT,Direction.SOUTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(INPUT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
            return defaultBlockState().setValue(FACING,ctx.getClickedFace()).setValue(INPUT,ctx.getClickedFace().getOpposite());
        }
        @Override protected BlockState rotate(BlockState s,Rotation r){
            return super.rotate(s,r).setValue(INPUT,r.rotate(s.getValue(INPUT)));
        }
        @Override protected BlockState mirror(BlockState s,Mirror r){
            return super.mirror(s,r).setValue(INPUT,r.mirror(s.getValue(INPUT)));
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext c){
            return Shapes.or(HUB,SOCKETS.get(s.getValue(INPUT)),SOCKETS.get(s.getValue(FACING)));
        }
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){
            return new LayoutPort(s.getValue(FACING),Component.translatable(TEXT+"relay_out"));
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player player,BlockHitResult hit){
            if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
            if(!(level instanceof ServerLevel server)||!(player instanceof net.minecraft.server.level.ServerPlayer actor))return InteractionResult.SUCCESS;
            if(!MachinePorts.permitted(actor,server,p)||!PortReadout.allowedSight(actor,p))
                return InteractionResult.FAIL;
            var in=s.getValue(INPUT);var out=s.getValue(FACING);var face=hit.getDirection();
            if(player.isSecondaryUseActive()){
                if(face==out)out=in;
                in=face;
            }else{
                if(face==in)in=out;
                out=face;
            }
            var rotated=s.setValue(INPUT,in).setValue(FACING,out);
            if(s!=rotated){
                rotated=rotated.setValue(ACTIVE,false);
                if(!level.setBlock(p,rotated,UPDATE_ALL))return InteractionResult.FAIL;
            }
            player.sendOverlayMessage(readStatus(server,p,rotated));
            return InteractionResult.SUCCESS;
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var setup=Component.translatable(TEXT+"relay_state",PrismMirrorBlock.side(s.getValue(INPUT)),
                    PrismMirrorBlock.side(s.getValue(FACING)));
            return setup.append(" · ").append(super.readStatus(l,p,s));
        }
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FACING,ACTIVE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        var face=ctx.getClickedFace();
        return defaultBlockState().setValue(FACING,this instanceof Pole?face.getOpposite():face);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(ACTIVE,false),b.setValue(ACTIVE,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(ACTIVE,false);}
    @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
        return s.getValue(FORMED)?s:s.setValue(ACTIVE,false);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){
        return this instanceof Bed?TABLE:PRISMS.get(s.getValue(FACING));
    }
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return getShape(s,w,p,c);}
    record Rig(BlockPos bed,Direction out,List<BlockPos> positions){}

    /// Walk backwards from the workpiece. Each physically joined prism's
    /// output must point here; follow its separate input until an aimed pole.
    /// A closed ring or two traces sharing the same installed optic are inert.
    private static @Nullable List<BlockPos> aimed(VoxelPlant.Snapshot s,VoxelPlant.Part bed,Direction face){
        var list=new ArrayList<BlockPos>();
        Set<BlockPos> visited=new HashSet<>();
        visited.add(bed.pos());
        var at=bed;
        while(!at.exposed(face)){
            var next=at.pos().relative(face);
            if(!visited.add(next))return null;
            var part=s.parts().get(next);
            if(part==null)return null;
            var state=part.state();
            if(!(state.getBlock() instanceof Pole||state.getBlock() instanceof Relay)
                    ||state.getValue(FACING)!=face.getOpposite())return null;
            list.add(next);
            if(state.getBlock() instanceof Pole)return list;
            var input=state.getValue(INPUT);
            if(input==state.getValue(FACING))return null;
            face=input;
            at=part;
        }
        return null;
    }
    private static @Nullable Rig find(VoxelPlant.Snapshot s,VoxelPlant.Part bed){
        if(!(bed.state().getBlock() instanceof Bed))return null;
        var out=bed.state().getValue(FACING);
        if(!bed.exposed(out)||!bed.exposed(out.getOpposite()))return null;
        for(var axis:Direction.Axis.values()){
            if(axis==out.getAxis())continue;
            var face=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
            var a=aimed(s,bed,face);var b=aimed(s,bed,face.getOpposite());
            if(a!=null&&b!=null&&java.util.Collections.disjoint(a,b)){
                var cells=new ArrayList<BlockPos>(1+a.size()+b.size());
                cells.add(bed.pos());cells.addAll(a);cells.addAll(b);
                return new Rig(bed.pos(),out,List.copyOf(cells));
            }
        }
        return null;
    }
    static boolean found(VoxelPlant.Snapshot s){return s.parts().values().stream().anyMatch(p->find(s,p)!=null);}
    static List<Rig> bind(VoxelPlant.Snapshot s){
        var result=new ArrayList<Rig>();
        for(var part:s.parts().values()){
            var binding=find(s,part);
            if(binding!=null)result.add(binding);
        }
        result.sort(Comparator.comparingLong(r->r.bed().asLong()));
        // Separate benches may still run together; a physical aperture is
        // never claimed twice even if a future fitting has more exits.
        Set<BlockPos> used=new HashSet<>();
        result.removeIf(rig->{
            if(rig.positions().stream().anyMatch(used::contains))return true;
            used.addAll(rig.positions());return false;
        });
        return List.copyOf(result);
    }
    static void light(ServerLevel l,BlockPos p,boolean active){
        var s=PowerCableBlock.loaded(l,p);
        if(s!=null&&s.getBlock() instanceof ResonantEtchBlock&&s.getValue(ACTIVE)!=active)
            l.setBlock(p,s.setValue(ACTIVE,active),UPDATE_CLIENTS);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed())return shape.message();
        for(var r:bind(shape))if(r.positions().contains(p)&&l.getBlockEntity(r.bed()) instanceof ResonantEtchWork work)
            return Component.translatable(TEXT+"work",work.progress(),STROKES,DOSES)
                    .append(" · ").append(Component.translatable(TEXT+"tray",work.steelInTray(),work.etchedInTray()));
        return Component.translatable(TEXT+"unpaired");
    }
}
