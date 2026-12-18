package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class RotaryMachineTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","reversible_wound_field");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RotaryMachineTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));}
    static void fit(ServerLevel l,BlockPos c,RotaryHall.Gallery g){g.raw().forEach((p,s)->l.setBlockAndUpdate(c.offset(p),s));VoxelPlant.refresh(l,c);}
    static Container[] steam(ServerLevel l,BlockPos p,Direction f){
        var coal=EnginePumpTest.bin(l,p.above());var water=EnginePumpTest.bin(l,p.relative(f.getOpposite()));
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,f));
        coal.setItem(0,new ItemStack(Items.COAL));water.setItem(0,new ItemStack(Items.WATER_BUCKET));coal.setChanged();water.setChanged();return new Container[]{coal,water};
    }
    static void go(GameTestHelper t){
        var l=t.getLevel();var c=t.absolutePos(new BlockPos(7,4,6)).above(7);var pins=new ArrayList<ChunkPos>();
        for(int x=(c.getX()-6)>>4;x<=(c.getX()+7)>>4;x++)for(int z=(c.getZ()-7)>>4;z<=(c.getZ()+6)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c)&&MechanicalPressBlock.active(l,c.north(4)),"plant area active")).thenExecute(()->start(t,c,pins));
    }
    static void start(GameTestHelper t,BlockPos c,List<ChunkPos> pins){
        var l=t.getLevel();var small=RotaryHall.show(false);var big=RotaryHall.show(true);fit(l,c,small);var v=VoxelPlant.read(l,c);var m=RotaryMachine.at(l,c);
        t.assertTrue(m!=null&&v.bounds().x()==3&&v.bounds().y()==3&&v.bounds().z()==3&&m.plan.stroke()==1,"working three-dimensional single-winding frame");
        var boiler=c.north(2);var old=steam(l,boiler,SOUTH);var one=EngineHallTest.mill(l,c,WEST);
        var oldCoil=c.offset(1,0,1);l.setBlockAndUpdate(oldCoil,RETURN_YOKE.get().defaultBlockState());
        l.setBlockAndUpdate(oldCoil.south(),WOUND_YOKE.get().defaultBlockState().setValue(RotaryParts.Axial.AXIS,Axis.Z));
        VoxelPlant.refresh(l,c);t.assertTrue(RotaryMachine.at(l,c)==null,"a blind copper spur on bare back iron does not complete a real wound circuit");
        l.removeBlock(oldCoil.south(),false);fit(l,c,small);
        t.assertTrue(RotaryMachine.turn(l,c,WEST,1,PREVIEW).running()&&!RotaryMachine.turn(l,c,WEST,2,RUN).running()&&old[0].countItem(Items.COAL)==1&&m.bought()==0,"light trial is dry; small rotor cannot spend on a two-tooth load");
        one[0].setItem(0,new ItemStack(COPPER_STRIP.get(),2));one[0].setChanged();
        var outbox=new Container[2];var renew=new Container[2];var motorBill=new long[1];
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(one[1].countItem(COPPER_WIRE.get()),4,"small motor pulls two real copper strips into four wires")).thenExecute(()->{
            motorBill[0]=m.bought();t.assertTrue(motorBill[0]>0&&m.shaftOut()*5==motorBill[0]*4&&old[0].isEmpty()&&old[1].countItem(Items.BUCKET)==1&&m.sold()==0,"electrical input converts to actual shaft work at 4:5; no electrical generation in motor mode");
            for(var p:small.raw().keySet())if(!big.raw().containsKey(p))l.removeBlock(c.offset(p),false);
            fit(l,c,big);var larger=VoxelPlant.read(l,c);t.assertTrue(RotaryMachine.at(l,c)==m&&larger.bounds().x()==5&&larger.bounds().y()==5&&larger.bounds().z()==5&&m.plan.strength()==4,"same bearing now turns two wide offset stator circuits in an open 5x5x5 envelope");
            var p=c.offset(1,0,2);l.removeBlock(p,false);VoxelPlant.refresh(l,c);
            t.assertTrue(m.plan!=null&&m.plan.strength()==2&&!RotaryMachine.turn(l,c,WEST,3,PREVIEW).running(),"opening one iron return cuts only that pole pair");
            fit(l,c,big);var obstruction=c.offset(1,1,1);l.setBlockAndUpdate(obstruction,Blocks.STONE.defaultBlockState());m.bind(l,VoxelPlant.refresh(l,c));
        }).thenIdle(2).thenExecute(()->{
            t.assertTrue(!RotaryMachine.turn(l,c,WEST,1,RUN).running()&&m.bought()==motorBill[0],"stone inside the wider swept radius blocks real work without debit");
            l.removeBlock(c.offset(1,1,1),false);
        }).thenIdle(2).thenExecute(()->{
            t.assertTrue(RotaryMachine.turn(l,c,WEST,4,PREVIEW).running(),"clearing rotor admits a four-tooth shaft load");
            // Physically remove the electric supply and unplug the old mill.
            // The same brush now feeds a downstream wire mill, while the same
            // shaft is driven in reverse by a separately fueled steam crank.
            for(var p:List.of(boiler,boiler.above(),boiler.north(),c.west(),c.west(2),c.west(2).north(),c.west(2).south()))l.removeBlock(p,false);
            var reverse=c.west(2);var bill=steam(l,reverse,EAST);renew[0]=bill[0];renew[1]=bill[1];
            l.setBlockAndUpdate(c.west(),STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,EAST));
            var st=l.getBlockState(c).setValue(RotaryParts.Bearing.GENERATING,true);l.setBlockAndUpdate(c,st);VoxelPlant.refresh(l,c);
            var load=c.north(2);var target=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(load,target);
            MachinePorts.resolve(l,load,target).with(MachinePorts.Role.POWER,SOUTH).with(MachinePorts.Role.SHAFT,NORTH).with(MachinePorts.Role.FEED,WEST).with(MachinePorts.Role.PRODUCT,EAST).write(l,load,target);
            outbox[0]=EnginePumpTest.bin(l,load.west());outbox[1]=EnginePumpTest.bin(l,load.east());
            t.assertTrue(!RotaryMachine.turn(l,c,WEST,1,RUN).running()&&PowerCableBlock.transfer(l,load,SOUTH,500,1000,false)==500&&renew[0].countItem(Items.COAL)==1,"reversal disables motor; generator preview does not open the real steam valve");
            outbox[0].setItem(0,new ItemStack(COPPER_STRIP.get(),2));outbox[0].setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(outbox[1].countItem(COPPER_WIRE.get()),4,"same brush actually powers another wire mill from the real crank")).thenExecute(()->{
            t.assertTrue(m.bought()==motorBill[0]&&m.sold()>0&&m.shaftIn()*3>=m.sold()*4&&(m.shaftIn()*3/4-m.sold())<150&&renew[0].isEmpty()&&renew[1].countItem(Items.BUCKET)==1,"reverse export never exceeds three-quarters of actual purchased shaft work");
            var n=(RotaryMachine)BlockEntity.loadStatic(c,l.getBlockState(c),m.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            t.assertTrue(n!=null&&n.bought()==m.bought()&&n.sold()==m.sold()&&n.shaftIn()==m.shaftIn(),"both paid-side meters survive remounting");
            System.out.println("ROTARY_FIELD_PASS 3x3x3 one working pole pair -> four wires; 5x5x5 two independent offset returns, four-tooth starting load. Cutting one yoke halved torque; a swept-volume obstruction spent nothing. Reversing the same bearing/brush made four more wires with a second real steam supply. Motor bought "+m.bought()+" J, shaft produced "+m.shaftOut()+" J; reverse shaft spent "+m.shaftIn()+" J, grid received "+m.sold()+" J.");
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
