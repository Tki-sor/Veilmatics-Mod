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

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryFieldTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_stone_bench");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryFieldTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1500,0,true)));}
    static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static void aim(ServerLevel l,BlockPos p,Block b,Direction dir){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(WireQuarry.FACE,dir));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,4,3));var a=p.south();var b=a.east(4);var sink=p.west();
        aim(l,p,WIRE_SAW_DRIVE.get(),WEST);aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,b,QUARRY_SHEAVE.get(),WEST);
        for(int i=1;i<=4;i++)set(l,p.east(i),PLANT_FRAME.get());
        set(l,a.below(),QUARRY_SLIDE.get());set(l,b.below(),QUARRY_SLIDE.get());for(int i=1;i<=3;i++)set(l,a.east(i),Blocks.AIR);
        set(l,a.east().below(),Blocks.STONE);set(l,a.east(2).below(),Blocks.CLAY);set(l,a.east(3).below(),Blocks.ANDESITE);
        set(l,a.east().below(2),Blocks.DEEPSLATE);set(l,a.east(2).below(2),Blocks.CALCITE);set(l,a.east(3).below(2),Blocks.IRON_ORE);
        set(l,p.north(),POWER_CABLE.get());var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));
        var user=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"quarrier"));user.setPos(Vec3.atCenterOf(p.above()));user.setShiftKeyDown(true);
        Runnable mark=()->l.getBlockState(p).useWithoutItem(l,user,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));
        var g=VoxelPlant.refresh(l,p);var framed=WireQuarry.spans(g);
        t.assertTrue(g.formed()&&framed.size()==1&&framed.getFirst().reach()==3&&framed.getFirst().depth()==2,"one structurally connected free, three-wide wire with paired slide rails");
        var motor=(QuarryLedger)l.getBlockEntity(p);var wheel=(QuarrySheave)l.getBlockEntity(a);
        t.assertTrue(wheel!=null&&wheel.span()==3,"wire only reported on the owning physical pulley");
        t.startSequence().thenExecuteAfter(35,()->{
            t.assertTrue(motor.remaining()==0&&l.getBlockState(a.east().below()).is(Blocks.STONE),"does not touch terrain before an explicit survey");mark.run();
            t.assertValueEqual(motor.remaining(),3,"the lower row contains protected ore, so only three upper cells were marked");
        }).thenExecuteAfter(60,()->{
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),16000,"no outlet, no energy or terrain consumed");
            set(l,sink,Blocks.BARREL);
        }).thenWaitUntil(()->{var box=(Container)l.getBlockEntity(sink);
            t.assertTrue(box!=null&&box.countItem(Items.COBBLESTONE)==1&&box.countItem(Items.CLAY_BALL)==4&&box.countItem(Items.ANDESITE)==1,"three actual cells produce exactly their material");
        }).thenExecuteAfter(25,()->{
            t.assertTrue(l.getBlockState(a.east(3).below(2)).is(Blocks.IRON_ORE)&&l.getBlockState(a.east().below(2)).is(Blocks.DEEPSLATE),"ore and its entire lower bench were preserved");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),12600,"1200+800+1400 J actually paid");
            // User replaces the protected seam and extends the wire sideways, reusing the same core.
            set(l,a.east(3).below(2),Blocks.TUFF);set(l,b,Blocks.AIR);set(l,b.below(),Blocks.AIR);
            set(l,a.east(4).below(),Blocks.STONE);set(l,a.east(4).below(2),Blocks.STONE);
            set(l,a.east(5).below(),Blocks.GRANITE);set(l,a.east(5).below(2),Blocks.DIORITE);
            set(l,p.east(5),PLANT_FRAME.get());set(l,p.east(6),PLANT_FRAME.get());
            var end=a.east(6);aim(l,end,QUARRY_SHEAVE.get(),WEST);set(l,end.below(),QUARRY_SLIDE.get());var next=VoxelPlant.refresh(l,p);
            t.assertTrue(next.formed()&&WireQuarry.spans(next).getFirst().reach()==5&&wheel.span()==5,"moving the supported end physically grows the real working span (and its model) to five");
            t.assertValueEqual(motor.remaining(),0,"a wider frame does not grant permission to cut new ground");mark.run();
            t.assertValueEqual(motor.remaining(),7,"two untouched blocks above five on the exposed lower bench");
        }).thenWaitUntil(()->{var box=(Container)l.getBlockEntity(sink);
            t.assertTrue(box.countItem(Items.COBBLED_DEEPSLATE)==1&&box.countItem(Items.CALCITE)==1&&box.countItem(Items.TUFF)==1&&box.countItem(Items.DIORITE)==1&&box.countItem(Items.GRANITE)==1,"real lower terrace delivered after the second survey");
        }).thenExecute(()->{
            int paid=16000-EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));
            t.assertValueEqual(paid,13300,"10 physical blocks and the lower five lifting surcharges");
            t.assertTrue(motor.remaining()==0&&motor.carried()==0,"marked stock and discharge cradle empty");
            System.out.println("VEIL_QUARRY: built three-wide, two-deep physical wire saw; one protected iron-ore cell stopped its entire second cut. First three paid for real 1 cobble, 4 clay balls and 1 andesite. Moved the end to five wide, marked again, lowered a real five-block terrace; 10 actual world cells, "+paid+" J, no unpaid excavation.");
        }).thenSucceed();
    }
}
