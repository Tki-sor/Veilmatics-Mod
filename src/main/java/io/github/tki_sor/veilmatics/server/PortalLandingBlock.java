package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Track-height docking bed; the gantry, not an adjacent hopper, owns the
/// transfer into its single paid slot.
public final class PortalLandingBlock extends VoxelPlantBlock implements EntityBlock {
    public static final String ROLE="portal_landing";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LOADED=BooleanProperty.create("loaded");
    private static final String TIP="status.veilmatics.portal_landing.";
    private static final VoxelShape BODY=Shapes.or(box(1,0,1,15,2.2,15),box(3,2.2,3,13,7.5,13));
    private static final VoxelShape[] OFFERS={
            box(5,2.5,0,11,5,4),box(12,2.5,5,16,5,11),
            box(5,2.5,12,11,5,16),box(0,2.5,5,4,5,11)
    };
    public PortalLandingBlock(Properties properties) {
        super(properties,"precision",ROLE,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LOADED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> states) {
        super.createBlockStateDefinition(states);states.add(FACING,LOADED);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c) {
        var s=super.getStateForPlacement(c);
        return s==null?null:s.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState s,Rotation turn) {
        return super.rotate(s,turn).setValue(FACING,turn.rotate(s.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror turn) {
        return super.mirror(s,turn).setValue(FACING,turn.mirror(s.getValue(FACING)));
    }
    @Override protected boolean shapeChanged(BlockState before,BlockState after) {
        return super.shapeChanged(before.setValue(LOADED,false),after.setValue(LOADED,false));
    }
    @Override protected BlockState planState(BlockState s) {
        return super.planState(s).setValue(LOADED,false);
    }
    @Override public PortalLandingEntity newBlockEntity(BlockPos p,BlockState s){
        return new PortalLandingEntity(p,s);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext hit){
        int index=switch(s.getValue(FACING)){case NORTH->0;case EAST->1;case SOUTH->2;default->3;};
        return Shapes.or(BODY,OFFERS[index]);
    }
    @Override protected @Nullable LayoutPort layoutPort(BlockState s) {
        return new LayoutPort(s.getValue(FACING),Component.translatable(TIP+"port"));
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) {
        super.tick(s,l,p,r);
        if(TransportBlockEntity.present(l,p) instanceof PortalLandingEntity dock)dock.flush(l);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player actor,BlockHitResult hit){
        if(actor.isSecondaryUseActive() && MachineHints.handsEmpty(actor)
                && l instanceof ServerLevel server && actor instanceof net.minecraft.server.level.ServerPlayer who
                && MachinePorts.permitted(who,server,p)
                && TransportBlockEntity.present(server,p) instanceof PortalLandingEntity dock
                && dock.recover(who))return InteractionResult.SUCCESS;
        return super.useWithoutItem(s,l,p,actor,hit);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        if(PortalLandingEntity.exposed(level,pos)==null)return Component.translatable(TIP+"buried");
        if(TransportBlockEntity.present(level,pos) instanceof PortalLandingEntity e && e.hasParcel())
            return Component.translatable(TIP+"holding",e.parcelName());
        return Component.translatable(TIP+"clear");
    }
}
