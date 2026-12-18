package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class FurnaceSidingsTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","graduated_forging_outlets");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,FurnaceSidingsTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true)));}
    record Bay(QuenchBath bath,Container sink){}
    static Bay bath(ServerLevel l,BlockPos b,boolean high,int water){
        var hook=b.above();var side=high?WEST:EAST;
        QuenchWorksTest.face(l,b.relative(side),QUENCH_APRON.get(),side);
        for(int x=0;x<(high?2:1);x++)for(int z=0;z<2;z++)QuenchWorksTest.put(l,b.offset(x,0,z),QUENCH_TROUGH.get());
        QuenchWorksTest.face(l,b.south(2),QUENCH_MANIFOLD.get(),SOUTH);
        var p=b.south(3);EnginePumpTest.tank(l,p,WEST);QuenchWorksTest.pour(l,p,water);var st=l.getBlockState(p);
        MachinePorts.resolve(l,p,st).with(MachinePorts.Role.WATER,NORTH).write(l,p,st);
        QuenchWorksTest.face(l,hook,QUENCH_HOOK.get(),NORTH);var box=EnginePumpTest.bin(l,hook.north());
        QuenchReturnWaterTest.boiler(l,hook.above(),SOUTH);VoxelPlant.refresh(l,hook);return new Bay((QuenchBath)l.getBlockEntity(hook),box);
    }
    static void sample(GameTestHelper t,FakePlayer who,BlockPos pos,int kind){
        var l=t.getLevel();who.setPos(Vec3.atBottomCenterOf(pos.north()));who.setShiftKeyDown(kind==0);
        var sample=kind==0?ItemStack.EMPTY:new ItemStack(QuenchBath.raw(kind));who.setItemInHand(InteractionHand.MAIN_HAND,sample);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),NORTH,pos,false);var exit=(ReheatParts.Discharge)l.getBlockState(pos).getBlock();
        if(kind==0)exit.useWithoutItem(l.getBlockState(pos),l,pos,who,hit);
        else exit.useItemOn(sample,l.getBlockState(pos),l,pos,who,InteractionHand.MAIN_HAND,hit);
        t.assertTrue(l.getBlockState(pos).getValue(ReheatParts.Discharge.GAUGE)==kind&&(kind==0||who.getMainHandItem().getCount()==1),"real player setting keeps the sample and moves the discharge gauge");
    }
    static int price(ReheatRoute.Path p,int k){int n=0;for(int i=1;i<p.way().size();i++)n+=WalkingHearth.workBetween(k,p.way().get(i-1).seat(),p.way().get(i).seat());return n;}
    static void go(GameTestHelper t){
        var l=t.getLevel();var c=t.absolutePos(new BlockPos(5,4,7)).above(6);var lowSlide=c.offset(-1,0,2);var highSlide=c.offset(5,2,2);
        var pins=new ArrayList<ChunkPos>();for(int x=(c.getX()-9)>>4;x<=(c.getX()+14)>>4;x++)for(int z=(c.getZ()-9)>>4;z<=(c.getZ()+9)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"hearth-fitter"));actor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var bays=new Bay[2];var input=new Container[1];var engine=new WalkingHearth[1];var bill=new int[3];var seen=new int[2];
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c),"active furnace chunks")).thenExecute(()->{
            ReheatPlan.sorted(true).skin().forEach((offset,st)->l.setBlockAndUpdate(c.offset(offset),st.hasProperty(ReheatParts.Discharge.GAUGE)?st.setValue(ReheatParts.Discharge.GAUGE,0):st));
            bays[0]=bath(l,c.offset(-3,0,2),false,250);bays[1]=bath(l,c.offset(7,2,2),true,1250);
            var coal=EnginePumpTest.bin(l,c.south(4));coal.setItem(0,new ItemStack(Items.CHARCOAL));coal.setChanged();
            for(int i=1;i<=3;i++)l.setBlockAndUpdate(c.north(i),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
            input[0]=EnginePumpTest.bin(l,c.north(4));input[0].setItem(0,new ItemStack(STEPPED_SHAFT.get()));input[0].setItem(1,new ItemStack(FORGED_RING.get()));input[0].setChanged();
            QuenchReturnWaterTest.boiler(l,c.west(),WEST);sample(t,actor,lowSlide,1);sample(t,actor,highSlide,2);
            var shop=ReheatRoute.read(VoxelPlant.refresh(l,c));t.assertTrue(shop!=null&&shop.thin().size()==1&&shop.broad().size()==1
                &&shop.shaft().exit().at().equals(lowSlide)&&shop.ring().exit().at().equals(highSlide),"shape-specific actual floor branches");
            bill[0]=price(shop.shaft(),1);bill[1]=price(shop.ring(),2);engine[0]=(WalkingHearth)l.getBlockEntity(c);
        }).thenWaitUntil(()->{
            for(int i=1;i<=3;i++)if(l.getBlockEntity(c.north(i)) instanceof TransportBlockEntity belt){
                if(belt.cargo().is(STEPPED_SHAFT.get()))seen[0]|=1<<(i-1);if(belt.cargo().is(FORGED_RING.get()))seen[1]|=1<<(i-1);}
            t.assertTrue(bays[0].sink.countItem(HARDENED_MANDREL.get())==1&&bays[1].sink.countItem(HARDENED_RACE.get())==1,"lower narrow bath and raised ring bath each received the right stock");
        }).thenExecute(()->{
            t.assertTrue(seen[0]==7&&seen[1]==7&&input[0].isEmpty()&&engine[0].work()==bill[0]+bill[1]&&bays[0].bath.spentWater()==250&&bays[1].bath.spentWater()==1000,"mixed pieces moved along all three real belts before actual routing");
            sample(t,actor,lowSlide,0);sample(t,actor,highSlide,0);actor.setShiftKeyDown(false);
            var shop=ReheatRoute.read(VoxelPlant.refresh(l,c));t.assertTrue(shop!=null&&shop.thin().size()==2,"opening the sample gauges offers both real exits");
            bill[2]=shop.thin().stream().filter(p->p.exit().at().equals(highSlide)).mapToInt(p->price(p,1)).findFirst().orElseThrow();
            t.assertTrue(bill[2]>bill[0]&&bays[0].bath.liquid()==0,"shorter lower route is completely dry");
            input[0].setItem(0,new ItemStack(STEPPED_SHAFT.get()));input[0].setChanged();
        }).thenWaitUntil(()->t.assertTrue(bays[1].sink.countItem(HARDENED_MANDREL.get())==1,"new mixed-mode shaft follows the longer live route; low bath remains dry")).thenExecute(()->{
            t.assertTrue(engine[0].output()==3&&engine[0].fuel()==1&&engine[0].work()==bill[0]+bill[1]+bill[2]&&bays[0].sink.countItem(HARDENED_MANDREL.get())==1&&bays[1].sink.countItem(HARDENED_RACE.get())==1&&bays[1].bath.spentWater()==1250&&bays[0].bath.spentWater()==250,"three actual pieces and the longer walk are all paid, with no phantom second water source");
            System.out.println("REHEAT_SIDINGS_PASS actual 3-cell mixed belt; sampled gauges send shaft to low bay and ring upstairs. Restoring both to mixed with the low bay dry sends the next shaft upstairs. Feed work "+bill[0]+" + "+bill[1]+" + "+bill[2]+" J; wet bills 250 mB low and 1250 mB high; one charcoal.");
            for(var cp:pins)l.setChunkForced(cp.x(),cp.z(),false);
        }).thenSucceed();
    }
    private FurnaceSidingsTest(){}
}
