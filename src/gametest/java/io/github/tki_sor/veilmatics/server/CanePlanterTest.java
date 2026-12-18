package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CanePlanterTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","cane_planter");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanePlanterTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1100,0,true,Rotation.NONE,false,1,1,true,2)));}
    static int roots(ServerLevel l,BlockPos gate){int n=0;for(int i=1;i<=3;i++)n+=crop(l,gate.east(i));return n;}
    static void works(GameTestHelper t){var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,12,6));var reel=p.east(4);var shoe=reel.above();var box=shoe.north();var belt=shoe.east();var imported=belt.east();var motor=reel.south(2);var bank=motor.south(2);
        var chunks=new java.util.ArrayList<ChunkPos>();for(int x=(p.getX()-3)>>4;x<=(p.getX()+9)>>4;x++)for(int z=(p.getZ()-3)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        face(l,p,TERRACE_HEADGATE.get(),WEST);
        for(int i=1;i<=3;i++){bl(l,p.east(i).above(),Blocks.AIR);bl(l,p.east(i),REED_TERRACE.get());}bl(l,p.east(3).above(),Blocks.STONE);
        face(l,reel,CANE_REEL.get(),WEST);put(l,shoe,CANE_PLANTER.get().defaultBlockState().setValue(CanePlanter.MOUTH,NORTH));
        bl(l,box,Blocks.BARREL);var source=(Container)l.getBlockEntity(box);
        var named=new ItemStack(Items.SUGAR_CANE);named.set(DataComponents.CUSTOM_NAME,Component.literal("Keep for the seed archive"));source.setItem(0,named);
        source.setItem(1,new ItemStack(Items.SUGAR_CANE,2));source.setItem(2,new ItemStack(Items.STICK));
        put(l,reel.south(),SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,net.minecraft.core.Direction.Axis.Z));
        put(l,motor,ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING,NORTH));bl(l,motor.south(),POWER_CABLE.get());
        put(l,bank,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,NORTH));
        VoxelPlant.refresh(l,p);
        t.startSequence().thenExecuteAfter(30,()->{
          t.assertValueEqual(roots(l,p),0,"an empty battery cannot plant a cutting");
          t.assertTrue(source.getItem(1).getCount()==2&&source.getItem(0).has(DataComponents.CUSTOM_NAME),"no tooling, no silk or seed consumed");
          bl(l,shoe.south(),Blocks.REDSTONE_BLOCK);
          put(l,bank,l.getBlockState(bank).setValue(PowerAccumulatorBlock.CHARGE,1));
          t.assertTrue(EnergyBuffer.storeJ(l,bank,l.getBlockState(bank),4000),"actual charged test battery starts at four kilojoules");
        }).thenExecuteAfter(41,()->{
          t.assertTrue(roots(l,p)==0&&EnergyBuffer.storedJ(l,bank,l.getBlockState(bank))==4000,"a stopped shoe does not spend shaft work or seeds");bl(l,shoe.south(),Blocks.AIR);
        }).thenWaitUntil(()->{
          t.assertTrue(roots(l,p)==2&&crop(l,p.east(3))==0,"two vacant beds planted; blocked seat untouched: roots="+roots(l,p)+", blocked="+crop(l,p.east(3))+", motor="+l.getBlockState(motor).getValue(ElectricMotorBlock.WORK)+", mask="+l.getBlockState(shoe));
          t.assertTrue(source.getItem(1).isEmpty()&&source.getItem(0).has(DataComponents.CUSTOM_NAME)&&source.getItem(2).is(Items.STICK),"only the two normal cane stalks used");
        }).thenExecute(()->{
          put(l,shoe,l.getBlockState(shoe).setValue(CanePlanter.MOUTH,EAST));VoxelPlant.refresh(l,p);
          bl(l,imported,Blocks.BARREL);((Container)l.getBlockEntity(imported)).setItem(0,new ItemStack(Items.SUGAR_CANE,1));
          put(l,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST));
        }).thenWaitUntil(()->{
          t.assertTrue(((Container)l.getBlockEntity(imported)).isEmpty()&&l.getBlockState(belt).getValue(TransportBlock.OCCUPIED),"one real stalk moves to the next feed belt and holds there");
        }).thenExecuteAfter(30,()->{
          t.assertValueEqual(roots(l,p),2,"belt stock waits for a vacant, accessible seat");
          bl(l,p.east(3).above(),Blocks.AIR);
        }).thenWaitUntil(()->t.assertValueEqual(roots(l,p),3,"the third cutting enters through the re-aimed belt mouth"))
          .thenExecuteAfter(45,()->{
            t.assertTrue(!l.getBlockState(belt).getValue(TransportBlock.OCCUPIED)&&source.getItem(0).getCount()==1,"the belt was emptied without touching the named stock");
            t.assertValueEqual(l.getBlockState(motor).getValue(ElectricMotorBlock.WORK),MotorTravel.STEPS-3,"three paid cuts of shaft work, no further consumption once the row is full");
            t.assertValueEqual(EnergyBuffer.storedJ(l,bank,l.getBlockState(bank)),0,"one real 4 kJ motor start");
            t.assertTrue(!CANE_PLANTER.get().planState(l.getBlockState(shoe)).getValue(CanePlanter.WORK),"moving shoe never copied in a build plan");
            for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
            System.out.println("CANE_PLANTER_PASS realPlainStalks=3 barrel=2 belt=1 planted=3 gearTeeth=3 motorStart=4000J namedPreserved=1 blockedConsumed=0");t.succeed();
          });
    }
}
