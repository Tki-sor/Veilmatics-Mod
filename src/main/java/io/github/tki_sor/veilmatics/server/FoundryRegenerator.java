package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jspecify.annotations.Nullable;

/// A checker-brick hearth attached to one specific wound bath. Coal supplies
/// preheat, never electrical power or the carbon bound into a steel plate.
public final class FoundryRegenerator extends VoxelPlantBlock implements ProcessBuffer.Host {
    private static final Item[] FUEL={Items.CHARCOAL,Items.COAL};
    static final String ROLE="preheater";
    public static final BooleanProperty BANKED=BooleanProperty.create("banked");
    public FoundryRegenerator(Properties p){
        super(p,InductionHearth.FAMILY,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(BANKED,false));
    }
    @Override public int tankCapacity(){return 0;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(BANKED);
    }
    @Override protected boolean shapeChanged(BlockState old,BlockState next){return false;}
    @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(BANKED,false);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var b=ProcessBuffer.get(l,p,false);int units=b==null?0:b.blastCredit;
        var status=Component.translatable("status.veilmatics.charge_regenerator.bank",units*2);
        var pocket=b!=null&&b.hatch!=null?b.hatch.tray(MachinePorts.Role.FUEL).getItem(0):ItemStack.EMPTY;
        if(!pocket.isEmpty())status.append(" ").append(Component.translatable("status.veilmatics.charge_regenerator.staged",pocket.getHoverName()));
        return status;
    }
    /// Fuel stays on the grate until a specific bath actually pays an ore heat.
    static WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer b,Direction side,ItemStack stock,boolean commit){
        if(!stock.is(Items.COAL)&&!stock.is(Items.CHARCOAL))return WorkshopHatch.Admission.WRONG_RECIPE;
        var shape=VoxelPlant.read(l,b.getBlockPos());var part=shape.formed()?shape.parts().get(b.getBlockPos()):null;
        if(part==null||!part.exposed(side))return WorkshopHatch.Admission.WRONG_FACE;
        return WorkshopHatch.collect(b,MachinePorts.Role.FUEL,stock,1,commit);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player user,BlockHitResult hit){
        if(user.isShiftKeyDown()&&MachineHints.handsEmpty(user)){
            if(world instanceof ServerLevel l&&user instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)){
                var b=ProcessBuffer.get(l,p,false);if(b!=null&&b.hatch!=null)b.hatch.collect(actor);
            }
            return InteractionResult.SUCCESS;
        }
        return super.useWithoutItem(s,world,p,user,hit);
    }
    record Charge(ProcessBuffer wall,int before,int used,int remainder){
        HotBlast.Load effective(HotBlast.Load b){
            return new HotBlast.Load(b.column(),b.stoves(),b.material(),b.coils(),used);
        }
        boolean ready(ServerLevel l){
            return !wall.isRemoved()&&wall.blastCredit==before&&PowerCableBlock.activePosition(l,wall.getBlockPos())
                    &&l.getBlockState(wall.getBlockPos()).getBlock() instanceof FoundryRegenerator
                    && !SignalLanes.held(l,wall.getBlockPos());
        }
        void seal(){wall.blastCredit=remainder;wall.setChanged();}
        void display(ServerLevel l){
            var p=wall.getBlockPos();var s=l.getBlockState(p);
            if(!wall.isRemoved()&&s.getBlock() instanceof FoundryRegenerator && s.getValue(BANKED)!=(remainder>0))
                l.setBlock(p,s.setValue(BANKED,remainder>0),Block.UPDATE_CLIENTS);
        }
    }
    static @Nullable Charge reserve(ServerLevel l,VoxelPlant.Snapshot shape,@Nullable BlockPos p,HotBlast.Load bill,ElectricWorkshopBlock.Batch tx){
        if(p==null||!bill.inductive()||SignalLanes.held(l,p))return null;
        var part=shape.parts().get(p);
        var wall=ProcessBuffer.get(l,p,false);
        if(part==null||wall==null||wall.isRemoved()||!(wall.getBlockState().getBlock() instanceof FoundryRegenerator))return null;
        int before=wall.blastCredit, available=before,need=bill.heat();
        // Only reserve from a real container at one of this chamber's external
        // openings; two chambers facing the same chest cannot light the same coal.
        if(available<need&&wall.hatch!=null){
            var tray=wall.hatch.tray(MachinePorts.Role.FUEL);
            for(var fuel:FUEL)if(tx.sharedReserve(tray,p,fuel,-1)){available+=bill.column().castsPerFuel();break;}
        }
        if(available<need){
            fuel:for(var face:Direction.values()){
                if(!part.exposed(face))continue;
                var q=p.relative(face);
                if(!PowerCableBlock.activePosition(l,q)||!ComparatorOutput.canNotify(l,q))continue;
                var box=MechanicalPressBlock.inventory(l,q);if(box==null)continue;
                for(var fuel:FUEL){
                    if(tx.sharedReserve(box,q,fuel,-1)){
                        available+=bill.column().castsPerFuel();break fuel;
                    }
                }
            }
        }
        int used=Math.min(available,need);
        return used==0?null:new Charge(wall,before,used,available-used);
    }
}
