package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// One live pair of rolls, with its own feed, result and tailings outlets.
/// The shaft points toward the driving head. A corner or tee in the line
/// costs a real stand, not an implicit connection to a nearby machine.
public final class CrusherRollBlock extends OreCrusherBlock {
    public static final BooleanProperty ACTIVE=BooleanProperty.create("active");
    private static final VoxelShape BED=Shapes.or(Block.box(0,0,1,16,4,15), Block.box(1,4,2,15,12,14));
    private static final VoxelShape CROSS=Shapes.or(Block.box(1,0,0,15,4,16),Block.box(2,4,1,14,12,15));
    static final PlantShape TRAIN = new PlantShape(8,8,
            s -> s.getBlock() instanceof OreCrusherBlock && !(s.getBlock() instanceof CrusherRollBlock),
            CrusherRollBlock::engaged, (a,f,b) ->
            f.getAxis().isHorizontal() && (b.getValue(FACING)==f.getOpposite()
                    || a.getBlock() instanceof CrusherRollBlock && a.getValue(FACING)==f));

    // A captive extractor removes the right cylinder from its two working bearings.
    // It stays in the rack service cradle: breaking/refitting a rack never creates free parts.
    public static final BooleanProperty PULLED=BooleanProperty.create("roll_pulled");
    static boolean engaged(BlockState state){return state.getBlock() instanceof CrusherRollBlock&&!state.getValue(PULLED)&&CrusherThroat.meshFits();}
    public CrusherRollBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ACTIVE,false).setValue(PULLED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder); builder.add(ACTIVE,PULLED);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) {
        return s.getValue(FACING).getAxis()==Direction.Axis.Z ? BED : CROSS;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var attached=c.getClickedFace().getOpposite();
        if (!attached.getAxis().isHorizontal() || !(c.getLevel().getBlockState(c.getClickedPos().relative(attached)).getBlock() instanceof OreCrusherBlock))
            attached=c.getHorizontalDirection();
        return defaultBlockState().setValue(FACING,attached);
    }
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
            net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
        if(player.isShiftKeyDown()&&player.getMainHandItem().isEmpty()&&hit.getDirection()==Direction.UP){
            if(level instanceof ServerLevel live&&player instanceof net.minecraft.server.level.ServerPlayer user&&MachinePorts.permitted(user,live,pos)){
                boolean pulled=!state.getValue(PULLED);
                level.setBlockAndUpdate(pos,state.setValue(PULLED,pulled).setValue(ACTIVE,false));
                TRAIN.changed(level,pos);
                level.scheduleTick(pos,this,1);
                user.sendOverlayMessage(Component.translatable(pulled?"status.veilmatics.crusher_roll.pulled":"status.veilmatics.crusher_roll.reseated",pos.getX(),pos.getY(),pos.getZ()));
            }
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        return super.useWithoutItem(state,level,pos,player,hit);
    }
    @Override public boolean acceptsPower(BlockState state,Direction face) {return false;}
    @Override int tooling(Level l,BlockPos p) {
        if(!engaged(l.getBlockState(p)))return -1;
        var shape=TRAIN.read(l,p);
        return shape.active() && shape.owner()!=null && l instanceof ServerLevel s && MechanicalPressBlock.active(s,shape.owner())
                && !l.hasNeighborSignal(shape.owner()) ? 0 : -1;
    }
    @Override GridWork advance(ServerLevel l,BlockPos p,BlockState state,int required,int duration) {
        int stored=EnergyBuffer.storedJ(l,p,state);
        if(stored>=required)return GridWork.READY;
        var view=TRAIN.read(l,p);
        if (!view.active() || view.owner()==null || !MechanicalPressBlock.active(l,view.owner())) return GridWork.LIMITED;
        var head=view.owner(); var gear=l.getBlockState(head);
        if (!(gear.getBlock() instanceof OreCrusherBlock) || gear.getBlock() instanceof CrusherRollBlock || l.hasNeighborSignal(head)) return GridWork.LIMITED;
        var drive=ProcessBuffer.get(l,p,false); if (drive==null)return GridWork.LIMITED;
        int step=required*PowerWindow.TICKS/duration,request=Math.min(step,required-stored);
        var charge=new PowerDispatch(l,p,request,step,true);
        var side=MachinePorts.resolve(l,head,gear).side(MachinePorts.Role.POWER);
        PowerCableBlock.drawAt(l,head,gear,side,p,charge);
        int paid=charge.finish();
        if(paid<=0||drive.isRemoved()||l.getBlockState(p)!=state)return GridWork.LIMITED;
        drive.store(stored+paid);
        return stored+paid>=required?GridWork.READY:paid==request?GridWork.RUNNING:GridWork.LIMITED;
    }
    @Override void stroke(ServerLevel l,BlockPos p,BlockState s,ProcessBuffer tank,MachinePorts ports){
        super.stroke(l,p,s,tank,ports);
        if(l.getBlockState(p)==s && !tank.isRemoved()){
            boolean active=tank.mode()==ProcessBuffer.RUNNING;
            if (active!=s.getValue(ACTIVE)) l.setBlock(p,s.setValue(ACTIVE,active),Block.UPDATE_CLIENTS);
        }
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(!engaged(s))return Component.translatable("status.veilmatics.crusher_roll.pulled",p.getX(),p.getY(),p.getZ());
        var view=TRAIN.read(l,p);
        return !view.active() ? Component.translatable("status.veilmatics.crusher_roll."+ (view.status()==PlantShape.Status.TOO_LARGE?"large":"detached")) : super.readStatus(l,p,s);
    }
}
