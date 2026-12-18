package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.QuarryFieldTest.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryTopsoilTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_separate_overburden");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryTopsoilTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1200,0,true)));}
    /// The four open columns are the field, not inventory samples. Consumers may replace the East bin with a real belt.
    public static BlockPos install(ServerLevel l,BlockPos p){
        var a=p.south();var b=a.east(5);for(int x=1;x<=5;x++)set(l,p.east(x),PLANT_FRAME.get());
        aim(l,p,WIRE_SAW_DRIVE.get(),WEST);aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,b,QUARRY_SHEAVE.get(),WEST);
        for(var rail:java.util.List.of(a,b)){set(l,rail.below(),QUARRY_SLIDE.get());set(l,rail.below(2),QUARRY_SLIDE.get());
            set(l,rail.south(),QUARRY_CROSS_SLIDE.get());}
        for(int x=1;x<=4;x++){set(l,a.east(x).above(),Blocks.AIR);set(l,a.east(x),Blocks.AIR);
            set(l,a.south().east(x).above(),Blocks.AIR);set(l,a.south().east(x),Blocks.AIR);
            set(l,a.east(x).below(3),Blocks.IRON_ORE);set(l,a.east(x).below(2),Blocks.STONE);}
        set(l,a.east().below(),Blocks.GRASS_BLOCK);set(l,a.east(2).below(),Blocks.DIRT);set(l,a.east(3).below(),Blocks.COARSE_DIRT);set(l,a.east(4).below(),Blocks.MUD);
        for(int x=1;x<=4;x++)set(l,a.south().east(x).below(),Blocks.ROOTED_DIRT);
        set(l,p.west(),Blocks.BARREL);var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));set(l,p.north(),POWER_CABLE.get());
        return b.east();
    }
    public static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,7,4));var a=p.south();var port=install(l,p);var motor=(QuarryLedger)l.getBlockEntity(p);var boiler=p.north(2);
        var user=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"quarryhand"));user.setGameMode(GameType.SURVIVAL);user.setPos(Vec3.atCenterOf(p.above()));user.setShiftKeyDown(true);
        java.util.function.Consumer<BlockPos> click=q->{user.setPos(Vec3.atCenterOf(q.above()));l.getBlockState(q).useWithoutItem(l,user,new BlockHitResult(Vec3.atCenterOf(q),UP,q,false));};
        java.util.function.IntSupplier power=()->EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));var sink=port.east();
        t.startSequence().thenExecute(()->{
            VoxelPlant.refresh(l,p);click.accept(p);t.assertValueEqual(motor.remaining(),0,"the normal stone wire leaves every overburden cell alone");
            aim(l,port,QUARRY_SCRAPER_DOCK.get(),EAST);VoxelPlant.refresh(l,p);click.accept(port);
            t.assertValueEqual(motor.remaining(),4,"dock marks four exposed soil blocks but not the roots on the second traversable row");
        }).thenExecuteAfter(65,()->{
            t.assertTrue(power.getAsInt()==16000&&l.getBlockState(a.east(2).below()).is(Blocks.DIRT),"no soil outlet: neither paid nor dug");
            set(l,sink,Blocks.BARREL);
        }).thenWaitUntil(()->{
            var box=(Container)l.getBlockEntity(sink);t.assertTrue(box!=null&&box.countItem(Items.DIRT)==2&&box.countItem(Items.COARSE_DIRT)==1&&box.countItem(Items.MUD)==1,"each physical cover layer is returned to its dedicated dock");
        }).thenExecute(()->{
            t.assertTrue(power.getAsInt()==14100&&((Container)l.getBlockEntity(p.west())).isEmpty(),"four soil changes cost 1.9 kJ without mixing anything into the rock bin");
            t.assertTrue(l.getBlockState(a.east().south().below()).is(Blocks.ROOTED_DIRT),"the other authorized rail row preserves live rooted ground");click.accept(p);
            t.assertValueEqual(motor.remaining(),4,"four blocks of stone under the stripped surface are now accessible, but not the iron underneath");
        }).thenWaitUntil(()->t.assertTrue(((Container)l.getBlockEntity(p.west())).countItem(Items.COBBLESTONE)==4,"ordinary stone wire paid to saw four exposed stone cells one extra level down"))
          .thenExecute(()->{
             t.assertTrue(power.getAsInt()==8900&&l.getBlockState(a.east().below(3)).is(Blocks.IRON_ORE),"1.9 kJ separate stripping and 5.2 kJ cutting, finite protected ore survives");
             System.out.println("VEIL_SCRAPER: dry frame could not dig soil, disconnected earth chute did not spend. Return line physically received 2 dirt, 1 coarse dirt, 1 mud; main line received 4 cobble after second survey. 1900 J + 5200 J. Tree roots and ore remain on site.");
          }).thenSucceed();
    }
}
