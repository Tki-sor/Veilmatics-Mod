package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class RotorTakeoffTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","mixed_shaft_works");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RotorTakeoffTests::mixed));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),245,0,true)));}
    static Container barrel(ServerLevel level,BlockPos at,ItemStack goods) {
        level.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var inventory=(Container)level.getBlockEntity(at);
        inventory.setItem(0,goods);return inventory;
    }
    static void mixed(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,2,4));
        var drum=p.west();var crank=p.west(2);var boiler=p.west(3);
        var ram=drum.above(2);var mill=p.east(2);
        var fuel=barrel(l,boiler.above(),new ItemStack(Items.COAL));
        var water=barrel(l,boiler.west(),new ItemStack(Items.WATER_BUCKET));
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        l.setBlockAndUpdate(crank,STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,EAST));
        l.setBlockAndUpdate(p,SHAFT_ALTERNATOR.get().defaultBlockState().setValue(AlternatorBlock.FACING,EAST));
        ShaftAlternatorTests.bed(l,drum);ShaftAlternatorTests.pole(l,drum,NORTH);ShaftAlternatorTests.pole(l,drum,SOUTH);
        var tap=ROTOR_TAKEOFF.get().defaultBlockState();
        l.setBlockAndUpdate(drum.above(),tap.setValue(RotorTakeoffBlock.FACING,NORTH));
        l.setBlockAndUpdate(ram,MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,NORTH));
        var iron=barrel(l,ram.south(),new ItemStack(Items.IRON_INGOT));var plates=barrel(l,ram.north(),ItemStack.EMPTY);
        l.setBlockAndUpdate(p.east(),POWER_CABLE.get().defaultBlockState());
        var draw=WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,NORTH);
        l.setBlockAndUpdate(mill,draw);MachinePorts.resolve(l,mill,draw).with(POWER,WEST).with(FEED,SOUTH).with(PRODUCT,NORTH).write(l,mill,draw);
        var strips=barrel(l,mill.south(),new ItemStack(COPPER_STRIP.get(),3));var wires=barrel(l,mill.north(),ItemStack.EMPTY);
        t.startSequence().thenWaitUntil(()->{
            t.assertValueEqual(wires.countItem(COPPER_WIRE.get()),6,"live electrical wire mill delivers");
        }).thenExecute(()->{
            t.assertTrue(strips.isEmpty()&&plates.isEmpty()&&iron.countItem(Items.IRON_INGOT)==1,"misaligned radial branch does not take power");
            t.assertValueEqual(EnergyBuffer.storedJ(l,p,l.getBlockState(p)),0,"no rounded-up electrical credit left");
            t.assertValueEqual(EnergyBuffer.storedJ(l,crank,l.getBlockState(crank)),3000,"1500 J through the line cost 2000 J of the original steam admission");
            l.setBlockAndUpdate(drum.above(),tap.setValue(RotorTakeoffBlock.FACING,UP));
        }).thenWaitUntil(()->t.assertValueEqual(plates.countItem(IRON_PLATE.get()),1,"press upstairs completes on the same real crank"))
          .thenExecute(()->{
            var rotor=(AlternatorBlock.CoilBuffer)l.getBlockEntity(p);
            t.assertTrue(rotor.mechanicalW(l.getGameTime())>0,"meter witnesses actual work to the upper press");
            t.assertTrue(!l.getBlockState(p).getValue(AlternatorBlock.LIT),"mechanical work does not light the electrical output lamp");
          })
          .thenExecuteAfter(15,()->{
            t.assertTrue(iron.isEmpty()&&fuel.isEmpty()&&water.countItem(Items.BUCKET)==1,"single firebox and no material shortcut");
            t.assertValueEqual(l.getBlockState(boiler).getValue(SteamGeneratorBlock.CHARGE),6,"two steam admissions in total");
            t.assertValueEqual(EnergyBuffer.storedJ(l,crank,l.getBlockState(crank)),4400,"10000 J minus 2000 J electrical work and 3600 J mechanical work");
            t.assertValueEqual(wires.countItem(COPPER_WIRE.get()),6,"no repeated wire production");
            t.assertValueEqual(((AlternatorBlock.CoilBuffer)l.getBlockEntity(p)).mechanicalW(l.getGameTime()),0,"no phantom mechanical load after work stops");
            l.removeBlock(crank,false);
            t.assertTrue(RotorTakeoffBlock.resolve(l,drum.above(),UP)==null,"breaking the crank disables the takeoff without touching the press");
            System.out.println("MIXED_SHAFT_WORKS_PASS one coal/1B, 2 admissions=10000J; 3 strips->6 wire at 1500J/2000J shaft, 1 ingot->1 plate at 3600J shaft, 4400J held; wrong face and broken crank stopped");
        }).thenSucceed();
    }
}
