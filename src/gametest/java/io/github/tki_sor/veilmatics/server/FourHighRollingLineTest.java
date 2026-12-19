package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.common.util.FakePlayer;

/// Start with one real stand. Extend it in place; compare it to the same
/// two stands with two ordinary conveyor cells on the intervening passline.
@EventBusSubscriber(modid="veilmatics")
public final class FourHighRollingLineTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","four_high_cold_roll_line");
    @SubscribeEvent public static void register(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION, r->r.register(ID, FourHighRollingLineTest::run));
    }
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),630,0,true)));
    }

    private static void run(GameTestHelper t) {
        var a=new Line(t,2,0);
        a.rough();
        a.output=a.box(a.first.east());
        a.intake.setItem(0,new ItemStack(Items.IRON_INGOT));
        var b=new Line(t,7,2);
        final boolean[] started={false}, tail={false};
        final long[] sent={0}, firstSmall={0}, firstLong={0};
        t.onEachTick(()->{
            long now=t.getLevel().getGameTime();
            var real=t.getBlockEntity(a.first,TransportBlockEntity.class).cargo();
            if(a.credit(a.first.above())==1000 && real.is(Items.IRON_INGOT)) tail[0]=true;
            if(!started[0])return;
            if(firstSmall[0]==0 && a.output.countItem(IRON_PLATE.get())>0)firstSmall[0]=now-sent[0];
            if(firstLong[0]==0 && b.output.countItem(IRON_PLATE.get())>0)firstLong[0]=now-sent[0];
        });
        t.startSequence().thenWaitUntil(()->t.assertTrue(a.output.countItem(IRON_BLANK.get())==1,"One real rough stand produces an iron blank"))
            .thenExecute(()->{
                t.assertTrue(tail[0] && a.credit(a.first.above().north(2))==9000,"Tail leaves at full payment before the real blank changes form");
                a.output.clearContent();
                a.finish(false);b.rough();b.finish(true);
                a.intake.setItem(0,new ItemStack(Items.IRON_INGOT,4));b.intake.setItem(0,new ItemStack(Items.IRON_INGOT,4));
                sent[0]=t.getLevel().getGameTime();started[0]=true;
            }).thenWaitUntil(()->t.assertTrue(a.output.countItem(IRON_PLATE.get())==4 && b.output.countItem(IRON_PLATE.get())==4,"Both lines must deliver four iron plates"))
            .thenExecute(()->{
                t.assertTrue(a.drawn()==9000 && b.drawn()==8000,"Each new four-ingot batch costs exactly 8 kJ over 8 real passes");
                t.assertTrue(firstSmall[0]>0 && firstLong[0]>firstSmall[0],"Real intermediate rollers added travel time; tight="+firstSmall[0]+" ticks, intermediate="+firstLong[0]);
                t.assertTrue(a.output.countItem(IRON_BLANK.get())==0 && b.output.countItem(IRON_BLANK.get())==0,"No bypassed iron blanks");
                a.intake.setItem(0,new ItemStack(Items.COPPER_INGOT));
            }).thenWaitUntil(()->t.assertTrue(a.output.countItem(COPPER_STRIP.get())==1,"Copper strip passes the finishing stand without another operation"))
            .thenExecute(()->{
                t.assertTrue(a.drawn()==10000 && a.credit(a.last().above().north(2))==6000,"A copper strip paid only the roughing pass");
                System.out.println("FOUR_HIGH_LINE single=1 blank; 4 iron -> 4 plates per layout; 8000J; first tight="+firstSmall[0]+"t, gap="+firstLong[0]+"t; copper=1000J");
            }).thenSucceed();
    }

    private static final class Line {
        final GameTestHelper t; final BlockPos first; final int gap;
        BarrelBlockEntity intake,output;
        Line(GameTestHelper t,int z,int gap){this.t=t;first=new BlockPos(3,2,z);this.gap=gap;}
        BlockPos last(){return first.east(1+gap);}
        BarrelBlockEntity box(BlockPos p){t.setBlock(p,Blocks.BARREL);return t.getBlockEntity(p,BarrelBlockEntity.class);}
        void bed(BlockPos p){t.setBlock(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.EAST));}
        int credit(BlockPos p){var abs=t.absolutePos(p);return EnergyBuffer.storedJ(t.getLevel(),abs,t.getLevel().getBlockState(abs));}
        void drive(BlockPos p){
            var pos=p.above().north(2);t.setBlock(pos,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,Direction.SOUTH));
            var at=t.absolutePos(pos);t.assertTrue(EnergyBuffer.storeJ(t.getLevel(),at,t.getLevel().getBlockState(at),10000),"Fuelled a real accumulator");
        }
        int drawn(){return 20000-credit(first.above().north(2))-credit(last().above().north(2));}
        void rough(){
            intake=box(first.west());bed(first);var cap=first.above();
            var head=RollStandBlock.align(t.getLevel(),t.absolutePos(cap),ROLL_STAND.get().defaultBlockState());
            t.assertTrue(head!=null && !head.getValue(RollStandBlock.FINISH),"Single initial roughing stand");t.setBlock(cap,head);drive(first);
        }
        void finish(boolean manual){
            for(int i=1;i<=gap+1;i++)bed(first.east(i));
            var cap=last().above();var at=t.absolutePos(cap);var level=t.getLevel();
            var head=RollStandBlock.align(level,at,ROLL_STAND.get().defaultBlockState());
            t.assertTrue(head!=null && head.getValue(RollStandBlock.FINISH)!=manual,"Only an immediately adjacent roughing stand automatically sets the finishing profile");
            t.setBlock(cap,head);
            if(manual){
                var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"rollsetter"));p.setPos(Vec3.atCenterOf(at.south()));
                var hit=new BlockHitResult(Vec3.atCenterOf(at),Direction.SOUTH,at,false);
                level.getBlockState(at).useWithoutItem(level,p,hit);
                t.assertTrue(level.getBlockState(at).getValue(RollStandBlock.FINISH),"A real empty-hand gear change selects finishing after the two-cell gap");
            }
            drive(last());output=box(last().east());
        }
    }
}
