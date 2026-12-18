package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class CopyRollMillTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","turn_profile_dies_and_roll_wash_flumes");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CopyRollMillTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1750,0,true)));}
    static void trace(ServerLevel l,BlockPos p,int mask){for(int i=1;i<=3;i++)l.setBlockAndUpdate(p.east(i).north(),COPYING_STOP.get().defaultBlockState().setValue(ProfileStopBlock.FACING,SOUTH).setValue(ProfileStopBlock.INSET,(mask&(1<<(i-1)))!=0));}
    static void install(GameTestHelper h,Container source,Item needed,BlockPos at){
        var l=h.getLevel();ItemStack taken=ItemStack.EMPTY;for(int s=0;s<source.getContainerSize();s++){if(source.getItem(s).is(needed)){taken=source.removeItem(s,1);break;}}source.setChanged();
        h.assertTrue(!taken.isEmpty(),"The installation must use the die this factory just made");
        var player=h.makeMockPlayer(GameType.SURVIVAL);player.setItemInHand(MAIN_HAND,taken);put(l,at,Blocks.AIR);
        var hit=new BlockHitResult(Vec3.atCenterOf(at.west()).add(.5,0,0),EAST,at.west(),false);
        var result=((BlockItem)taken.getItem()).place(new BlockPlaceContext(player,MAIN_HAND,taken,hit));h.assertTrue(result.consumesAction()&&taken.isEmpty()&&l.getBlockState(at).is(((BlockItem)needed).getBlock())&&l.getBlockState(at).getValue(PlateRollBlock.Roll.AXIS)==Direction.Axis.X,"Real survival placement and cross-shaft axis");
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(5,2,4)).above(5);var c=p.below();var spindle=c.north();var power=c.west(2);var rolls=p.south(9);
        List<net.minecraft.world.level.ChunkPos> pins=new ArrayList<>();for(int x=(p.getX()-5)>>4;x<=(p.getX()+6)>>4;x++)for(int z=(p.getZ()-4)>>4;z<=(rolls.getZ()+7)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new net.minecraft.world.level.ChunkPos(x,z));l.getChunk(x,z);}
        put(l,c,PRECISION_WORKS.get());put(l,spindle,PROFILE_SPINDLE.get());put(l,c.south(),MACHINING_PORT.get());
        l.setBlockAndUpdate(p,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));for(int i=1;i<=4;i++){put(l,c.east(i),PLANT_FRAME.get());if(i<4)put(l,c.east(i).north(),PLANT_FRAME.get());}
        l.setBlockAndUpdate(p.east(4),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));trace(l,p,5);
        var in=barrel(l,c.south().east());var out=barrel(l,spindle.north());SpindleTurnoutTest.fill(in,new ItemStack(BENDING_ROLL_ITEM.get(),3));
        var boiler=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);l.setBlockAndUpdate(power,boiler);MachinePorts.resolve(l,power,boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,boiler);
        var fuel=barrel(l,power.south());var water=barrel(l,power.west());SpindleTurnoutTest.fill(fuel,new ItemStack(Items.COAL,2));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET),new ItemStack(Items.WATER_BUCKET));TraverseGameTests.wire(l,c.west());
        var shape=VoxelPlant.refresh(l,c);var fit=CenterLathe.fit(shape,p);h.assertTrue(fit!=null&&fit.fits(CenterLathe.RIB)&&!fit.fits(CenterLathe.GROOVE),"Three actual template fingers make a beaded die, not a generic tool");
        MachiningOrder.mount(ProcessBuffer.get(l,c,false),new KitDocketItem.Bill(List.of(new KitOrder(BEADED_FORM_ROLL_ITEM.get(),1),new KitOrder(GROOVED_FORM_ROLL_ITEM.get(),2))),false);
        var y=PlateFormingTests.install(l,rolls,2,2);
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(out.countItem(BEADED_FORM_ROLL_ITEM.get()),1,"Upper roll is turned from ordinary roller stock"))
        .thenExecute(()->{trace(l,p,0);VoxelPlant.refresh(l,c);})
        .thenExecuteAfter(22,()->{h.assertTrue(in.countItem(BENDING_ROLL_ITEM.get())==2&&EnergyBuffer.storedJ(l,power,boiler)==18000,"Unmatched template cannot take two more blanks or power");trace(l,p,2);VoxelPlant.refresh(l,c);})
        .thenWaitUntil(()->h.assertValueEqual(out.countItem(GROOVED_FORM_ROLL_ITEM.get()),2,"Two lower rolls come from the changed template"))
        .thenExecute(()->{h.assertTrue(in.isEmpty()&&fuel.isEmpty()&&water.countItem(Items.BUCKET)==2&&EnergyBuffer.storedJ(l,power,boiler)==22000,"Three real cuts used 42 kJ");
            install(h,out,BEADED_FORM_ROLL_ITEM.get(),rolls.south(2).above());install(h,out,GROOVED_FORM_ROLL_ITEM.get(),rolls);
            var d=PlateRollGeometry.read(VoxelPlant.refresh(l,y.c())).die();h.assertTrue(d!=null&&d.channels()==0&&d.plain()==1,"Incomplete matched lane is unusable; adjacent smooth lane stays open");
            SpindleTurnoutTest.fill(y.in(),new ItemStack(STEEL_PLATE.get()),new ItemStack(IRON_PLATE.get(),2),new ItemStack(COPPER_STRIP.get(),4));})
        .thenWaitUntil(()->h.assertValueEqual(y.out().countItem(CURVED_STEEL_PANEL.get()),1,"Unchanged neighboring plain lane bends an ordinary panel"))
        .thenExecute(()->{h.assertTrue(y.in().countItem(IRON_PLATE.get())==2&&y.out().countItem(WASH_FLUME_ITEM.get())==0,"No profiled flume without the second lower roll");install(h,out,GROOVED_FORM_ROLL_ITEM.get(),rolls.south(4));var d=PlateRollGeometry.read(VoxelPlant.refresh(l,y.c())).die();h.assertTrue(d!=null&&d.channels()==1&&d.plain()==1,"Complete matching triple and smooth neighboring lane coexist");})
        .thenWaitUntil(()->h.assertValueEqual(y.out().countItem(WASH_FLUME_ITEM.get()),2,"Two iron sheets and four copper strips become two installable wet-washer flumes"))
        .thenExecute(()->{h.assertTrue(y.in().isEmpty()&&out.isEmpty()&&y.mill(l).work()==4800,"Input, tools and real energy accounted for");for(var pin:pins)l.setChunkForced(pin.x(),pin.z(),false);System.out.println("PROFILED_ROLL_LINE_PASS stock_rolls=3 forming_dies=1+2 lathe_J=42000 unmatched_lane=stopped neighboring_plain=1 curved_panel=1 iron_plates=2 copper_strips=4 wash_flumes=2 forming_J=4800");}).thenSucceed();
    }
}
