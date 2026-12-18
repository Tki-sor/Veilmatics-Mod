package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class GreenhouseTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","folded_greenhouse");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GreenhouseTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1900,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,11,7));var inlet=p.west();
        var a=p.east();var b=a.east();var c=b.south();var g=b.east(1).above(3);var drain=g.east();
        var lamp=p.above(3);var power=lamp.west(2);var seed=new ItemStack(Items.SUGAR_CANE,3);
        var chunks=new ArrayList<ChunkPos>();for(int x=(p.getX()-4)>>4;x<=(p.getX()+7)>>4;x++)for(int z=(p.getZ()-4)>>4;z<=(p.getZ()+4)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.setTime(18000);src(l,inlet,EAST);face(l,p,TERRACE_HEADGATE.get(),WEST);
        for(var pos:new BlockPos[]{a,b,c}){for(int i=1;i<15;i++)bl(l,pos.above(i),Blocks.AIR);bl(l,pos,REED_TERRACE.get());t.assertTrue(ReedTerrace.Bed.plant(l,pos,seed,false),"real cane planted");}
        bl(l,p.above(),PLANT_FRAME.get());bl(l,p.above(2),PLANT_FRAME.get());face(l,lamp,NURSERY_LAMP.get(),EAST);
        face(l,a.above(3),NURSERY_GLAZING.get(),EAST);face(l,b.above(3),NURSERY_GLAZING.get(),EAST);
        // The blind corner has a real glass roof, yet is not on the lamp's rail.
        face(l,c.above(3),NURSERY_GLAZING.get(),NORTH);face(l,g,CONDENSATE_GUTTER.get(),EAST);
        src(l,drain,EAST);bl(l,lamp.west(),POWER_CABLE.get());bl(l,b.above(),Blocks.STONE);
        VoxelPlant.refresh(l,p);t.assertTrue(VoxelPlant.read(l,p).formed(),"real L-shaped roof formed");
        t.assertValueEqual(fund(l,inlet,WEST,450),450,"finite water paid at real aqueduct");
        t.startSequence().thenExecuteAfter(120,()->{
            t.assertTrue(crop(l,a)==1&&crop(l,b)==1&&crop(l,c)==1,"dark plants do not grow without power");
            t.assertValueEqual(AqueductCell.at(l,inlet).stored(),450,"failed lighting leaves paid water in the canal");
            put(l,power,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST).setValue(PowerAccumulatorBlock.CHARGE,1));
            t.assertTrue(EnergyBuffer.storeJ(l,power,l.getBlockState(power),4000),"a finite, measured 4 kJ field battery");
        }).thenWaitUntil(()->{
            t.assertValueEqual(crop(l,a),4,"one unobstructed rail bed ripens by actual lamp power");
            t.assertTrue(crop(l,b)==1&&crop(l,c)==1,"interior ceiling obstruction and corner without light both stay dormant");
            t.assertValueEqual(AqueductCell.at(l,drain).stored(),30,"three paid irrigations recovered 30 mB");
            t.assertValueEqual(EnergyBuffer.storedJ(l,power,l.getBlockState(power)),2800,"3 x 400 J consumed");
        }).thenExecute(()->bl(l,b.above(),Blocks.AIR)).thenWaitUntil(()->{
            t.assertValueEqual(crop(l,b),4,"removing only the interior obstacle reaches the second bed");
            t.assertValueEqual(AqueductCell.at(l,inlet).stored(),150,"six growth stages cost 300 mB");
            t.assertValueEqual(AqueductCell.at(l,drain).stored(),60,"all recovered water exists in a real receiving channel");
            t.assertValueEqual(EnergyBuffer.storedJ(l,power,l.getBlockState(power)),1600,"only six paid night uses");
        }).thenExecute(()->{t.setTime(6000);face(l,g,CONDENSATE_GUTTER.get(),SOUTH);}).thenWaitUntil(()->{
            t.assertValueEqual(crop(l,c),4,"the unlit corner can use daylight through the actual glazing");
        }).thenExecute(()->{
            t.assertValueEqual(EnergyBuffer.storedJ(l,power,l.getBlockState(power)),1600,"sun uses no night power");
            t.assertValueEqual(AqueductCell.at(l,inlet).stored(),0,"daytime growth still paid 150 mB");
            t.assertValueEqual(AqueductCell.at(l,drain).stored(),60,"turning the outlet leaves its 60 mB in the receiving channel");
            t.assertTrue(!NURSERY_LAMP.get().planState(l.getBlockState(lamp).setValue(NurseryRoof.LIT,true)).getValue(NurseryRoof.LIT),"a blueprint does not copy a running lamp");
            for(var ch:chunks)l.setChunkForced(ch.x(),ch.z(),false);
            System.out.println("GREENHOUSE_PASS L-shaped roof: 3 beds, dark=6 growth windows/2400J/300mB, one blind corner by daylight=3 windows/0J/150mB; actual gutter recovered 60mB without destroying any channel inventory; blocked beds spent 0");t.succeed();
        });
    }
}
