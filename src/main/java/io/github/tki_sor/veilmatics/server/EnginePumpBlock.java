package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

/// A plunger on a real crank throw. The valve chest can be clocked without
/// moving the rod, so the same steam engine can lift, cross-feed, or drain.
public final class EnginePumpBlock extends EngineHouseBlock{
    public static final EnumProperty<Direction> ROD=BlockStateProperties.FACING;
    public static final IntegerProperty VALVES=IntegerProperty.create("valve_index",0,3);
    public EnginePumpBlock(Properties p){super(p,"water_end",false);registerDefaultState(defaultBlockState().setValue(ROD,Direction.NORTH).setValue(VALVES,0));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(ROD,VALVES);}
    static Direction outlet(Direction rod,int index){Direction up=rod.getAxis()==Direction.Axis.Y?Direction.EAST:Direction.UP;
        Direction across=switch(rod){case NORTH->Direction.EAST;case EAST->Direction.SOUTH;case SOUTH->Direction.WEST;case WEST,UP->Direction.NORTH;case DOWN->Direction.SOUTH;};return switch(index&3){case 0->up;case 1->across;case 2->up.getOpposite();default->across.getOpposite();};}
    public static Direction discharge(BlockState s){return outlet(s.getValue(ROD),s.getValue(VALVES));}
    static boolean valve(BlockState s,Direction d){return d.getAxis()==discharge(s).getAxis();}
    @Override protected boolean admitsJoint(BlockState s,Direction d){return !valve(s,d);}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(discharge(s),Component.translatable(KEY+"discharge"));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(ROD,c.getClickedFace().getOpposite());}
    private static BlockState turn(BlockState s,Direction rod,Direction output){for(int i=0;i<4;i++)if(outlet(rod,i)==output)return s.setValue(ROD,rod).setValue(VALVES,i);throw new IllegalArgumentException("Invalid water cylinder axis");}
    @Override protected BlockState rotate(BlockState s,Rotation r){return turn(super.rotate(s,r),r.rotate(s.getValue(ROD)),r.rotate(discharge(s)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return turn(super.mirror(s,m),m.mirror(s.getValue(ROD)),m.mirror(discharge(s)));}
    private static Component side(Direction d){return Component.translatable("status.veilmatics.voxel_probe.direction."+d.getName());}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player w,BlockHitResult hit){
        if(!w.isSecondaryUseActive()||!MachineHints.handsEmpty(w))return super.useWithoutItem(s,l,p,w,hit);
        if(l instanceof ServerLevel sl&&w instanceof ServerPlayer who&&MachinePorts.permitted(who,sl,p)){var n=s.cycle(VALVES);l.setBlockAndUpdate(p,n);VoxelPlant.changed(sl,p);who.sendOverlayMessage(Component.translatable(KEY+"valves",side(discharge(n).getOpposite()),side(discharge(n))));}return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var e=EngineShaft.core(l,VoxelPlant.read(l,p));var out=discharge(s);
        return e==null?Component.translatable(KEY+"valves",side(out.getOpposite()),side(out)):Component.translatable(KEY+"water_account",side(out.getOpposite()),side(out),e.pumped,e.pumpCredit);}
}
