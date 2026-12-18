package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FORMING_DIE_ITEM;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class PressHallBed extends VoxelPlantBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape DIE=Shapes.or(box(1,0,1,15,3.5,15),box(2,3.5,2,14,5,14),box(5,5,5,11,6.4,11));
    enum Saddle implements net.minecraft.util.StringRepresentable {
        RAW,FLAT_X,FLAT_Z,CROWN_X,CROWN_Z,ART_N,ART_E,ART_S,ART_W,ART_CROWN_N,ART_CROWN_E,ART_CROWN_S,ART_CROWN_W;
        @Override public String getSerializedName(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    static final EnumProperty<Saddle> SADDLE=EnumProperty.create("portal_saddle",Saddle.class);
    private static final java.util.Map<Direction,VoxelShape> FLAT=seat(false),CROWN=seat(true);
    private static java.util.Map<Direction,VoxelShape> seat(boolean crown){
        var fixed=Shapes.empty();
        for(var box:PortalPressFrameProfile.dieSaddle(crown))fixed=Shapes.or(fixed,Shapes.create(box.move(.5,0,.5)));
        return Shapes.rotateHorizontal(fixed.optimize());
    }
    static BlockState fitted(BlockState current,Direction.@Nullable Axis axis,boolean crown){
        var mount=axis==null?Saddle.RAW:axis==Direction.Axis.X?
            (crown?Saddle.CROWN_X:Saddle.FLAT_X):(crown?Saddle.CROWN_Z:Saddle.FLAT_Z);
        return current.setValue(SADDLE,mount);
    }
    static BlockState fittedArt(BlockState current,Direction front){
        return current.setValue(SADDLE,Saddle.valueOf("ART_"+front.name().charAt(0)));
    }
    static BlockState fittedArt(BlockState current,Direction front,boolean forming){
        return current.setValue(SADDLE,Saddle.valueOf((forming?"ART_CROWN_":"ART_")+front.name().charAt(0)));
    }
    static boolean hasFormingSaddle(BlockState state){
        var s=state.getValue(SADDLE);
        return s==Saddle.CROWN_X||s==Saddle.CROWN_Z||s.ordinal()>=Saddle.ART_CROWN_N.ordinal();
    }
    private static final class ChannelTool {
        private static final java.util.Map<Direction,VoxelShape> BY_FACE=make();
        private static java.util.Map<Direction,VoxelShape> make(){
            var s=Shapes.empty();
            for(var part:ArtPressToolBed.profile(true))s=Shapes.or(s,Shapes.create(part.box().move(.5,0,.5)));
            return Shapes.rotateHorizontal(s.optimize());
        }
    }
    private static void toolChanged(ServerLevel level,BlockPos p,PressBayEntity bed){
        var current=level.getBlockState(p);
        if(!(current.getBlock() instanceof PressHallBed))return;
        var old=current.getValue(SADDLE);
        if(old==Saddle.RAW)return;
        if(old.ordinal()>=Saddle.ART_N.ordinal()){
            var front=switch(old){
                case ART_N,ART_CROWN_N->Direction.NORTH;case ART_E,ART_CROWN_E->Direction.EAST;
                case ART_S,ART_CROWN_S->Direction.SOUTH;case ART_W,ART_CROWN_W->Direction.WEST;
                default->throw new IllegalStateException("Not a fitted cast saddle");
            };
            var next=fittedArt(current,front,bed.hasFormingDie());
            if(next!=current)level.setBlock(p,next,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            return;
        }
        var axis=old==Saddle.FLAT_X||old==Saddle.CROWN_X?Direction.Axis.X:Direction.Axis.Z;
        var next=fitted(current,axis,bed.hasFormingDie());
        if(next!=current)level.setBlock(p,next,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    public PressHallBed(Properties p){super(p,PressHallPlan.FAMILY,PressHallPlan.BED,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(SADDLE,Saddle.RAW));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,SADDLE);}
    @Override protected boolean shapeChanged(BlockState old,BlockState next){
        return super.shapeChanged(old.setValue(SADDLE,Saddle.RAW),next.setValue(SADDLE,Saddle.RAW));
    }
    @Override protected BlockState planState(BlockState st){return super.planState(st.setValue(SADDLE,Saddle.RAW));}
    @Override public BlockState formSurface(BlockState st,BlockPos pos,
            java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
        return st.getValue(FORMED)?st:st.setValue(SADDLE,Saddle.RAW);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var p=super.getStateForPlacement(c);return p==null?null:p.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved){
        // A replacement bed uses its new facing. Same-block fit/rotation,
        // on the other hand, keeps the real port choices of the existing bed.
        if(!level.getBlockState(pos).is(this))MachinePorts.removed(level,pos);
        super.affectNeighborsAfterRemoval(state,level,pos,moved);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter g,BlockPos p,CollisionContext c){
        return s.getValue(FORMED)?switch(s.getValue(SADDLE)){
            case FLAT_X->FLAT.get(Direction.NORTH);case FLAT_Z->FLAT.get(Direction.EAST);
            case CROWN_X->CROWN.get(Direction.NORTH);case CROWN_Z->CROWN.get(Direction.EAST);
            case ART_N->PortalPressSkin.art(PortalPressSkin.ArtCell.TABLE,Direction.NORTH);
            case ART_E->PortalPressSkin.art(PortalPressSkin.ArtCell.TABLE,Direction.EAST);
            case ART_S->PortalPressSkin.art(PortalPressSkin.ArtCell.TABLE,Direction.SOUTH);
            case ART_W->PortalPressSkin.art(PortalPressSkin.ArtCell.TABLE,Direction.WEST);
            case ART_CROWN_N->ChannelTool.BY_FACE.get(Direction.NORTH);
            case ART_CROWN_E->ChannelTool.BY_FACE.get(Direction.EAST);
            case ART_CROWN_S->ChannelTool.BY_FACE.get(Direction.SOUTH);
            case ART_CROWN_W->ChannelTool.BY_FACE.get(Direction.WEST);
            case RAW->DIE;
        }:DIE;
    }
    @Override protected void tick(BlockState st,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){
        super.tick(st,l,p,r);
        if(l.getBlockEntity(p) instanceof PressBayEntity bay)bay.advance(l);
    }
    @Override public PressBayEntity newBlockEntity(BlockPos pos,BlockState st){return new PressBayEntity(pos,st);}
    @Override protected @Nullable LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
        return new LayoutPort(MachinePorts.resolve(l,p,s).side(MachinePorts.Role.PRODUCT),Component.translatable("status.veilmatics.press_hall.product"));
    }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState st,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
        if(held.is(FORMING_DIE_ITEM.get())&&player.isShiftKeyDown()){
            if(l instanceof ServerLevel level&&player instanceof ServerPlayer u&&MachinePorts.permitted(u,level,p)){
                if(!(level.getBlockEntity(p) instanceof PressBayEntity bay)||!bay.fitTool(u,held))return InteractionResult.FAIL;
                toolChanged(level,p,bay);
            }return InteractionResult.SUCCESS;
        }
        if(!held.is(Items.IRON_INGOT)||!held.isComponentsPatchEmpty())return InteractionResult.PASS;
        if(l instanceof ServerLevel level && player instanceof ServerPlayer u && MachinePorts.permitted(u,level,p)){
            if(!(level.getBlockEntity(p) instanceof PressBayEntity bay)||!bay.manualLoad(u,held))return InteractionResult.FAIL;
        }return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState st,Level l,BlockPos p,Player who,BlockHitResult hit){
        if(who.isShiftKeyDown()&&MachineHints.handsEmpty(who)&&l instanceof ServerLevel level&&who instanceof ServerPlayer p1
                &&MachinePorts.permitted(p1,level,p)&&level.getBlockEntity(p) instanceof PressBayEntity bay&&bay.take(p1)){
            toolChanged(level,p,bay);return InteractionResult.SUCCESS;
        }
        return super.useWithoutItem(st,l,p,who,hit);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(!(l.getBlockEntity(p) instanceof PressBayEntity bed))return super.readStatus(l,p,s);
        var shape=VoxelPlant.read(l,p);
        if(shape.formed()){
            var ports=MachinePorts.resolve(l,p,s);
            for(var bridge:PortalPressPlan.read(shape).bridges()){
                if(bridge.stations().stream().noneMatch(station->station.die().equals(p)))continue;
                if(bed.hasFormingDie()&&!bed.job().fits(bridge.span()))
                    return Component.translatable("status.veilmatics.press_hall.portal_short_stroke",bridge.span(),bed.job().minimumSpan());
                var mouth=PressBedRoute.mouthConflict(bridge,new PressBedRoute.Die(p,ports.side(MachinePorts.Role.FEED),ports.side(MachinePorts.Role.PRODUCT)));
                if(mouth!=null)return mouth.message();
                break;
            }
        }
        return bed.status();
    }
}
