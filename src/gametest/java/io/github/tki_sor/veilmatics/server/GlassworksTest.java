package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GlassworksTest{
    static Identifier id(String name){return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,name);}
    static final Identifier ID=id("glassworks_heat");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GlassworksTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),id("workshop_test"),250,0,true)));}
    static int water(ServerLevel l,BlockPos p,Direction dir,int n){
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,p,dir);if(cap==null)return 0;
        try(var tx=Transaction.openRoot()){int used=cap.insert(0,FluidResource.of(Fluids.WATER),n,tx);tx.commit();return used;}
    }
    static void place(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static int stock(ServerLevel l,BlockPos p,Item item){return l.getBlockEntity(p) instanceof Container c?c.countItem(item):-1;}
    public static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,14,3));
        var body=GlassworksLayouts.exhibit(p,5);body.cells().forEach((pos,state)->place(l,pos,state));
        var feed=body.inlet();var free=body.freeTap();var sheet=body.rollingTap();
        var coilA=body.coils().get(0);var coilB=body.coils().get(1);
        var bathA=body.baths().get(0);var bathB=body.baths().get(1);
        var shape=VoxelPlant.refresh(l,p);
        t.assertTrue(shape.formed()&&shape.parts().size()==body.cells().size()&&l.getBlockState(p.offset(2,1,2)).isAir(),"actual formed irregular metalwork with a through gallery");
        var kiln=(GlassworksEntity)l.getBlockEntity(p);
        var feedbox=feed.east();place(l,feedbox,Blocks.BARREL.defaultBlockState());
        var inventory=(Container)l.getBlockEntity(feedbox);
        inventory.setItem(0,new ItemStack(Items.SAND,8));inventory.setItem(1,new ItemStack(Items.CALCITE,2));inventory.setChanged();
        t.assertTrue(water(l,feed,NORTH,500)==0&&water(l,sheet,EAST,500)==0&&water(l,feed,EAST,1000)==1000,"only the real outward inlet accepts one bucket");
        var roll=sheet.east();place(l,roll,ANNEALING_ROLL.get().defaultBlockState().setValue(AnnealingRollBlock.FACING,EAST));
        for(var c:java.util.List.of(coilA,coilB)){
            place(l,c.north(),POWER_CABLE.get().defaultBlockState());
            var bat=c.north(2);place(l,bat,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));
            t.assertTrue(EnergyBuffer.storeJ(l,bat,l.getBlockState(bat),24000),"charge real, finite 24 kJ supply per electrode");
        }
        t.runAtTickTime(155,()->{
            int left=0;for(var c:java.util.List.of(coilA,coilB)){var a=c.north(2);left+=EnergyBuffer.storedJ(l,a,l.getBlockState(a));}
            t.assertTrue(kiln.bays()==2&&kiln.molten()==2&&left==0&&stock(l,feedbox,Items.SAND)==0&&stock(l,feedbox,Items.CALCITE)==0,
                "blocked two-bath furnace preserves both heats; baths="+kiln.bays()+" cold="+kiln.cold()+" molten="+kiln.molten()+" partialJ="+kiln.heat()+" leftJ="+left+" sand="+stock(l,feedbox,Items.SAND)+" calcite="+stock(l,feedbox,Items.CALCITE));
            t.assertTrue(ProcessBuffer.water(l,feed)==1000&&l.getBlockState(bathA).getValue(GlassworksBlock.Bath.MELT)==4&&l.getBlockState(bathB).getValue(GlassworksBlock.Bath.MELT)==4,"full live baths and unpaid rinse");
            place(l,free.west(),Blocks.BARREL.defaultBlockState());place(l,roll.east(),Blocks.BARREL.defaultBlockState());
        });
        t.runAtTickTime(195,()->{
            int glass=stock(l,free.west(),Items.GLASS), sheets=stock(l,roll.east(),SILICA_PLATE.get()),wet=ProcessBuffer.water(l,feed);
            t.assertTrue(kiln.molten()==0&&glass==4&&sheets==8&&wet==0,"one hot charge at mold, one at roller; glass="+glass+" plates="+sheets+" wet="+wet+" molten="+kiln.molten());
            t.assertTrue(l.getBlockState(bathA).getValue(GlassworksBlock.Bath.MELT)==0&&!l.getBlockState(coilA).getValue(GlassworksBlock.Electrode.LIT),"both electrode and bath settle after withdrawal");
            System.out.println("GLASSWORKS actual_cells="+shape.parts().size()+" bounds=5x5x5 open_gallery=true sand=8 calcite=2 kJ=48 held_heats=2 rinse_mB=1000 glass="+glass+" silica_plates="+sheets);
            t.succeed();
        });
    }
}
