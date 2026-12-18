package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class GearRimTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","cut_and_install_a_bull_wheel");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GearRimTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var b=t.absolutePos(new BlockPos(5,2,5));var c=b.below();var power=c.west(2);var tool=c.north();
        t.assertTrue(TurnWork.forgedRing()!=Items.AIR,"The forging hall supplies a real registered steel ring");
        put(l,c,PRECISION_WORKS.get());put(l,b,ROTARY_FIXTURE.get());put(l,tool,PROFILE_SPINDLE.get());
        put(l,c.south(),MACHINING_PORT.get());var raw=barrel(l,c.south().east());var output=barrel(l,tool.north());
        SpindleTurnoutTest.fill(raw,new ItemStack(TurnWork.forgedRing()),new ItemStack(PRECISION_BEARING.get()));
        for(var face:List.of(EAST,WEST,NORTH,SOUTH))for(int i=1;i<=(face.getAxis()==Direction.Axis.X?2:1);i++)put(l,b.relative(face,i),INDEX_BEARING.get());
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,c.west());VoxelPlant.refresh(l,c);
        MachiningOrder.mount(ProcessBuffer.get(l,c,false),new KitDocketItem.Bill(List.of(new KitOrder(BULL_WHEEL_ITEM.get(),1))),false);
        // This is a separate, real reduction gearbox. Its 8-tooth pinion does
        // not transmit power until the manufactured 24-tooth wheel is installed.
        var motor=b.above(11);var low=motor.east(2);var source=motor.west(2);
        var water=HEAD_RUNNER.get().defaultBlockState();l.setBlockAndUpdate(source,water);
        MachinePorts.resolve(l,source,water).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,source,water);
        var end=source.north(2);put(l,end,ELECTROLYSIS_CELL.get());var cell=l.getBlockState(end);
        MachinePorts.resolve(l,end,cell).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,cell);
        put(l,source.above(),SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,source.above(1+i),RISER_GLASS.get());
        put(l,source.north(),FLUID_PIPE.get());fill(t,source.above(),DOWN,48000);fill(t,end,SOUTH,2500);
        shaft(l,motor.west(),Direction.Axis.X);port(l,motor,GEARBOX_INLET.get(),WEST);put(l,motor.above(),PINION_WHEEL.get());
        put(l,motor.east(),PLANT_FRAME.get());port(l,low,GEARBOX_TAKEOFF.get(),NORTH);var workshop=shop(l,low,NORTH);feed(workshop[0]);
        int[] stage={0},mask={0},prev={0};var player=t.makeMockPlayer(GameType.SURVIVAL);long start=l.getGameTime();
        t.succeedWhen(()->{
            var bed=ProcessBuffer.get(l,b,false);var turn=bed.turn;int draw=28000-EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(turn!=null&&bed.joules()>prev[0])mask[0]|=1<<turn.step;prev[0]=bed.joules();
            if(stage[0]==0&&l.getGameTime()-start>35){
                t.assertTrue(draw==0&&raw.countItem(TurnWork.forgedRing())==1,"A 5 by 3 support bed is too narrow across the ring");
                put(l,b.north(2),INDEX_BEARING.get());put(l,b.south(2),INDEX_BEARING.get());var ring=TurnWork.Ring.fit(VoxelPlant.refresh(l,c),b);
                t.assertTrue(ring!=null&&ring.rx()==2&&ring.rz()==2&&ring.fits(FormedBoring.WHEEL_RIM),"Eight real supports around an open bed");stage[0]=1;
            }else if(stage[0]==1&&output.countItem(BULL_WHEEL_ITEM.get())==1){
                t.assertTrue(mask[0]==255&&draw==27360&&raw.isEmpty()&&workshop[1].isEmpty(),"All eight three-tooth cuts, one ring and one bearing; mask="+mask[0]+", J="+draw);
                int slot=0;while(!output.getItem(slot).is(BULL_WHEEL_ITEM.get()))slot++;
                var wheel=output.removeItem(slot,1);output.setChanged();player.setItemInHand(MAIN_HAND,wheel);player.setPos(Vec3.atBottomCenterOf(low.south(2)));
                var click=new BlockHitResult(Vec3.atCenterOf(low).add(0,.5,0),UP,low,false);
                var result=((BlockItem)wheel.getItem()).place(new BlockPlaceContext(player,MAIN_HAND,wheel,click));
                t.assertTrue(result.consumesAction()&&wheel.isEmpty()&&l.getBlockState(low.above()).is(BULL_WHEEL.get()),"The finished gear was removed from the cutting shop and installed");
                t.assertTrue(VoxelPlant.refresh(l,motor).formed()&&new GearTrain.Rotation(-1,true).equals(((GearHead)l.getBlockEntity(motor)).layout.driven().get(low)),"Eight teeth engage 24, at a reverse 3:1 reduction");stage[0]=2;
            }else if(stage[0]==2&&workshop[1].countItem(COPPER_WIRE.get())==2){
                t.assertTrue(workshop[0].isEmpty()&&draw==27360&&output.isEmpty(),"Only the installed gear delivered torque to the copper drawbench");
                System.out.println("INDEX_RING_PASS small_5x3_extra_J=0 large_5x5=true detents=8 teeth_per_cut=3 real_24_tooth_gears=1 forged_rings=1 bearings=1 consumed_finished_steel_gears=0 cut_J=24000 position_J=3360 pinion_teeth=8 ratio=3:1 reverse=true driven_copper_wire=2");return;
            }
            t.assertTrue(false,"Ring stage="+stage[0]+" J="+draw+" work="+bed.joules()+" stop="+(turn==null?"-":turn.step)+" gears="+output.countItem(BULL_WHEEL_ITEM.get())+" mask="+mask[0]);
        });
    }
}
