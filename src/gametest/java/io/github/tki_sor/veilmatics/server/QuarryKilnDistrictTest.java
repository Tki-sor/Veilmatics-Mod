package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// An open district with two distinct machines. The kiln never receives a
/// prefilled raw-material bin: its only input is the actual belt from the cut.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryKilnDistrictTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_crosscut_kiln");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryKilnDistrictTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),2700,0,true)));}
    static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static void aim(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(WireQuarry.FACE,d));}
    static void barrel(ServerLevel l,BlockPos p,Item i,int n){set(l,p,Blocks.BARREL);if(n>0)((Container)l.getBlockEntity(p)).setItem(0,new ItemStack(i,n));}
    static int count(ServerLevel l,BlockPos p,Item item){var e=l.getBlockEntity(p);return e instanceof Container b?b.countItem(item):-1;}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,5,3));var a=p.south();var b=a.east(3);var boiler=p.north(2);
        aim(l,p,WIRE_SAW_DRIVE.get(),WEST);aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,b,QUARRY_SHEAVE.get(),WEST);
        for(int i=1;i<=3;i++)set(l,p.east(i),PLANT_FRAME.get());
        set(l,a.below(),QUARRY_SLIDE.get());set(l,b.below(),QUARRY_SLIDE.get());
        // Leave the second-depth bench deliberately unmarked. Its real iron ore stops that pass.
        set(l,a.east().below(2),Blocks.IRON_ORE);
        for(int row=0;row<3;row++){
            if(row>0){set(l,a.south(row),QUARRY_CROSS_SLIDE.get());set(l,b.south(row),QUARRY_CROSS_SLIDE.get());}
            for(int i=1;i<=2;i++){var at=a.south(row).east(i);set(l,at,Blocks.AIR);set(l,at.below(),row==0?Blocks.CLAY:row==1?Blocks.BASALT:Blocks.STONE);}
        }
        var crooked=b.south(2);l.setBlockAndUpdate(crooked,QUARRY_CROSS_SLIDE.get().defaultBlockState().setValue(WireQuarry.CrossSlide.AXIS,Direction.Axis.X));
        set(l,p.north(),POWER_CABLE.get());aim(l,boiler,STEAM_GENERATOR.get(),SOUTH);barrel(l,boiler.above(),Items.COAL,1);barrel(l,boiler.north(),Items.WATER_BUCKET,1);
        // The remote pair of brick arches is lower than the quarry so its bell takes a level belt.
        var arch=p.west(3).below(2);var bell=arch.above(2);var fire=arch.west();var stock=arch.north();
        aim(l,arch,KILN_DRAW_ARCH.get(),NORTH);set(l,arch.above(),FIRING_COURSE.get());aim(l,bell,KILN_CHARGE_BELL.get(),EAST);
        aim(l,fire,CALCINING_FIREBOX.get(),NORTH);barrel(l,fire.north(),Items.CHARCOAL,2);barrel(l,stock,Items.AIR,0);
        for(int i=1;i<=2;i++){set(l,p.west(i).below(),Blocks.STONE);aim(l,p.west(i),BELT.get(),WEST);}
        var g=VoxelPlant.refresh(l,p);var h=VoxelPlant.refresh(l,fire);
        t.assertTrue(g.formed()&&h.formed()&&WireQuarry.spans(g).size()==2,"both machines form, but the wrong-axis third rail does not give a cut");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"stoneworker"));actor.setPos(Vec3.atCenterOf(p.above()));actor.setShiftKeyDown(true);
        Runnable mark=()->l.getBlockState(p).useWithoutItem(l,actor,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));
        var motor=(QuarryLedger)l.getBlockEntity(p);var wheel=(QuarrySheave)l.getBlockEntity(a);
        t.startSequence().thenExecuteAfter(40,()->{mark.run();t.assertValueEqual(motor.remaining(),4,"two matching working rows, two actual blocks each");})
        .thenWaitUntil(()->{t.assertTrue(count(l,stock,Items.BRICK)==8&&count(l,stock,Items.SMOOTH_BASALT)==2,"eight real bricks and two fired basalt from two connected cuts");})
        .thenExecute(()->{
            t.assertTrue(wheel.cross()==1&&motor.remaining()==0&&l.getBlockState(a.south(2).east().below()).is(Blocks.STONE),"the paid trolley stops on its last paired rail");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),26600,"one steam batch minus 2 clay, 2 basalt and one 200 J traverse");
            set(l,crooked,QUARRY_CROSS_SLIDE.get());var next=VoxelPlant.refresh(l,p);t.assertTrue(WireQuarry.spans(next).size()==3,"true axial alignment opens the third cut");
        }).thenExecuteAfter(40,()->{
            t.assertTrue(motor.remaining()==0&&count(l,stock,Items.STONE)==0,"repairing a rail does not authorize untouched terrain");mark.run();
            t.assertValueEqual(motor.remaining(),2,"only two new exposed stone blocks were marked");
        }).thenWaitUntil(()->t.assertValueEqual(count(l,stock,Items.STONE),2,"last pair of cobble actually crossed the belt and was fired back to stone"))
        .thenExecute(()->{
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),24000,"2.6 kJ final work and travel; whole job 8kJ");
            t.assertTrue(wheel.cross()==2&&motor.remaining()==0&&motor.carried()==0&&l.getBlockState(a.east().below(2)).is(Blocks.IRON_ORE),"physical carriage at new station; ore under clay undisturbed");
            t.assertTrue(count(l,boiler.above(),Items.COAL)==0&&count(l,boiler.north(),Items.BUCKET)==1&&count(l,fire.north(),Items.CHARCOAL)==0,"only finite, paid boiler and kiln fuel");
            System.out.println("VEIL_QUARRY_DISTRICT: freely assembled one physical pair of wheels over three two-block strips. Wrong-axis far rail prevented last cut, repairing it did not dig without renewed marking. Two real tracks paid 400 J travel, six real clay/basalt/stone cells paid 7.6 kJ; a real level conveyor fed the separate kiln. One coal and one water bucket supplied that 8 kJ, 24 kJ left; two kiln charcoal paid for 8 bricks, 2 smooth basalt and 2 stone in an initially empty store. Deeper iron ore intact.");
        }).thenSucceed();
    }
}
