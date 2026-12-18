package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.ArrayList;

@EventBusSubscriber(modid="veilmatics")
public final class EngineHallTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","modular_steam_engine");
    @SubscribeEvent static void testFn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EngineHallTest::build));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),800,0,true)));}
    static void mount(ServerLevel l,BlockPos core,boolean big){EngineHallLayout.sample(big).raw().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));VoxelPlant.refresh(l,core);}
    static Container[] mill(ServerLevel l,BlockPos port,Direction out){
        shaft(l,port.relative(out),out.getAxis());var loc=port.relative(out,2);var state=WIRE_MILL.get().defaultBlockState();
        l.setBlockAndUpdate(loc,state);MachinePorts.resolve(l,loc,state).with(MachinePorts.Role.SHAFT,out.getOpposite()).with(MachinePorts.Role.POWER,out.getOpposite())
                .with(MachinePorts.Role.FEED,SOUTH).with(MachinePorts.Role.PRODUCT,NORTH).write(l,loc,state);
        return new Container[]{barrel(l,loc.south()),barrel(l,loc.north())};
    }
    static void build(GameTestHelper t){
        var l=t.getLevel();var c=t.absolutePos(new BlockPos(5,4,5)).above(7);
        var pins=new ArrayList<ChunkPos>();for(int x=(c.getX()-7)>>4;x<=(c.getX()+7)>>4;x++)for(int z=(c.getZ()-5)>>4;z<=(c.getZ()+5)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c)&&MechanicalPressBlock.active(l,c.north(3)),"plant area active")).thenExecute(()->live(t,c,pins));
    }
    static void live(GameTestHelper t,BlockPos c,ArrayList<ChunkPos> pins){
        var l=t.getLevel();mount(l,c,false);var small=VoxelPlant.read(l,c);var e=EngineShaft.core(l,small);t.assertTrue(e!=null&&e.works.bank().size()==1&&small.bounds().x()==3&&small.bounds().y()==3&&small.bounds().z()==3,"legal open 3×3×3 with one upright cylinder");
        var boiler=c.north(2);var fuel=barrel(l,boiler.above());var water=barrel(l,boiler.north());
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH));fuel.setItem(0,new ItemStack(Items.COAL));water.setItem(0,new ItemStack(Items.WATER_BUCKET));fuel.setChanged();water.setChanged();
        t.assertValueEqual(e.works.teeth(),3,"two-block guide reach carries a three-tooth load");
        t.assertTrue(!EngineShaft.turn(l,c.west(),WEST,4,RUN).running()&&fuel.countItem(Items.COAL)==1&&water.countItem(Items.WATER_BUCKET)==1,"overloaded single cylinder leaves actual boiler stock alone");
        // Dropping a crosshead out of line must not leave an invisible rod or allow work through the gap.
        l.setBlockAndUpdate(c.above(),CROSSHEAD_GUIDE.get().defaultBlockState().setValue(EngineHouseBlock.Axial.AXIS,Axis.X));t.assertTrue(!VoxelPlant.refresh(l,c).formed(),"misoriented slide cannot form a vertical cylinder");
        mount(l,c,true);var g=VoxelPlant.read(l,c);var h=EngineShaft.core(l,g);t.assertTrue(h==e,"same crankcase, not a rebuilt energy counter");
        t.assertTrue(g.bounds().x()==5&&g.bounds().y()==5&&g.bounds().z()==5&&g.parts().size()<22,"open 5×5×5; actual sparse body has two end bearings");
        int normal=e.works.perWindow();for(var p:new BlockPos[]{c.east(),c.west()})l.setBlockAndUpdate(p,l.getBlockState(p).setValue(EngineHouseBlock.Crank.THROW,1));
        VoxelPlant.refresh(l,c);int paired=e.works.perWindow();t.assertTrue(paired<normal,"putting all throws on coincident dead centres reduces capacity");
        for(var p:new BlockPos[]{c.east(),c.west()})l.setBlockAndUpdate(p,l.getBlockState(p).setValue(EngineHouseBlock.Crank.THROW,0));VoxelPlant.refresh(l,c);
        var left=mill(l,c.west(2),WEST);var right=mill(l,c.east(2),EAST);
        t.startSequence().thenWaitUntil(()->t.assertTrue(EngineShaft.turn(l,c.west(2),WEST,5,PREVIEW).running(),"large bank parks until a load asks for live steam"))
          .thenExecute(()->{
              t.assertTrue(e.stored()==0&&fuel.countItem(Items.COAL)==1&&water.countItem(Items.WATER_BUCKET)==1,"preview on a dry shaft has no charge, no fuel withdrawal");
              t.assertTrue(!EngineShaft.turn(l,c.east(2),EAST,5,RUN_STORED).running(),"stored-only request cannot light a fresh boiler");
              for(var s:new Container[][]{left,right}){s[0].setItem(0,new ItemStack(COPPER_STRIP.get(),2));s[0].setChanged();}
          }).thenWaitUntil(()->{
              t.assertValueEqual(left[1].countItem(COPPER_WIRE.get()),4,"first real mill delivers four wires");t.assertValueEqual(right[1].countItem(COPPER_WIRE.get()),4,"second real mill delivers four wires");
          }).thenExecute(()->{
              t.assertValueEqual(fuel.countItem(Items.COAL),0,"one coal consumed");t.assertValueEqual(water.countItem(Items.BUCKET),1,"one real water bucket returned");
              t.assertTrue(e.usedTeeth()>0&&e.stored()+e.usedTeeth()*200==5000,"one wet admission exactly accounts for both machine shops");
              System.out.println("MODULAR_STEAM_ENGINE_PASS 3^3 1-bank torque3 -> 5^3 real "+g.parts().size()+" parts 3 banks; work="+e.usedTeeth()+" teeth, reserve="+e.stored()+"J; same-angle/quartered "+paired+"/"+normal+" teeth/half-second. 1 coal + 1 water bucket, 8 real copper wires from 4 strips.");
              for(var p:pins)l.setChunkForced(p.x(),p.z(),false);
          }).thenSucceed();
    }
}
