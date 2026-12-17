package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ShaftAlternatorTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","field_alternator");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ShaftAlternatorTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),150,0,true)));}
    static void pole(ServerLevel l,BlockPos p,Direction side){l.setBlockAndUpdate(p.relative(side),FIELD_COIL.get().defaultBlockState().setValue(FieldCoilBlock.FACING,side.getOpposite()));}
    static void bed(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,ROTOR_BED.get().defaultBlockState().setValue(RotorBedBlock.FACING,EAST));}
    static int request(ServerLevel l,BlockPos p,int joules,boolean commit){return PowerCableBlock.transfer(l,p.east(),WEST,joules,4000,commit);}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,2,3));
        var a=p.west();var b=p.west(2);var crank=p.west(3);var boiler=p.west(4);
        l.setBlockAndUpdate(boiler.west(),Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(boiler.above(),Blocks.BARREL.defaultBlockState());
        var fuel=(Container)l.getBlockEntity(boiler.above());var water=(Container)l.getBlockEntity(boiler.west());
        fuel.setItem(0,new ItemStack(Items.COAL));water.setItem(0,new ItemStack(Items.WATER_BUCKET));
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        l.setBlockAndUpdate(crank,STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,EAST));
        l.setBlockAndUpdate(p,SHAFT_ALTERNATOR.get().defaultBlockState().setValue(AlternatorBlock.FACING,EAST));
        l.setBlockAndUpdate(p.east(),INDUSTRIAL_ANALYZER.get().defaultBlockState());
        bed(l,a);bed(l,b);pole(l,a,NORTH);int[] residual={0};
        t.startSequence().thenExecuteAfter(15,()->{
            t.assertValueEqual(request(l,p,4000,true),0,"one loose pole cannot generate power");
            pole(l,a,SOUTH);
            t.assertValueEqual(request(l,p,4000,false),750,"paired 1.5 kW stator quotes 750 J in a half second");
            t.assertTrue(fuel.countItem(Items.COAL)==1&&water.countItem(Items.WATER_BUCKET)==1,"preview burns no coal or water");
            t.assertValueEqual(request(l,p,4000,true),750,"actual mechanical drive feeds the electrical bus");
            t.assertTrue(fuel.isEmpty()&&water.countItem(Items.BUCKET)==1,"crank actually opened boiler");
            t.assertValueEqual(request(l,p,4000,true),0,"same pair cannot be paid twice during the slice");
            pole(l,b,UP);pole(l,b,DOWN);
            t.assertValueEqual(AlternatorBlock.shaft(l,p,l.getBlockState(p)).watts(),3000,"second, vertically mounted stator adds real capacity");
            t.assertValueEqual(request(l,p,4000,true),750,"only remaining budget when a new pole is fitted live");
        }).thenExecuteAfter(12,()->{
            int before=EnergyBuffer.storedJ(l,crank,l.getBlockState(crank));
            t.assertValueEqual(request(l,p,777,true),777,"nonintegral load request");
            t.assertValueEqual(before-EnergyBuffer.storedJ(l,crank,l.getBlockState(crank)),1200,"six paid 200 J crank teeth");
            t.assertValueEqual(EnergyBuffer.storedJ(l,p,l.getBlockState(p)),123,"rounding remainder is actual paid energy");
            residual[0]=EnergyBuffer.storedJ(l,crank,l.getBlockState(crank));l.removeBlock(b,false);
            t.assertValueEqual(request(l,p,123,true),0,"a shaft gap opens the alternator even with charge on the commutator");
            bed(l,b);
            t.assertValueEqual(request(l,p,123,true),123,"repaired shaft recovers the exact carry");
            t.assertValueEqual(EnergyBuffer.storedJ(l,crank,l.getBlockState(crank)),residual[0],"no extra steam for the paid remainder");
            t.assertValueEqual(EnergyBuffer.storedJ(l,p,l.getBlockState(p)),0,"no duplicate credit");
        }).thenExecuteAfter(13,()->{
            t.assertTrue(!l.getBlockState(p).getValue(AlternatorBlock.LIT),"open-circuit machine stops displaying work");
            System.out.println("SHAFT_ALTERNATOR_PASS irregular=2 rotors,2 pole_pairs 1.5/3kW paid=2400J mechanical=3200J coal=1 water=1B preview=0 gap=held residue=123J");
        }).thenSucceed();
    }
}
