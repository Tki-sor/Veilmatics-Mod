package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class WalkingHearthLiftTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","tiered_forging_furnace");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,WalkingHearthLiftTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1250,0,true)));}
    private static int quote(ReheatRoute.Path p,int kind){
        var stops=p.way();int bill=0,lifts=0;
        for(int j=1;j<stops.size();j++){var from=stops.get(j-1).seat();var to=stops.get(j).seat();
            if(to.getY()>from.getY())lifts++;bill+=WalkingHearth.workBetween(kind,from,to);}
        if(lifts!=2)throw new IllegalStateException("expected two real lifts; found "+lifts);
        int geometric=(stops.size()-1)*kind*200+2*kind*200;if(bill!=geometric)throw new IllegalStateException("incorrect surcharge: "+bill+" vs "+geometric);
        return bill;
    }
    static void go(GameTestHelper t){
        var l=t.getLevel();var c=t.absolutePos(new BlockPos(3,4,4)).above(6);var b=c.offset(7,2,2);var hook=b.above();var hole=c.offset(3,1,1);
        var pins=new ArrayList<ChunkPos>();for(int x=(c.getX()-7)>>4;x<=(c.getX()+13)>>4;x++)for(int z=(c.getZ()-6)>>4;z<=(c.getZ()+11)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var machine=new WalkingHearth[1];var q=new QuenchBath[1];var src=new Container[1];var sink=new Container[1];var bills=new int[2];
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c),"both ends loaded")).thenExecute(()->{
            var exhibit=ReheatPlan.show(true,true);exhibit.skin().forEach((p,s)->{if(!c.offset(p).equals(hole))l.setBlockAndUpdate(c.offset(p),s);});
            src[0]=EnginePumpTest.bin(l,c.north());src[0].setItem(0,new ItemStack(FORGED_RING.get()));src[0].setItem(1,new ItemStack(STEPPED_SHAFT.get()));src[0].setChanged();
            var fuel=EnginePumpTest.bin(l,c.south(4));fuel.setItem(0,new ItemStack(Items.CHARCOAL));fuel.setChanged();
            for(int x=0;x<2;x++)for(int z=0;z<2;z++)QuenchWorksTest.put(l,b.offset(x,0,z),QUENCH_TROUGH.get());
            QuenchWorksTest.face(l,b.west(),QUENCH_APRON.get(),WEST);QuenchWorksTest.face(l,b.south(2),QUENCH_MANIFOLD.get(),SOUTH);
            var p=b.south(3);EnginePumpTest.tank(l,p,WEST);QuenchWorksTest.pour(l,p,1250);var st=l.getBlockState(p);MachinePorts.resolve(l,p,st).with(MachinePorts.Role.WATER,NORTH).write(l,p,st);
            QuenchWorksTest.face(l,hook,QUENCH_HOOK.get(),NORTH);sink[0]=EnginePumpTest.bin(l,hook.north());
            QuenchReturnWaterTest.boiler(l,hook.above(),SOUTH);QuenchReturnWaterTest.boiler(l,c.west(),WEST);
            var s=ReheatRoute.read(VoxelPlant.refresh(l,c));VoxelPlant.refresh(l,hook);
            t.assertTrue(s!=null&&s.ring()==null&&s.shaft().exit().at().getY()==c.getY()+2,"three continuous columns carry shafts upstairs but the ring cannot overhang the missing fourth guide");
            bills[0]=quote(s.shaft(),1);machine[0]=(WalkingHearth)l.getBlockEntity(c);q[0]=(QuenchBath)l.getBlockEntity(hook);
        }).thenWaitUntil(()->t.assertValueEqual(sink[0].countItem(HARDENED_MANDREL.get()),1,"shaft has climbed and hardened in the upstairs bath")).thenExecute(()->{
            t.assertTrue(machine[0].work()==bills[0]&&machine[0].fuel()==1&&q[0].spentWater()==250&&src[0].countItem(FORGED_RING.get())==1,"cold ring remained in the real bin through the shaft delivery");
            QuenchWorksTest.put(l,hole,HEARTH_LIFT.get());var s=ReheatRoute.read(VoxelPlant.refresh(l,c));
            t.assertTrue(s!=null&&s.ring()!=null,"closing one physical middle story makes a continuous 2x2 lift shaft");
            bills[1]=quote(s.ring(),2);t.assertTrue(ReheatPlan.show(true,true).travel()==bills[1],"JEI preview quotes the real upper-deck drive cost");
        }).thenWaitUntil(()->t.assertValueEqual(sink[0].countItem(HARDENED_RACE.get()),1,"wide ring finished upstairs")).thenExecute(()->{
            t.assertTrue(src[0].isEmpty()&&machine[0].charges()==0&&machine[0].output()==2&&machine[0].work()==(long)bills[0]+bills[1]&&machine[0].fuel()==1&&q[0].spentWater()==1250&&q[0].spentWork()==800,"two different footprints, two floors of lift, real drive/dip and no second coal");
            System.out.println("HEARTH_LIFT_PASS three through columns allow shaft only; fit the fourth guide mid-story to lift the actual broad ring. Both delivered at y+2: shaft "+bills[0]+" J, ring "+bills[1]+" J; one charcoal and upstairs quench exactly 1250 mB / 800 J.");
            for(var cp:pins)l.setChunkForced(cp.x(),cp.z(),false);
        }).thenSucceed();
    }
    private WalkingHearthLiftTest(){}
}
