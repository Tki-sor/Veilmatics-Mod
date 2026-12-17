package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class SegmentedWindTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","assembled_sails");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SegmentedWindTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),260,0,true)));}
    private static void panel(ServerLevel l,BlockPos hub,int x,int y,boolean metal){
        l.setBlockAndUpdate(hub.offset(x,y,0),(metal?COPPER_VANE.get():CANVAS_VANE.get()).defaultBlockState().setValue(RidgeTurbineBlock.FACING,NORTH));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var anchor=h.absolutePos(new BlockPos(4,0,4));
        var core=new BlockPos(anchor.getX(),Math.max(l.getSeaLevel()+32,anchor.getY()+16),anchor.getZ());var hub=core.above(3).south(2);
        FillBiomeCommand.fill(l,core.offset(-10,-8,-10),core.offset(11,14,12),l.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.WINDSWEPT_HILLS));
        l.setBlockAndUpdate(core.below(),Blocks.STONE.defaultBlockState());l.setBlockAndUpdate(core,WIND_FOOT.get().defaultBlockState());
        for(int i=1;i<=3;i++)WindFarmTests.mast(l,core.above(i));
        WindFarmTests.mast(l,hub.north());l.setBlockAndUpdate(hub,SAIL_BEARING.get().defaultBlockState());
        var base=l.getBlockState(core);MachinePorts.resolve(l,core,base).with(MachinePorts.Role.POWER_OUT,EAST).write(l,core,base);
        panel(l,hub,-1,0,false);panel(l,hub,1,0,false);
        h.startSequence().thenExecuteAfter(16,()->{
            var b=(RidgeDrive)l.getBlockEntity(hub);var plan=b.profile();
            h.assertTrue(VoxelPlant.read(l,core).formed()&&plan.watts(false)==500&&plan.radius()>1.5,"Two real cloth squares share a rear-mounted shaft: "+plan);
            h.assertValueEqual(WindFarmTests.read(l,core,4000,true),plan.watts(l.isRaining())/2,"Actual elementary wind output");
            panel(l,hub,-2,0,false);panel(l,hub,2,0,false);panel(l,hub,2,1,true);panel(l,hub,-2,-1,true);
        }).thenExecuteAfter(15,()->{
            var b=(RidgeDrive)l.getBlockEntity(hub);var plan=b.profile();int w=plan.watts(l.isRaining());
            h.assertTrue(plan.balanced()&&plan.watts(false)==1800&&Long.bitCount(plan.cloth())==4&&Long.bitCount(plan.louvers())==2,"Five-wide swept profile and actual real mass: "+plan);
            h.assertValueEqual(WindFarmTests.read(l,core,4000,true),w/2,"Ledger counts only installed canvas and copper");
            l.removeBlock(hub.offset(-2,-1,0),false);
        }).thenExecuteAfter(15,()->{
            h.assertValueEqual(RidgeTurbineBlock.phase(l,hub,l.getBlockState(hub)),RidgeTurbineBlock.Phase.UNBALANCED,"Unbalanced foil cannot spin");
            h.assertValueEqual(WindFarmTests.read(l,core,4000,true),0,"No phantom output after dropping a louvre");
            panel(l,hub,-2,-1,true);l.setBlockAndUpdate(hub.south().above(2),Blocks.STONE.defaultBlockState());
        }).thenExecuteAfter(15,()->{
            h.assertValueEqual(RidgeTurbineBlock.phase(l,hub,l.getBlockState(hub)),RidgeTurbineBlock.Phase.BLOCKED_SWEEP,"Real obstruction inside clear-air disk");
            h.assertValueEqual(WindFarmTests.read(l,core,4000,true),0,"Obstructed wind rig provides no power");
            l.removeBlock(hub.south().above(2),false);
            l.removeBlock(hub.offset(-2,-1,0),false);
            panel(l,hub,3,0,false);panel(l,hub,-3,0,false);
            var trim=ROTOR_WEIGHT.get().defaultBlockState().setValue(RidgeTurbineBlock.FACING,NORTH);
            l.setBlockAndUpdate(hub.offset(-1,-1,0),trim);l.setBlockAndUpdate(hub.offset(-3,-1,0),trim);
        }).thenExecuteAfter(15,()->{
            var profile=((RidgeDrive)l.getBlockEntity(hub)).profile();
            h.assertTrue(profile.balanced()&&profile.watts(false)==1900&&Long.bitCount(profile.trim())==2,"Asymmetric seven-wide wing uses real inert counterweights: "+profile);
            h.assertValueEqual(WindFarmTests.read(l,core,4000,false),profile.watts(l.isRaining())/2,"Two counterweights balance the load but add zero watts");
            var mill=core.east();l.setBlockAndUpdate(mill,WIRE_MILL.get().defaultBlockState());
            var state=l.getBlockState(mill);MachinePorts.resolve(l,mill,state).with(MachinePorts.Role.POWER,WEST).write(l,mill,state);
            l.setBlockAndUpdate(mill.south(),Blocks.BARREL.defaultBlockState());l.setBlockAndUpdate(mill.north(),Blocks.BARREL.defaultBlockState());
            ((Container)l.getBlockEntity(mill.south())).setItem(0,new ItemStack(COPPER_STRIP.get(),4));
        }).thenExecuteAfter(100,()->{
            var mill=core.east();var out=(Container)l.getBlockEntity(mill.north());
            h.assertTrue(((Container)l.getBlockEntity(mill.south())).isEmpty()&&out.countItem(COPPER_WIRE.get())==8,"Only the assembled wind rotor powers the actual wire mill: "+out.countItem(COPPER_WIRE.get()));
            System.out.println("ASSEMBLED_SAIL_PASS player placed 2 canvas, then 4 canvas + 2 copper louvres; 3-wide to bent 5-wide; real clear-weather nameplate 500 W to 1800 W, mass imbalance and swept obstruction both stopped output; seven-wide non-mirror wing balanced by 2 actual inert weights, 6 cloth plus just 1 copper louver give 1900 W; four strips became eight wires with no other source");
        }).thenSucceed();
    }
}
