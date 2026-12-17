package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One physical farm in two stages. Both the lower outlet and individual turbines
/// must commission against the same per-rotor ledger. There is no precharged storage.
@EventBusSubscriber(modid="veilmatics")
public final class WindFarmTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","ridge_wind_farm");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,WindFarmTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),180,0,true)));}
    static void mast(ServerLevel l,BlockPos pos){l.setBlockAndUpdate(pos,WIND_MAST.get().defaultBlockState());}
    static void head(ServerLevel l,BlockPos pos,boolean broad){l.setBlockAndUpdate(pos,
            (broad?FOLDWING_TURBINE.get():RIDGE_TURBINE.get()).defaultBlockState().setValue(RidgeTurbineBlock.FACING,EAST));}
    static void frame(ServerLevel l,BlockPos pos){l.setBlockAndUpdate(pos,
            BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("veilmatics","plant_frame")).defaultBlockState());}
    static int read(ServerLevel l,BlockPos outlet,int ask,boolean pay){return PowerCableBlock.transfer(l,outlet.east(),WEST,ask,4000,pay);}
    private static void run(GameTestHelper h){
        var l=h.getLevel();
        var ground=h.absolutePos(new BlockPos(4,0,4));var core=new BlockPos(ground.getX(),Math.max(l.getSeaLevel()+31,ground.getY()+16),ground.getZ());
        var one=core.offset(2,2,0);var two=core.offset(4,4,4);var old=core.offset(0,4,-4);
        FillBiomeCommand.fill(l,core.offset(-12,-8,-15),core.offset(14,14,14),l.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.WINDSWEPT_HILLS));
        l.setBlockAndUpdate(core.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(core,WIND_FOOT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,NORTH));
        // Sparse footprint keeps the eastern side of the switchboard available
        // to its actual cable. Cantilever away from the grounded cabinet at y+1.
        mast(l,core.above());mast(l,core.offset(1,1,0));mast(l,one.below());head(l,one,false);
        mast(l,core.south());frame(l,core.south(2));
        var w=l.getBlockState(core);MachinePorts.resolve(l,core,w).with(MachinePorts.Role.POWER_OUT,EAST).write(l,core,w);
        var oldShaft=SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,net.minecraft.core.Direction.Axis.Y);
        l.setBlockAndUpdate(old.below(3),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(old.below(2),oldShaft);l.setBlockAndUpdate(old.below(),oldShaft);head(l,old,false);
        h.startSequence().thenExecuteAfter(15,()->{
            var shape=VoxelPlant.read(l,core);
            h.assertTrue(shape.formed() && shape.bounds().x()==3&&shape.bounds().y()==3&&shape.bounds().z()==3
                         && shape.parts().size()==7,"Small, open 3 x 3 x 3 windworks: "+shape);
            h.assertTrue(l.getBlockState(core.above()).getValue(VoxelPlantBlock.FORMED),"The bare truss took its joined model");
            h.assertTrue(RidgeTurbineBlock.canDraw(l,old,EAST),"Legacy twin-shaft tower still works without a switchboard: "+RidgeTurbineBlock.phase(l,old,l.getBlockState(old))+" biome="+l.getBiome(old)+" active="+PowerCableBlock.activePosition(l,old)+" y="+old.getY()+" open="+l.getBlockState(old.above())+" sky="+SkyExposure.above(l,old)+" skylit="+l.dimensionType().hasSkyLight());
            int budget=Electrical.windStepJ(l.getGameTime(),l.isRaining(),false);
            h.assertValueEqual(read(l,core,4000,false),budget,"One working turbine in the small layout");
            h.assertValueEqual(read(l,core,budget/2,true),budget/2,"Partial ground draw");
            h.assertValueEqual(read(l,one,4000,true),budget-budget/2,"Head supplies only the remainder");
            h.assertValueEqual(read(l,core,4000,true),0,"Two outlets cannot double output");
            frame(l,core.offset(1,0,2));mast(l,core.offset(1,0,3));frame(l,core.offset(2,0,3));mast(l,core.offset(3,0,3));
            mast(l,core.offset(4,0,3));frame(l,core.offset(4,0,4));mast(l,core.offset(4,1,4));frame(l,core.offset(4,2,4));mast(l,two.below());head(l,two,true);
        }).thenExecuteAfter(15,()->{
            var shape=VoxelPlant.read(l,core);
            h.assertTrue(shape.formed()&&shape.bounds().x()==5&&shape.bounds().y()==5&&shape.bounds().z()==5
                &&shape.parts().size()==17 && l.isEmptyBlock(core.offset(2,2,2)),"Asymmetric 5 x 5 x 5, center stays open");
            int total=Electrical.windStepJ(l.getGameTime(),l.isRaining(),false)+Electrical.windStepJ(l.getGameTime(),l.isRaining(),true);
            h.assertValueEqual(read(l,core,4000,true),total,"Mixed swept heads deliver their full combined native power");
            h.assertValueEqual(read(l,two,4000,true),0,"No second bill from the wing tip");
            l.removeBlock(core.offset(2,0,3),false);
            h.assertValueEqual(WindFarm.heads(l,core).size(),1,"Real gap disconnects only the outer wing");
            h.assertTrue(!WindFarm.seated(l,two),"Detached wing cannot produce on its own");
            frame(l,core.offset(2,0,3));l.setBlockAndUpdate(two.above(),Blocks.STONE.defaultBlockState());
        }).thenExecuteAfter(12,()->{
            int basic=Electrical.windStepJ(l.getGameTime(),l.isRaining(),false);
            h.assertValueEqual(read(l,core,4000,true),basic,"The covered wing contributes nothing; the uncovered one remains useful");
            h.assertTrue(WindFarm.heads(l,core).size()==2,"Both real heads retained");
            // Replace the test meter with a player's wire mill. No shaft, boiler,
            // test tick or seed joules: the surviving wind head has to do the work.
            var mill=core.east();
            l.setBlockAndUpdate(mill,WIRE_MILL.get().defaultBlockState());
            var state=l.getBlockState(mill);
            h.assertTrue(MachinePorts.resolve(l,mill,state).with(MachinePorts.Role.POWER,WEST).write(l,mill,state),"wire mill input to real switchboard");
            l.setBlockAndUpdate(mill.south(),Blocks.BARREL.defaultBlockState());
            l.setBlockAndUpdate(mill.north(),Blocks.BARREL.defaultBlockState());
            ((Container)l.getBlockEntity(mill.south())).setItem(0,new ItemStack(COPPER_STRIP.get(),2));
        }).thenExecuteAfter(85,()->{
            var mill=core.east();var out=(Container)l.getBlockEntity(mill.north());
            h.assertTrue(((Container)l.getBlockEntity(mill.south())).isEmpty() && out.countItem(COPPER_WIRE.get())==4,
                    "Single unobstructed ridge rotor powered two strips into four real copper wires; output="+out.countItem(COPPER_WIRE.get()));
            System.out.println("RIDGE_WIND_FARM_PASS 3x3x3/7 to asymmetric 5x5x5/17; narrow+folding heads; independent sweep; top/ground share real paid power; two copper strips became four wires with no other source; legacy passed");
        }).thenSucceed();
    }
}
