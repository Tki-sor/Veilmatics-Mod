package io.github.tki_sor.veilmatics.server;
import java.util.Map;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
/// A passive set of forming tools driven by the press ram. There is no inventory, tick loop or second motor.
public final class FormingDieBlock extends Block {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty ACTIVE=BooleanProperty.create("active");
    private static final Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(
            box(.88,0,1.35,15.12,3.64,14.65),box(1.62,3.25,3.48,4.29,8.67,10.51),
            box(11.71,3.25,3.48,14.38,8.67,10.51),box(4.22,8.3,4.65,11.78,9.69,9.42),
            box(4.48,2.2,0,11.52,4.3,3.4),box(3.33,1.25,12.5,12.67,3.38,16)));
    public FormingDieBlock(Properties p){ super(p);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(ACTIVE,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){b.add(FACING,ACTIVE);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACING));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var dir=c.getClickedFace().getOpposite();
        if(!dir.getAxis().isHorizontal()||!(c.getLevel().getBlockState(c.getClickedPos().relative(dir)).getBlock() instanceof SwageBlock))dir=c.getHorizontalDirection();
        return defaultBlockState().setValue(FACING,dir);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.setValue(FACING,m.mirror(s.getValue(FACING)));}
    static boolean attached(BlockState s,Direction out){return s!=null&&s.getBlock() instanceof FormingDieBlock&&s.getValue(FACING)==out.getOpposite();}
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level,
                BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer actor && level instanceof ServerLevel server) {
            var inward = state.getValue(FACING);
            var origin = pos.relative(inward);
            var press = PowerCableBlock.loaded(server, origin);
            if (press != null && press.getBlock() instanceof SwageBlock && MachinePorts.permitted(actor,server,origin)) {
                var ports = MachinePorts.resolve(server,origin,press);
                if (ports.side(MachinePorts.Role.PRODUCT)==inward.getOpposite() || ports.side(MachinePorts.Role.BYPRODUCT)==inward.getOpposite()) {
                    MachinePortsMenu.open(actor,origin);
                    return net.minecraft.world.InteractionResult.SUCCESS;
                }
            }
            actor.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("status.veilmatics.forming_die.unfitted"));
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }
    static void strike(ServerLevel l,BlockPos p,Direction out){
        var s=PowerCableBlock.loaded(l,p);
        if(!attached(s,out))return;
        l.setBlock(p,s.setValue(ACTIVE,true),Block.UPDATE_CLIENTS);
        l.scheduleTick(p,s.getBlock(),4);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        if(s.getValue(ACTIVE))l.setBlock(p,s.setValue(ACTIVE,false),Block.UPDATE_CLIENTS);
    }
}
