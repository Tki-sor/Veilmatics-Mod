package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Rebuild the same running core into a taller stepped furnace with two actual baths.
/// Only ingredients, coolant and generator charge are supplied; never seed products.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class VolumeFoundryTest {
    static final Identifier TEST=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"induction_foundry_rebuild");
    private static final BlockPos O=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(TEST,VolumeFoundryTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(TEST);
        e.registerTest(TEST,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEST),
            new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),590,0,true)));
    }
    private static BlockPos at(int x,int y,int z){return O.offset(x,y,z);}
    private static int work(GameTestHelper h,BlockPos p){return EnergyBuffer.storedJ(h.getLevel(),h.absolutePos(p),h.getBlockState(p));}
    private static int water(GameTestHelper h){return ProcessBuffer.water(h.getLevel(),h.absolutePos(O));}
    private static BarrelBlockEntity barrel(GameTestHelper h,BlockPos p){h.setBlock(p,Blocks.BARREL);return h.getBlockEntity(p,BarrelBlockEntity.class);}
    private static VoxelPlant.Snapshot shell(GameTestHelper h){return VoxelPlant.refresh(h.getLevel(),h.absolutePos(O));}
    private static void run(GameTestHelper h){
        h.setBlock(at(3,2,3),Blocks.AIR); // Establish a known fixture air cell before either formation.
        var burner=O.below().west();
        h.setBlock(burner, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        h.setBlock(O.below(),POWER_CABLE.get());
        for(int x=0;x<3;x++)for(int y=0;y<3;y++)for(int z=0;z<3;z++)
            if(y==0||x==0&&z==2||x==2&&z==2||y==2&&z==2)
                h.setBlock(at(x,y,z),PLANT_FRAME.get());
        h.setBlock(O,INDUCTION_HEARTH.get()); h.setBlock(at(0,1,0),CHARGE_HATCH.get());
        h.setBlock(at(2,1,0),CASTING_TAP.get());h.setBlock(at(1,1,0),MELT_CRUCIBLE.get());h.setBlock(at(1,0,0),HEARTH_WINDING.get());
        var in=barrel(h,at(0,1,-1));var out=barrel(h,at(2,1,-1));
        var s=shell(h);
        h.assertTrue(s.formed() && s.bounds().x()==3 && s.bounds().y()==3 && s.bounds().z()==3,"3x3x3 open bay did not form");
        in.setItem(0,new ItemStack(CRUSHED_COPPER.get(),4));
        var waterPort=h.getLevel().getCapability(Capabilities.Fluid.BLOCK,h.absolutePos(O),Direction.WEST);
        h.assertTrue(waterPort!=null,"No real coolant port");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(waterPort.insert(0,FluidResource.of(Fluids.WATER),1500,tx),1500,"Fill measured water");tx.commit();
        }
        h.startSequence().thenWaitUntil(()->{
            h.assertValueEqual(out.countItem(Items.COPPER_INGOT),5,"4 crushed copper => 5 cast ingots");
        }).thenExecute(()->{
            h.assertTrue(in.isEmpty() && work(h,burner)==19600 && water(h)==1250,"First charge did not pay exactly 8400J / 250mB");
            // Step past the old corner; the middle of the span is open air.
            h.setBlock(at(3,0,2),PLANT_FRAME.get());h.setBlock(at(4,0,2),PLANT_FRAME.get());
            for(int y=1;y<=4;y++) h.setBlock(at(4,y,2),PLANT_FRAME.get());
            h.setBlock(at(4,4,3),HEARTH_WINDING.get()); h.setBlock(at(4,4,4),MELT_CRUCIBLE.get());
            var expanded=shell(h);
            h.assertTrue(expanded.formed() && expanded.bounds().x()==5 && expanded.bounds().y()==5 && expanded.bounds().z()==5,"5x5x5 bent upper wing failed");
            h.assertValueEqual(expanded.count("crucible"),2,"Two actual vessels");
            h.assertTrue(!expanded.parts().containsKey(h.absolutePos(at(3,2,3))),"Unbuilt cell counted");
            h.assertTrue(h.getBlockState(at(3,2,3)).isAir(),"Scaffold changed the fixture air cell to "+h.getBlockState(at(3,2,3)));
            // Entire product bin is solidly full until the player takes a stack.
            for(int i=0;i<out.getContainerSize();i++)out.setItem(i,new ItemStack(Items.STONE,64));
            in.setItem(0,new ItemStack(IRON_PLATE.get(),8));in.setItem(1,new ItemStack(Items.CHARCOAL,2));
        }).thenExecuteAfter(32,()->{
            h.assertTrue(work(h,burner)==19600 && water(h)==1250 && in.countItem(IRON_PLATE.get())==8,"A blocked spout charged the baths");
            out.setItem(0,ItemStack.EMPTY);
        }).thenWaitUntil(()->{
            h.assertTrue(work(h,at(1,0,0))>0&&work(h,at(4,4,3))>0,"Both physical coils must receive energy: credits "+work(h,at(1,0,0))+"/"+work(h,at(4,4,3))+", generator "+work(h,burner)+", water "+water(h)+", input "+in.getItem(0)+"/"+in.getItem(1)+", output "+out.getItem(0)+", actual receivers "+h.getBlockState(at(1,0,0))+" | "+h.getBlockState(at(4,4,3))+", core "+VoxelPlant.read(h.getLevel(),h.absolutePos(O)).phase());
        }).thenExecute(()->{
            h.setBlock(at(3,0,2),Blocks.AIR); // Remove the one neck, separating the elevated crucible.
            var small=shell(h); h.assertTrue(small.formed()&&small.count("crucible")==1,"Detached top wing still contributes");
            var loose=VoxelPlant.read(h.getLevel(),h.absolutePos(at(4,4,3)));h.assertTrue(!loose.formed(),"Detached coil remained powered");
            h.setBlock(at(3,0,2),PLANT_FRAME.get());h.assertTrue(shell(h).count("crucible")==2,"Reconnect did not restore both baths");
        }).thenWaitUntil(()->{
            h.assertValueEqual(out.countItem(STEEL_PLATE.get()),8,"Two bays must produce exactly eight steel plates");
        }).thenExecute(()->{
            h.assertTrue(in.isEmpty() && work(h,burner)==5200 && water(h)==250,"Final inventory/energy/coolant did not balance");
            System.out.println("VEIL_VOLUME_FOUNDRY: same core 3x3x3->irregular 5x5x5; 4 crushed copper ->5 copper ingots (8400 J,250mB); 8 iron plates+2 charcoal->8 steel plates (14400 J,1000mB); blocked outlet idle, disconnected upper wing disarmed; 5200 J and 250mB remain");
            out.setItem(1,ItemStack.EMPTY);
            in.setItem(0,new ItemStack(CRUSHED_COPPER.get(),4));
        }).thenWaitUntil(()->{
            h.assertValueEqual(work(h,burner),0,"Remaining real charge transferred");
        }).thenExecute(()->{
            int a=work(h,at(1,0,0)), b=work(h,at(4,4,3));
            h.assertTrue(Math.max(a,b)==5200 && Math.min(a,b)==0 && water(h)==250 && in.countItem(CRUSHED_COPPER.get())==4,
                    "One supplied batch must only energize one coil; neither ore nor coolant is spent until completion");
            System.out.println("VEIL_VOLUME_RESERVATION: one remaining lot energizes exactly one coil; 5200 J paid, four copper charges and 250 mB untouched");
        }).thenSucceed();
    }
}
