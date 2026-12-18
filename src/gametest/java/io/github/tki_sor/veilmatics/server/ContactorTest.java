package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class ContactorTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","stock_switched_field");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ContactorTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),780,0,true)));}
    private static void feed(Container bin){bin.setItem(0,new ItemStack(COPPER_STRIP.get()));bin.setChanged();}
    private static void go(GameTestHelper t){
        var l=t.getLevel();var c=t.absolutePos(new BlockPos(7,4,6)).above(6);var pins=new ArrayList<ChunkPos>();
        for(int x=(c.getX()-6)>>4;x<=(c.getX()+7)>>4;x++)for(int z=(c.getZ()-6)>>4;z<=(c.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c)&&MechanicalPressBlock.active(l,c.south(7)),"factory area ready")).thenExecute(()->run(t,l,c,pins));
    }
    static void run(GameTestHelper t,ServerLevel l,BlockPos c,List<ChunkPos> pins){
        RotaryMachineTest.fit(l,c,RotaryHall.show(true));var a=c.offset(1,1,2);var b=c.offset(3,-2,1);var source=a.south(2);var first=FIELD_CONTACTOR.get().defaultBlockState().setValue(RotaryParts.Axial.AXIS,Axis.Y);
        l.setBlockAndUpdate(a,first);l.setBlockAndUpdate(b,first.setValue(RotaryParts.Axial.AXIS,Axis.Z));VoxelPlant.refresh(l,c);
        var plant=RotaryMachine.at(l,c);t.assertTrue(plant!=null&&plant.plan.strength()==4,"both aligned iron jaws connect to separate pole pairs");
        var stock=EnginePumpTest.bin(l,source.south());l.setBlockAndUpdate(source,STOCK_SENSOR.get().defaultBlockState().setValue(StockSensorBlock.FACING,SOUTH));
        int line=LoomPart.bit(SOUTH)|LoomPart.bit(NORTH);t.assertTrue(Conduits.set(l,a.south(),List.of(new LoomPart(1,LoomPart.Kind.SIGNAL,8,8,8,line,0,line,line,true)),false),"insulated wire between stock and field");
        var supply=RotaryMachineTest.steam(l,c.north(2),SOUTH);var floor=EngineHallTest.mill(l,c,WEST);feed(floor[0]);long[] bill={0};
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(floor[1].countItem(COPPER_WIRE.get()),2,"both field circuits power the running mill"))
        .thenExecute(()->{stock.setItem(0,new ItemStack(Items.RAW_IRON,16));stock.setChanged();})
        .thenWaitUntil(()->t.assertTrue(l.getBlockState(a).getValue(RotaryParts.Contactor.OPEN)&&plant.plan!=null&&plant.plan.strength()==2,"full stock opens only the near field; far pair still works"))
        .thenExecute(()->{t.assertTrue(!RotaryMachine.turn(l,c,WEST,3,PREVIEW).running(),"three-tooth heavy load correctly shed");feed(floor[0]);})
        .thenWaitUntil(()->t.assertValueEqual(floor[1].countItem(COPPER_WIRE.get()),4,"normal production continues from remaining pole pair"))
        .thenExecute(()->l.setBlockAndUpdate(b.east(),Blocks.REDSTONE_BLOCK.defaultBlockState()))
        .thenWaitUntil(()->t.assertTrue(plant.plan!=null&&plant.plan.strength()==0,"last contactor releases the field without dismantling its magnetic machine"))
        .thenExecute(()->{bill[0]=plant.bought();feed(floor[0]);t.assertTrue(plant.rotors().length!=0&&!FIELD_CONTACTOR.get().planState(l.getBlockState(a)).getValue(RotaryParts.Contactor.OPEN),"visible rotor and blueprint survive a factory stop; live control is not copied");})
        .thenIdle(35).thenExecute(()->{
            t.assertTrue(floor[0].countItem(COPPER_STRIP.get())==1&&floor[1].countItem(COPPER_WIRE.get())==4&&plant.bought()==bill[0],"completely released field consumes neither paid energy nor feed");
            for(int y=-2;y<=2;y++)l.setBlockAndUpdate(c.offset(0,y,2),y==0?WOUND_YOKE.get().defaultBlockState().setValue(RotaryParts.Axial.AXIS,Axis.Y):RETURN_YOKE.get().defaultBlockState());
            VoxelPlant.refresh(l,c);
        }).thenWaitUntil(()->t.assertValueEqual(floor[1].countItem(COPPER_WIRE.get()),6,"a new wound return physically routed around the open jaws resumes actual production"))
        .thenExecute(()->{t.assertTrue(plant.plan.strength()==2&&stock.countItem(Items.RAW_IRON)==16&&l.getBlockState(a).getValue(RotaryParts.Contactor.OPEN)&&l.getBlockState(b).getValue(RotaryParts.Contactor.OPEN)&&plant.shaftOut()*5==plant.bought()*4&&supply[1].countItem(Items.BUCKET)==1,"both controls remain open, all shaft work came from the real source");
            System.out.println("FIELD_CONTACTOR_PASS: real stock of 16 ore opened one of two magnetic circuits along a signal wire; light mill kept running. Both open stopped all consumption, rotor still installed. A newly routed winding restarted the mill despite both original contacts remaining open. Six copper wires; shaft "+plant.shaftOut()+" J / bought "+plant.bought()+" J.");
            for(var k:pins)l.setChunkForced(k.x(),k.z(),false);
        }).thenSucceed();
    }
    private ContactorTest(){}
}
