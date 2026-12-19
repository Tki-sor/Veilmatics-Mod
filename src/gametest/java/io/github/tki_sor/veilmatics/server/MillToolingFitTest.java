package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.common.util.FakePlayer;

/// Extend only the feeder in both invalid assemblies. Repair the mechanical
/// fault, not the feeder, and let the same workpiece finish on the real line.
@EventBusSubscriber(modid="veilmatics")
public final class MillToolingFitTest {
    private static final Identifier ROLL=Identifier.fromNamespaceAndPath("veilmatics","mill_tooling_roll_nip"),
            WIRE=Identifier.fromNamespaceAndPath("veilmatics","mill_tooling_traverse"),
            ELBOW=Identifier.fromNamespaceAndPath("veilmatics","mill_tooling_elbow_line");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{
        r.register(ROLL,MillToolingFitTest::roll); r.register(WIRE,MillToolingFitTest::wire); r.register(ELBOW,MillToolingFitTest::elbow);
    });}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        for(var id:new Identifier[]{ROLL,WIRE,ELBOW})e.registerTest(id,new FunctionGameTestInstance(
                ResourceKey.create(Registries.TEST_FUNCTION,id),new TestData<>(e.registerEnvironment(id),
                Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),600,0,true)));
    }
    private static Container barrel(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static int energy(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static boolean targets(net.minecraft.network.chat.Component notice,BlockPos pos){
        return notice.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && java.util.Arrays.asList(text.getArgs()).contains(pos.toShortString());
    }
    private static void adjust(ServerLevel l,BlockPos p){
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"ToolSetter")); actor.setShiftKeyDown(true);
        actor.setPos(Vec3.atCenterOf(p.above())); l.getBlockState(p).useWithoutItem(l,actor,
                new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));
    }
    private static void roll(GameTestHelper t){
        var l=t.getLevel();var b=t.absolutePos(new BlockPos(12,2,3));var h=b.above();var power=h.north(2);
        var bed=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        for(int n=0;n<=10;n++)l.setBlockAndUpdate(b.west(n),bed);
        var input=barrel(l,b.west(11));var output=barrel(l,b.east());
        var stand=RollStandBlock.align(l,h,ROLL_STAND.get().defaultBlockState());
        t.assertTrue(stand!=null,"Recessed rolling bed is clear");l.setBlockAndUpdate(h,stand);adjust(l,h);
        t.assertTrue(l.getBlockState(h).getValue(RollStandBlock.LIFTED),"Upper backup cassette visibly lifted off its work roll");
        var accumulator=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH);
        l.setBlockAndUpdate(power,accumulator);EnergyBuffer.storeJ(l,power,accumulator,10000);
        input.setItem(0,new ItemStack(Items.IRON_INGOT));
        t.startSequence().thenWaitUntil(()->t.assertTrue(((TransportBlockEntity)l.getBlockEntity(b)).cargo().is(Items.IRON_INGOT),"ingot crossed ten actual inlet belts"))
            .thenExecuteAfter(30,()->{
                t.assertTrue(energy(l,power)==10000 && output.isEmpty(),"ten belts do not repair the missing upper support");
                t.assertTrue(RollPermit.survey(l,b,false).rough().fit()==RollPermit.Fit.LIFTED,"planning rejects the same specific stand");
                l.setBlockAndUpdate(b,bed.setValue(TransportBlock.FACING,NORTH));
                t.assertTrue(l.getBlockState(h).getValue(RollStandBlock.FACING)==EAST,"bolted stand does not rotate with the feed");
                t.assertTrue(targets(ROLL_STAND.get().readStatus(l,h,l.getBlockState(h)),b),"diagnostic points to center of real feed cell");
                l.setBlockAndUpdate(b,bed);adjust(l,h);
            }).thenWaitUntil(()->t.assertTrue(output.countItem(IRON_BLANK.get())==1,"reseated actual cassette finishes the original ingot"))
            .thenExecute(()->{t.assertValueEqual(energy(l,power),9000,"one real pass only");System.out.println("MILL_FIT_04 ten feeder cells, raised backup: 0 J, no production; bad nip located; seated: 1 blank, 1000 J");}).thenSucceed();
    }
    private static void elbow(GameTestHelper t){
        var l=t.getLevel();var a=t.absolutePos(new BlockPos(4,2,4)); var elbow=a.east(2);var b=elbow.south(2);
        var east=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);var south=east.setValue(TransportBlock.FACING,SOUTH);
        l.setBlockAndUpdate(a,east);l.setBlockAndUpdate(a.east(),east);l.setBlockAndUpdate(elbow,south);
        l.setBlockAndUpdate(elbow.south(),south);l.setBlockAndUpdate(b,south);
        var rough=RollStandBlock.align(l,a.above(),ROLL_STAND.get().defaultBlockState());
        var finish=RollStandBlock.align(l,b.above(),ROLL_STAND.get().defaultBlockState());
        t.assertTrue(rough!=null&&finish!=null,"Each stand has a separate recessed frame without claiming the elbow");
        l.setBlockAndUpdate(a.above(),rough);
        l.setBlockAndUpdate(b.above(),finish.setValue(RollStandBlock.FINISH,true));
        var ia=a.above().north(2);var ib=b.above().east(2);
        for(var x:new BlockPos[]{ia,ib}){
            var acc=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,x.equals(ia)?SOUTH:WEST);
            l.setBlockAndUpdate(x,acc);EnergyBuffer.storeJ(l,x,acc,10000);
        }
        var input=barrel(l,a.west());var out=barrel(l,b.south());input.setItem(0,new ItemStack(Items.IRON_INGOT));
        t.startSequence().thenWaitUntil(()->t.assertTrue(out.countItem(IRON_PLATE.get())==1,"an elbow between, not inside, two perpendicular nips"))
            .thenExecute(()->{t.assertTrue(energy(l,ia)==9000 && energy(l,ib)==9000,"1000 J at each pass");
                System.out.println("MILL_FIT_04_ELBOW east rough → real south-turning rollerway → south finish: one sheet, 2000 J");}).thenSucceed();
    }
    private static void wire(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,3,3));var h=p.east();var gen=p.west();
        var mill=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(p,mill);
        MachinePorts.resolve(l,p,mill).with(FEED,SOUTH).with(PRODUCT,NORTH).with(POWER,WEST).write(l,p,mill);
        var gs=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE,7);
        l.setBlockAndUpdate(gen,gs);MachinePorts.resolve(l,gen,gs).with(POWER_OUT,EAST).write(l,gen,gs);
        l.setBlockAndUpdate(h,WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING,WEST));
        var input=barrel(l,p.south());var out=barrel(l,p.north());var charge=(WindingCharge)l.getBlockEntity(h);
        for(int i=2;i<=11;i++)l.setBlockAndUpdate(p.south(i),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        input.setItem(0,new ItemStack(COPPER_WIRE.get(),3));adjust(l,h);
        t.assertTrue(l.getBlockState(h).getValue(WindingHeadBlock.SHORT_RAIL),"real guide end stop retracted");
        t.assertTrue(Math.abs(MillTooling.missingTravel(true)-2/16d)<1e-6,"shortfall measured at the arbor, two pixels");
        t.assertTrue(targets(WINDING_HEAD.get().readStatus(l,h,l.getBlockState(h)),h),"problem localized at head");
        t.startSequence().thenExecuteAfter(25,()->{
            t.assertTrue(!charge.loaded() && energy(l,gen)==28000 && input.countItem(COPPER_WIRE.get())==3,"incomplete winder does not fall back to drawing");
            adjust(l,h);
        }).thenWaitUntil(()->t.assertTrue(charge.loaded(),"first layer wound on repaired rail"))
          .thenExecute(()->adjust(l,h)).thenExecuteAfter(25,()->{
            t.assertTrue(charge.loaded() && energy(l,gen)==27750 && out.isEmpty(),"shortened rail keeps paid half-coil");
            adjust(l,h);
        }).thenWaitUntil(()->t.assertTrue(out.countItem(MOTOR_COIL.get())==1,"retained coil is released exactly once"))
          .thenExecute(()->{t.assertTrue(energy(l,gen)==27500 && input.countItem(COPPER_WIRE.get())==1,"single 500 J invoice");System.out.println("MILL_FIT_05 ten feeder cells, guide short 2/16: 0 J; parked half-coil resumed: 3 wire = 1 coil + 1 wire, 500 J");}).thenSucceed();
    }
}
