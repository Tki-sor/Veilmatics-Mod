package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/// The compressor and fin bank belong to the waterworks, not a second phantom tank.
public class DewParts extends WaterworksBlock {
    protected DewParts(Properties p,String role){super(p,role,false);}
    public static final class Chiller extends DewParts implements PowerInlet {
        public Chiller(Properties p){super(p,"dew_chiller");}
        @Override public boolean acceptsPower(BlockState s,Direction side){return true;}
    }
    public static final class Coil extends DewParts {
        public static final BooleanProperty WET=BooleanProperty.create("wet");
        public Coil(Properties p){super(p,"dew_coil");registerDefaultState(defaultBlockState().setValue(WET,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(WET);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(WET,false),b.setValue(WET,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(WET,false);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            if(!s.getValue(WET))return;
            var store=WaterworksEntity.at(l,VoxelPlant.read(l,p));
            if(store!=null && store.dewWet(p,l.getGameTime()))l.scheduleTick(p,this,12);
            else l.setBlock(p,s.setValue(WET,false),Block.UPDATE_CLIENTS);
        }
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var plan=VoxelPlant.read(l,p);
        var owner=WaterworksEntity.at(l,plan);
        if(owner==null||!plan.formed())return super.readStatus(l,p,state);
        owner.refresh(plan);
        return owner.dewReport(p);
    }
}
