package io.github.tki_sor.veilmatics.server;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;

public final class WellGalleryBlock extends VoxelPlantBlock implements EntityBlock {
    static final String K="status.veilmatics.well.";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private final boolean recharge;
    public WellGalleryBlock(Properties p){this(p,false);}
    public WellGalleryBlock(Properties p,boolean recharge){super(p,"seep_well",recharge?"well_recharge":"well_head",true);this.recharge=recharge;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    public static VoxelPlantBlock screen(Properties p){return new Screen(p);}
    private static final class Screen extends VoxelPlantBlock{
        Screen(Properties p){super(p,"seep_well","well_screen",false);}
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block neighbor,net.minecraft.world.level.redstone.Orientation direction,boolean moved){
            if(w instanceof ServerLevel l&&s.getValue(FORMED)){var snap=VoxelPlant.read(l,p);if(snap.core()!=null&&TransportBlockEntity.present(l,snap.core()) instanceof WellGalleryEntity e)e.invalidate();}
            super.neighborChanged(s,w,p,neighbor,direction,moved);
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count("well_screen")>0;}
    @Override public WellGalleryEntity newBlockEntity(BlockPos p,BlockState s){return new WellGalleryEntity(p,s);}
    @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){FluidPipeBlock.refreshMachinePorts(l,p,s);}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(l.getBlockEntity(p) instanceof WellGalleryEntity e)e.invalidate();wake(l,p,2);}
    boolean recharge(){return recharge;}
    private void wake(ServerLevel l,BlockPos p,int t){if(!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,t);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(l.getBlockEntity(p) instanceof WellGalleryEntity e&&VoxelPlant.read(l,p).formed()){e.tick(l,s);wake(l,p,io.github.tki_sor.veilmatics.simulation.ScreenFlow.PERIOD);}}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(K+(recharge?"inlet":"outlet")));}
    @Override protected Component layoutHint(VoxelPlant.Snapshot s){return s.count("well_screen")==0?Component.translatable(K+"join"):null;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return l.getBlockEntity(p) instanceof WellGalleryEntity e?e.report(l):Component.translatable(K+"join");}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player user,BlockHitResult hit){
        if(!MachineHints.handsEmpty(user))return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&user instanceof ServerPlayer a&&MachinePorts.permitted(a,l,p)&&l.getBlockEntity(p) instanceof WellGalleryEntity e){
            int n=recharge||user.isSecondaryUseActive()?0:e.stroke(l,true);
            a.sendOverlayMessage(n>0?Component.translatable(K+"stroke",n,e.sump):e.report(l));
        }return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player user,InteractionHand hand,BlockHitResult hit){
        if(!ProcessBuffer.bucket(st)||!st.isComponentsPatchEmpty())return InteractionResult.PASS;
        if(!(w instanceof ServerLevel l)||!(user instanceof ServerPlayer a))return InteractionResult.SUCCESS;
        if(!MachinePorts.permitted(a,l,p)||!(l.getBlockEntity(p) instanceof WellGalleryEntity e))return InteractionResult.FAIL;
        var h=e.handle(l,hit.getDirection());return h!=null&&FluidUtil.interactWithFluidHandler(a,hand,p,h,null)?InteractionResult.SUCCESS:InteractionResult.PASS;
    }
}
