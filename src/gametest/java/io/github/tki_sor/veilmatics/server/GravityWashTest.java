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
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GravityWashTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),600,0,true)));}
    private static Container store(GameTestHelper h,BlockPos p){h.setBlock(p,Blocks.BARREL);return (Container)h.getLevel().getBlockEntity(h.absolutePos(p));}
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(2,6,4);var a=p.east();var b=a.east().below();var c=b.east().below();
        var iron=Items.IRON_NUGGET;var cu=Items.COPPER_NUGGET;var sand=Items.SAND;
        h.setBlock(p,WASH_HEADWORKS.get());h.setBlock(a,GRAVITY_SCREEN.get());h.setBlock(a.east(),PLANT_FRAME.get());
        h.setBlock(b,GRAVITY_SCREEN.get());h.setBlock(b.east(),WASH_FLUME.get());h.setBlock(c,MAGNETIC_DRUM.get());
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
            System.out.println("VEIL_GRAVITY_WASH: frame carried no water, only one 2kJ/250mB screen worked. Swap it for a real drop: copper and iron screens plus magnetic drum make 22+6 upper,11+3 middle,1 redstone+1 calcite lower; 600mB and 14kJ for the three-stage pass.");
        }).thenSucceed();
    }
}
