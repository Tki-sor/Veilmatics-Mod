package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Reusable fixture for a real, finite steam supply below either end of
/// the installed portal shaft. No fed joules or fixtures inside the press.
public final class PortalGroundSupply {
    private PortalGroundSupply(){}

    public record Site(BlockPos seat,BlockPos link,BlockPos inlet,BlockPos outlet,
                       BlockPos boiler,BlockPos engine,BlockPos fuel,BlockPos water){}

    public static Site install(ServerLevel level,BlockPos fitting,Direction outward){
        return install(level,fitting,outward,4,1);
    }

    public static Site install(ServerLevel level,BlockPos fitting,Direction outward,int rise,int batches){
        var seat=level.getBlockState(fitting);
        if(!outward.getAxis().isHorizontal()||rise<3||rise>16||batches<1||batches>27
            ||!seat.is(HALL_PRESS_ECCENTRIC.get())||seat.getValue(BlockStateProperties.HORIZONTAL_FACING)!=outward)
            throw new IllegalArgumentException("Install the actual outward shaft fitting before the floor drive");

        var inward=outward.getOpposite();
        var at=fitting.relative(outward);
        var out=fitting.relative(outward,2);
        var base=fitting.below(rise);
        var engine=base.relative(outward,3);
        var boiler=base.relative(outward,4);
        var fuel=boiler.above();
        var water=boiler.relative(outward);
        var core=engine.above();
        var pinion=core.above();
        var next=pinion.relative(inward);
        var posts=new ArrayList<BlockPos>();
        for(var p=next.above();p.getY()<out.getY();p=p.above())posts.add(p);
        var newCells=new ArrayList<>(List.of(at,out,engine,boiler,fuel,water,core,pinion,next));
        newCells.addAll(posts);
        for(var pos:newCells)
            if(!level.hasChunkAt(pos)||!level.isEmptyBlock(pos))
                throw new IllegalArgumentException("Floor drive route needs a loaded and empty cell at "+pos);

        for(var mount:List.of(engine,boiler,water)){
            var floor=mount.below();
            if(level.isEmptyBlock(floor))level.setBlockAndUpdate(floor,MILL_FLOOR.get().defaultBlockState());
        }
        level.setBlockAndUpdate(fuel,WORKS_CRATE.get().defaultBlockState());
        level.setBlockAndUpdate(water,WORKS_CRATE.get().defaultBlockState());
        ((Container)level.getBlockEntity(fuel)).setItem(0,new ItemStack(Items.COAL,batches));
        for(int i=0;i<batches;i++)
            ((Container)level.getBlockEntity(water)).setItem(i,new ItemStack(Items.WATER_BUCKET));
        level.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,inward));
        var crank=STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,inward);
        level.setBlockAndUpdate(engine,crank);
        if(!MachinePorts.resolve(level,engine,crank).with(MachinePorts.Role.SHAFT,Direction.UP).write(level,engine,crank))
            throw new IllegalStateException("The floor crank requires the real upper shaft port");
        level.setBlockAndUpdate(core,GEARBOX_INLET.get().defaultBlockState().setValue(GearCaseBlock.Port.FACING,Direction.DOWN));
        level.setBlockAndUpdate(pinion,PINION_WHEEL.get().defaultBlockState());
        level.setBlockAndUpdate(next,PINION_WHEEL.get().defaultBlockState());
        for(var p:posts)level.setBlockAndUpdate(p,LINE_SHAFT_POST.get().defaultBlockState());
        level.setBlockAndUpdate(out,GEARBOX_TAKEOFF.get().defaultBlockState().setValue(GearCaseBlock.Port.FACING,inward));
        level.setBlockAndUpdate(at,SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,outward.getAxis()));
        VoxelPlant.refresh(level,core);
        return new Site(fitting.immutable(),at,core,out,boiler,engine,fuel,water);
    }
}
