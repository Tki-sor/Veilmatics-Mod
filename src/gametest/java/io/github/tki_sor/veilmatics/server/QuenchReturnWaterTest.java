package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.QuenchWorksTest.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class QuenchReturnWaterTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","real_quench_water_return");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuenchReturnWaterTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));}
    static void boiler(ServerLevel l,BlockPos cable,Direction side){
        put(l,cable,POWER_CABLE.get());var p=cable.relative(side);
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,side.getOpposite()));
        var c=EnginePumpTest.bin(l,p.above());var w=EnginePumpTest.bin(l,p.relative(side));
        c.setItem(0,new ItemStack(Items.COAL));w.setItem(0,new ItemStack(Items.WATER_BUCKET));c.setChanged();w.setChanged();
    }
    static void go(GameTestHelper t){var l=t.getLevel();var a=t.absolutePos(new BlockPos(6,4,5)).above(6);var bed=a.south(2);var hook=bed.above();var tap=bed.south().east();var tank=tap.east();var g=bed.west(2);var still=g.west();var clean=still.west();
        var y=new GantryForgeTests.Yard[1];var b=new QuenchBath[1];var r=new RefluxDrive[1];var out=new Container[1];var pins=new ArrayList<ChunkPos>();
        for(int x=(a.getX()-7)>>4;x<=(a.getX()+7)>>4;x++)for(int z=(a.getZ()-7)>>4;z<=(a.getZ()+7)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,a),"loaded physical works")).thenExecute(()->{
            y[0]=GantryForgeTests.stand(l,a,false);face(l,a.south(),QUENCH_APRON.get(),NORTH);
            put(l,bed,QUENCH_TROUGH.get());put(l,bed.south(),QUENCH_TROUGH.get());face(l,tap,QUENCH_MANIFOLD.get(),EAST);face(l,hook,QUENCH_HOOK.get(),NORTH);out[0]=EnginePumpTest.bin(l,hook.north());
            EnginePumpTest.tank(l,tank,WEST);pour(l,tank,500);boiler(l,hook.above(),SOUTH);
            face(l,bed.west(),QUENCH_DRAIN.get(),WEST);face(l,bed.south().west(),QUENCH_DRAIN.get(),WEST);put(l,g,WASH_GALLERY.get());put(l,g.south(),WASH_GALLERY.get());put(l,still,REFLUX_STILL.get());
            var rs=l.getBlockState(still);MachinePorts.resolve(l,still,rs).with(MachinePorts.Role.PRODUCT,WEST).with(MachinePorts.Role.POWER,DOWN).write(l,still,rs);
            EnginePumpTest.tank(l,clean,EAST);r[0]=(RefluxDrive)l.getBlockEntity(still);b[0]=(QuenchBath)l.getBlockEntity(hook);
            var s=VoxelPlant.refresh(l,hook);t.assertTrue(s.formed()&&QuenchFloor.read(s).drains().size()==2,"two physical drains point into the same connected return gallery");
        }).thenWaitUntil(()->t.assertValueEqual(out[0].countItem(HARDENED_MANDREL.get()),1,"first actual shaft hardened")).thenExecute(()->{
            t.assertValueEqual(r[0].pendingMb(),100,"one-tier tower accepts 40% only once despite two open drains");
            t.assertTrue(b[0].spentWater()==250&&ProcessBuffer.water(l,clean)==0,"no power, no cleaned water");
            put(l,g.above(),WASH_GALLERY.get());put(l,g.above(2),WASH_GALLERY.get());
            y[0].in().setItem(0,new ItemStack(IRON_BLANK.get(),2));y[0].in().setItem(1,new ItemStack(STEEL_PLATE.get()));y[0].in().setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(out[0].countItem(HARDENED_MANDREL.get()),2,"a second real shaft passed immersion after the tower was raised")).thenExecute(()->{
            t.assertValueEqual(r[0].pendingMb(),300,"raised three-tier tower received 200 additional millibuckets, not 400");
            t.assertTrue(b[0].spentWater()==500&&b[0].spentWork()==400&&ProcessBuffer.water(l,tank)==0&&ProcessBuffer.water(l,clean)==0,"no reusing wastewater as fresh water");
            boiler(l,still.below(),NORTH);
        }).thenWaitUntil(()->t.assertValueEqual(ProcessBuffer.water(l,clean),300,"real electrical transfer into the isolated clean-water tank")).thenExecute(()->{
            t.assertTrue(r[0].pendingMb()==0&&y[0].motor(l).products()==2&&out[0].countItem(HARDENED_MANDREL.get())==2,"cleared dirty stock without duplication");
            System.out.println("QUENCH_RETURN_PASS two connected drains on a single bath, two real hot shafts, 500 mB spent + 400 J lift, 100 mB recovered at one tier and 200 mB at three. Only after separately powering the still did 300 mB clean water reach independent storage.");
            for(var c:pins)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
