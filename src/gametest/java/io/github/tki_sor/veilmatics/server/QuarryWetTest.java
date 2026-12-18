package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.capabilities.Capabilities;

/// A west and an east pipe feed separate shoes. The previous skewed track
/// and boiler fixtures use a different position; no far tickets or fixture state.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryWetTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_paired_wet_cut");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryWetTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),700,0,true)));}
    static int putWater(ServerLevel l,BlockPos pipe,int n){return FluidLine.fromPipe(l,pipe).supply(n,null);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,4,4));var a=p.south();var b=a.east(4);var left=a.west();var right=b.east();
        QuarryFieldTest.aim(l,p,WIRE_SAW_DRIVE.get(),WEST);QuarryFieldTest.aim(l,a,QUARRY_SHEAVE.get(),EAST);QuarryFieldTest.aim(l,b,QUARRY_SHEAVE.get(),WEST);
        for(int x=1;x<=4;x++)QuarryFieldTest.set(l,p.east(x),PLANT_FRAME.get());
        QuarryFieldTest.aim(l,left,QUARRY_WATER_BOX.get(),EAST);QuarryFieldTest.aim(l,right,QUARRY_WATER_BOX.get(),WEST);
        QuarryFieldTest.set(l,left.west(),FLUID_PIPE.get());QuarryFieldTest.set(l,right.east(),FLUID_PIPE.get());
        for(int x=1;x<=3;x++)QuarryFieldTest.set(l,a.east(x),Blocks.AIR);
        QuarryFieldTest.set(l,a.east().below(),Blocks.STONE);QuarryFieldTest.set(l,a.east(2).below(),Blocks.CLAY);QuarryFieldTest.set(l,a.east(3).below(),Blocks.DEEPSLATE);
        QuarryFieldTest.set(l,p.west(),Blocks.BARREL);var box=(Container)l.getBlockEntity(p.west());
        QuarryFieldTest.set(l,p.north(),POWER_CABLE.get());var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"stoneworker"));actor.setPos(Vec3.atCenterOf(p.above()));actor.setShiftKeyDown(true);
        var g=VoxelPlant.refresh(l,p);
        t.assertTrue(g.formed()&&QuarryCoolant.of(g,WireQuarry.spans(g).getFirst())!=null,"both cooling lips face actual wheels");
        t.assertTrue(l.getCapability(Capabilities.Fluid.BLOCK,left,EAST)==null&&l.getCapability(Capabilities.Fluid.BLOCK,left,WEST)!=null,"wheel face is an internal mouth, not a pipe connection");
        t.assertValueEqual(putWater(l,left.west(),175),175,"175 mB of finite supply enters through the west glass pipe");
        l.getBlockState(p).useWithoutItem(l,actor,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));
        t.startSequence().thenExecuteAfter(45,()->{
            t.assertTrue(ProcessBuffer.water(l,left)==175&&ProcessBuffer.water(l,right)==0&&l.getBlockState(a.east().below()).is(Blocks.STONE),"one dry wheel: no one-sided water use or mining");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),16000,"unwatered cut draws no electricity");
            t.assertValueEqual(putWater(l,right.east(),50),50,"just enough water for one complete stone");
        }).thenWaitUntil(()->t.assertTrue(box.countItem(Items.STONE)==1,"intact stone, not cobblestone")).thenExecuteAfter(30,()->{
            t.assertTrue(ProcessBuffer.water(l,left)==125&&ProcessBuffer.water(l,right)==0&&box.countItem(Items.CLAY)==0,"one paid cut on both nozzles");
            QuarryFieldTest.set(l,right,Blocks.AIR);VoxelPlant.refresh(l,p);
            t.assertTrue(l.getBlockState(a.east(2).below()).is(Blocks.CLAY),"wet order does not degrade into a dry order");
        }).thenExecuteAfter(40,()->{
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),14800,"removed nozzle does not spend towards the next cut");
            QuarryFieldTest.aim(l,right,QUARRY_WATER_BOX.get(),WEST);VoxelPlant.refresh(l,p);
            t.assertValueEqual(putWater(l,right.east(),100),100,"reconnected eastern pipe supplies the two remaining cells");
        }).thenWaitUntil(()->t.assertTrue(box.countItem(Items.DEEPSLATE)==1&&box.countItem(Items.CLAY)==1,"clay and deepslate both delivered intact")).thenExecute(()->{
            t.assertTrue(box.countItem(Items.COBBLESTONE)==0&&box.countItem(Items.CLAY_BALL)==0&&box.countItem(Items.COBBLED_DEEPSLATE)==0,"no dry drops were duplicated");
            t.assertTrue(ProcessBuffer.water(l,left)==25&&ProcessBuffer.water(l,right)==0,"300 mB actual bilateral debit");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),12000,"4000 J, same rock tariff as dry sawing");
            System.out.println("VEIL_QUARRY_WET: two actual pipe-fed shoes; no water or power lost on one dry side, removing a shoe cannot silently downgrade a signed cut; paid 300 mB and 4 kJ to quarry one whole stone, one clay block and one deepslate; retained 25 mB, no dry coproducts.");
        }).thenSucceed();
    }
}
