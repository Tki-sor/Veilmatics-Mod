package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Reuses a grown substrate instead of etching away most of a copper ingot.
/// The mill's shared reservation lasts one stroke, not the whole dip: rerouting
/// a belt can stall the head but can never duplicate a blank or a copper pin.
public final class PlatingBathBlock extends MineralMillBlock {
    public static final int NUGGETS = 3, WATER_MB = ProcessWater.BUCKET_MB / 2;
    public static final int WATTS = 2000, CYCLE = 4 * Electrical.TICKS_PER_SECOND;
    public static final int WORK_J = WATTS * CYCLE / Electrical.TICKS_PER_SECOND;
    public static final int FILM = 1;
    private static final Reagent COPPER = new Reagent(Items.COPPER_NUGGET, NUGGETS);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16), Block.box(1, 3, 1, 15, 8, 15),
            Block.box(1, 8, 5, 4, 15, 12), Block.box(12, 8, 5, 15, 15, 12),
            Block.box(4, 8, 6, 12, 13, 10), Block.box(6, 3, 0, 10, 5, 1)));

    public PlatingBathBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, WATER_MB);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override boolean accepts(Item material) { return material == ContentRegistry.SILICA_PLATE.get(); }
    @Override Reagent reagent() { return COPPER; }
    @Override Cuts cuts(BlockState state, Item material) {
        return new Cuts(FILM, ContentRegistry.ETCHED_CRYSTAL.get(), 1, null, 0);
    }

    public static final int FINISHED_FILM=FILM|2;
    private static final Reagent FINE_COPPER=new Reagent(Items.COPPER_NUGGET,2);
    @Override int tooling(Level l,BlockPos pos){return RinseTrains.rinseCrate(l,pos)!=null?1:0;}
    @Override int rinse(int tooling){return tooling==1?0:super.rinse(tooling);}
    @Override Reagent reagent(ServerLevel l,BlockPos p){return tooling(l,p)==1?FINE_COPPER:COPPER;}
    @Override Cuts finish(Cuts basic,int tooling){
        return tooling==1?new Cuts(FINISHED_FILM,basic.product(),basic.count(),null,0):basic;
    }
    @Override boolean reserveSideCuts(ServerLevel l,BlockPos p,ElectricWorkshopBlock.Batch batch,Cuts cuts,int tooling){
        if(tooling!=1)return true;
        var tank=ProcessBuffer.get(l,p,false);if(tank==null)return false;
        if(tank.cleanRinse>=RinseTrains.RINSE)return true;
        var target=RinseTrains.rinseCrate(l,p);if(target==null||!ComparatorOutput.canNotify(l,target))return false;
        var box=MechanicalPressBlock.inventory(l,target);
        return box!=null&&batch.reserve(box,ContentRegistry.RINSE_CANISTER.get(),-1)&&batch.reserve(box,ContentRegistry.EMPTY_CANISTER.get(),1);
    }
    @Override boolean settle(ServerLevel l,BlockPos p,BlockState state,MachinePorts ports,int program,ElectricWorkshopBlock.Batch batch){
        if(program==FINISHED_FILM){
            var tank=ProcessBuffer.get(l,p,false);if(tank==null||RinseTrains.rinseCrate(l,p)==null)return false;
            if(tank.cleanRinse<RinseTrains.RINSE)tank.cleanRinse+=RinseTrains.DRUM;
            tank.cleanRinse-=RinseTrains.RINSE;tank.setChanged();
        }
        return super.settle(l,p,state,ports,program,batch);
    }

    /// The settling gauge already carries a percentage. Send the start of
    /// this travel span: the end is known exactly from the work buffer.
    @Override int strokeMark(int beforeJ, int endPercent) {
        return Math.clamp(beforeJ * 100 / WORK_J, 0, endPercent);
    }

    @Override void delivered(ServerLevel level, int program) { FrontierOrders.etchedCrystal(level); }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && (player.isSecondaryUseActive() || !MachinePortsMenu.open(actor, pos)))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        return Component.translatable("status.veilmatics.plating_bath.read",
                EngineeringUnits.volume(tank == null ? 0 : tank.waterMb()), tank == null ? 0 : progress(tank));
    }
}
