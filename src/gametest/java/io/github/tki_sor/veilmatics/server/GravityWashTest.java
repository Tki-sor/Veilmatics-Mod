package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GravityWashTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","descending_wash_floor");
    private static final Identifier WIDE=Identifier.fromNamespaceAndPath("veilmatics","wide_wash_bank");
    private static final Identifier LAND=Identifier.fromNamespaceAndPath("veilmatics","wash_live_conveyors");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,GravityWashTest::run);r.register(WIDE,GravityWashTest::wide);r.register(LAND,GravityWashTest::land);});}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),600,0,true)));
        e.registerTest(WIDE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,WIDE),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),500,0,true)));
        e.registerTest(LAND,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,LAND),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    private static Container store(GameTestHelper h,BlockPos p){h.setBlock(p,Blocks.BARREL);return (Container)h.getLevel().getBlockEntity(h.absolutePos(p));}
    private static void belt(GameTestHelper h,BlockPos p,net.minecraft.core.Direction d){
        h.setBlock(p.below(),Blocks.STONE);h.setBlock(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));
    }
    private static void land(GameTestHelper h){
        var l=h.getLevel();var a=new BlockPos(4,4,4);var pump=a.west();var front=a.north();var tail=a.below();
        h.setBlock(pump,WASH_HEADWORKS.get());h.setBlock(a,GRAVITY_SCREEN.get());
        belt(h,a.south(),net.minecraft.core.Direction.NORTH);belt(h,front,net.minecraft.core.Direction.SOUTH);belt(h,tail,net.minecraft.core.Direction.EAST);
        var feed=store(h,a.south(2));feed.setItem(0,new ItemStack(CRUSHED_COPPER.get(),2));
        var tailStore=store(h,tail.east());var core=ProcessBuffer.get(l,h.absolutePos(pump),true);var head=ProcessBuffer.get(l,h.absolutePos(a),true);
        try(var tx=Transaction.openRoot()){h.assertValueEqual(core.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"Two real charges of water");tx.commit();}
        core.store(4000);VoxelPlant.refresh(l,h.absolutePos(pump));
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(head.workshop().tray(MachinePorts.Role.FEED).countItem(CRUSHED_COPPER.get()),1,"First real ore entered from rear belt"))
        .thenExecuteAfter(32,()->{
            h.assertValueEqual(core.joules(),4000,"Back-fed belt cannot buy screen work");
            h.assertValueEqual(core.waterMb(),500,"An unfinished discharge cannot consume water");
            belt(h,front,net.minecraft.core.Direction.NORTH);
        }).thenWaitUntil(()->h.assertValueEqual(tailStore.countItem(Items.IRON_NUGGET),3,"Falling light fraction uses lower separate belt"))
        .thenExecute(()->{
            h.assertValueEqual(core.joules(),2000,"Blocked front belt has paid just the first lot");h.assertValueEqual(core.waterMb(),250,"Only one washing charge consumed");
            h.assertValueEqual(head.workshop().tray(MachinePorts.Role.PRODUCT).countItem(Items.COPPER_NUGGET),10,"One on the belt, remaining ten in physical front pocket");
            var reg=l.registryAccess();var tag=head.saveWithoutMetadata(reg);
            head.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,tag));
            h.assertValueEqual(head.workshop().tray(MachinePorts.Role.PRODUCT).countItem(Items.COPPER_NUGGET),10,"Paid but blocked fraction survives reload");
            store(h,front.north());
        }).thenWaitUntil(()->{
            var main=(Container)l.getBlockEntity(h.absolutePos(front.north()));
            h.assertValueEqual(main.countItem(Items.COPPER_NUGGET),22,"Both heavy concentrates left on front conveyor");
            h.assertValueEqual(tailStore.countItem(Items.IRON_NUGGET),6,"Both tailings left below");
            h.assertValueEqual(main.countItem(Items.IRON_NUGGET)+tailStore.countItem(Items.COPPER_NUGGET),0,"No cross-delivery");
        }).thenExecute(()->{
            h.assertTrue(feed.isEmpty()&&head.workshop().tray(MachinePorts.Role.FEED).isEmpty(),"Real input exhausted");
            h.assertValueEqual(core.joules(),0,"Exactly 4kJ");h.assertValueEqual(core.waterMb(),0,"Exactly 500mB");
            System.out.println("VEIL_SCREEN_CUTS: 2 crushed copper physically fed by belt; reverse front refused, blocked front kept 10 through save; 22 copper via front belt and 6 iron via underbelt; 4 kJ paid and 500 mB consumed.");
        }).thenSucceed();
    }
    private static void wide(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(1,4,3);var a=p.east();var b=a.east();var f=GravityWash.Deck.FACING;
        h.setBlock(p,WASH_HEADWORKS.get());h.setBlock(a,GRAVITY_SCREEN.get());
        h.setBlock(b,GRAVITY_SCREEN.get().defaultBlockState().setValue(f,net.minecraft.core.Direction.SOUTH));
        var ai=store(h,a.south());var ao=store(h,a.north());var bi=store(h,b.south());var bo=store(h,b.north());
        ai.setItem(0,new ItemStack(CRUSHED_COPPER.get()));bi.setItem(0,new ItemStack(CRUSHED_IRON.get()));
        var pos=h.absolutePos(p);var core=ProcessBuffer.get(l,pos,true);var mask=GravityWash.Screen.BANK;
        try(var tx=Transaction.openRoot()){h.assertValueEqual(core.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),750,tx),750,"Water at pump");tx.commit();}
        core.store(6000);VoxelPlant.refresh(l,pos);
        h.assertValueEqual(l.getBlockState(h.absolutePos(a)).getValue(mask),0,"Opposing side walls stay closed");
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(ao.countItem(Items.COPPER_NUGGET),11,"Only first deck runs"))
        .thenExecute(()->{
            h.assertValueEqual(core.waterMb(),500,"Only first fresh stream paid");h.assertValueEqual(core.joules(),4000,"Opposing deck spent nothing");
            h.assertValueEqual(bi.countItem(CRUSHED_IRON.get()),1,"Second charge intact");ai.setItem(0,new ItemStack(CRUSHED_COPPER.get()));
            h.setBlock(b,GRAVITY_SCREEN.get().defaultBlockState());VoxelPlant.refresh(l,pos);
            var ea=l.getBlockState(h.absolutePos(a));var eb=l.getBlockState(h.absolutePos(b));
            h.assertValueEqual(ea.getValue(mask),2,"Eastern open side");h.assertValueEqual(eb.getValue(mask),1,"Western open side");
            h.assertValueEqual(((GravityWash.Screen)eb.getBlock()).planState(eb).getValue(mask),0,"Blueprint recomputes bank at destination");
        }).thenWaitUntil(()->h.assertValueEqual(bo.countItem(Items.IRON_NUGGET),11,"Second lane can now wash"))
        .thenExecute(()->{
            h.assertValueEqual(ao.countItem(Items.COPPER_NUGGET),22,"First lane worked twice");h.assertValueEqual(ao.countItem(Items.IRON_NUGGET),6,"Upper tailings");
            h.assertValueEqual(bo.countItem(Items.COPPER_NUGGET),3,"Second tailings");h.assertTrue(ai.isEmpty()&&bi.isEmpty(),"Both real feeds consumed");
            h.assertValueEqual(core.joules(),0,"Two lanes each spent two kilojoules");h.assertValueEqual(core.waterMb(),0,"No horizontal water multiplication");
            h.setBlock(b,Blocks.AIR);VoxelPlant.refresh(l,pos);h.assertValueEqual(l.getBlockState(h.absolutePos(a)).getValue(mask),0,"Dismantled bank closes up");
            System.out.println("VEIL_WIDE_BANK: reversed neighbor withheld; realigned bank handles two lots at 500mB/4kJ, separate concentrates + tailings; removing a lane closes the wall.");
        }).thenSucceed();
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(2,6,4);var a=p.east();var b=a.east().below();var c=b.east().below();
        var iron=Items.IRON_NUGGET;var cu=Items.COPPER_NUGGET;var sand=Items.SAND;
        h.setBlock(p,WASH_HEADWORKS.get());h.setBlock(a,GRAVITY_SCREEN.get());h.setBlock(a.east(),PLANT_FRAME.get());
        h.setBlock(b,GRAVITY_SCREEN.get());h.setBlock(b.east(),WASH_FLUME.get());h.setBlock(c,MAGNETIC_DRUM.get());
        // The water must fall through a true tailrace into a real two-tier still.
        var tail=c.east().below();var still=tail.east(2);
        h.setBlock(c.east(),WASH_FLUME.get());h.setBlock(tail,WASH_FLUME.get());
        h.setBlock(tail.east(),WASH_GALLERY.get());h.setBlock(tail.east().above(),WASH_GALLERY.get());
        h.setBlock(still,REFLUX_STILL.get());
        var receiver=(RefluxDrive)l.getBlockEntity(h.absolutePos(still));
        var ai=store(h,a.south());var ao=store(h,a.north());var bi=store(h,b.south());var bo=store(h,b.north());
        var ci=store(h,c.south());var co=store(h,c.north());var mid=ProcessBuffer.get(l,h.absolutePos(b),true);
        ai.setItem(0,new ItemStack(CRUSHED_COPPER.get()));bi.setItem(0,new ItemStack(CRUSHED_IRON.get()));ci.setItem(0,new ItemStack(sand,4));
        var pos=h.absolutePos(p);var bank=ProcessBuffer.get(l,pos,true);
        try(var tx=Transaction.openRoot()){h.assertValueEqual(bank.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),850,tx),850,"Real headworks water");tx.commit();}
        bank.store(16000);VoxelPlant.refresh(l,pos);
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(ao.countItem(cu),11,"First exposed deck washed its concentrate"))
        .thenExecute(()->{
            h.assertValueEqual(ao.countItem(iron),3,"Light fraction retained");
            h.assertValueEqual(bank.waterMb(),600,"Only upper screen wets while the join is a solid frame");
            h.assertValueEqual(bank.joules(),14000,"Only one actual screen uses power");
            h.assertValueEqual(receiver.pendingMb(),0,"Disconnected upper screen cannot book water in the lower tailrace");
            h.assertValueEqual(mid.joules(),0,"A frame carries no hydraulic pulse");h.assertTrue(bo.isEmpty()&&co.isEmpty(),"Lower floors still dry");
            ai.setItem(0,new ItemStack(CRUSHED_COPPER.get()));
            h.setBlock(a.east(),WASH_FLUME.get());VoxelPlant.refresh(l,pos);
            var circuit=GravityWash.map(VoxelPlant.read(l,pos));
            h.assertTrue(circuit.first().equals(java.util.List.of(h.absolutePos(a)))&&circuit.below().get(h.absolutePos(a)).contains(h.absolutePos(b))&&
                circuit.below().get(h.absolutePos(b)).contains(h.absolutePos(c)),"Low drum requires two real drops");
        }).thenWaitUntil(()->h.assertValueEqual(co.countItem(Items.REDSTONE),1,"Lower magnetic cut actually completed"))
        .thenExecute(()->{
            h.assertValueEqual(ao.countItem(cu),22,"Two upper copper lots");h.assertValueEqual(ao.countItem(iron),6,"Upper tailings");
            h.assertValueEqual(bo.countItem(iron),11,"Middle iron concentrate");h.assertValueEqual(bo.countItem(cu),3,"Middle copper tailings");
            h.assertValueEqual(co.countItem(Items.CALCITE),1,"Real magnetic coproduct");h.assertTrue(ai.isEmpty()&&bi.isEmpty()&&ci.isEmpty(),"Actual three separate feeds depleted");
            h.assertValueEqual(bank.waterMb(),0,"Three staged decks share 600 mB, not 1000 mB as separate circuits");
            h.assertValueEqual(bank.joules(),0,"Upper 2 kJ, middle 2 kJ, lower 10 kJ; no free mechanical work");
            h.assertValueEqual(receiver.pendingMb(),360,"One 600mB stream paid once; two-tier recovery yields 360mB pending");
            System.out.println("VEIL_TAILRACE disconnected upper paid 250mB, 0mB recovered. Connected 3-stage stream paid 600mB, single two-tier still received 360mB.");
            System.out.println("VEIL_GRAVITY_WASH: frame carried no water, only one 2kJ/250mB screen worked. Swap it for a real drop: copper and iron screens plus magnetic drum make 22+6 upper,11+3 middle,1 redstone+1 calcite lower; 600mB and 14kJ for the three-stage pass.");
        }).thenSucceed();
    }
}
