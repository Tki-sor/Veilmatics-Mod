package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A real open 3×3×3 plant runs straight from one conveyor into another.
/// Only charge, water and generator fuel are supplied, never the output.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class CastRibbonTests {
    private static final Identifier NAME=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"volume_furnace_ribbons");
    private static final BlockPos O=new BlockPos(4,2,5);
    private static final BlockPos CHARGE=O.above(), TAP=O.above().east(2);
    private static final BlockPos RAW=CHARGE.north(2), OUT=TAP.north(2);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(NAME,CastRibbonTests::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(NAME);
        e.registerTest(NAME,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,NAME),
            new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),720,0,true)));
    }
    private static void belt(GameTestHelper h,BlockPos p,Direction d){
        h.setBlock(p.below(),Blocks.STONE);
        h.setBlock(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));
    }
    private static BarrelBlockEntity box(GameTestHelper h,BlockPos p){
        h.setBlock(p,Blocks.BARREL);return h.getBlockEntity(p,BarrelBlockEntity.class);
    }
    private static int tray(GameTestHelper h,BlockPos p,MachinePorts.Role role){
        var b=h.getBlockEntity(p,ProcessBuffer.class);
        return b.hatch==null?0:b.hatch.tray(role).getItem(0).getCount();
    }
    private static int energy(GameTestHelper h,BlockPos p){
        return EnergyBuffer.storedJ(h.getLevel(),h.absolutePos(p),h.getBlockState(p));
    }

    private static void run(GameTestHelper h){
        var l=h.getLevel();var burner=O.below().west();
        h.setBlock(burner,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.EAST)
                .setValue(SteamGeneratorBlock.CHARGE,7));
        h.setBlock(O.below(),POWER_CABLE.get());
        for(int x=0;x<3;x++)for(int y=0;y<3;y++)for(int z=0;z<3;z++)
            if(y==0||x==0&&z==2||x==2&&z==2||y==2&&z==2)h.setBlock(O.offset(x,y,z),PLANT_FRAME.get());
        h.setBlock(O,INDUCTION_HEARTH.get());h.setBlock(CHARGE,CHARGE_HATCH.get());h.setBlock(TAP,CASTING_TAP.get());
        h.setBlock(O.offset(1,1,0),MELT_CRUCIBLE.get());h.setBlock(O.east(),HEARTH_WINDING.get());
        belt(h,CHARGE.north(),Direction.SOUTH);
        var source=box(h,RAW);
        source.setItem(0,new ItemStack(CRUSHED_COPPER.get(),4));
        belt(h,TAP.north(),Direction.SOUTH); // Reverse is not an available outlet.
        h.setBlock(OUT,Blocks.STONE); // Later jam a real outgoing parcel at the far end.
        var shell=VoxelPlant.refresh(l,h.absolutePos(O));
        h.assertTrue(shell.formed()&&shell.bounds().x()==3&&shell.bounds().y()==3&&shell.bounds().z()==3,"Unformed open cube.");
        var water=l.getCapability(Capabilities.Fluid.BLOCK,h.absolutePos(O),Direction.WEST);
        h.assertTrue(water!=null,"Missing actual coolant socket");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(water.insert(0,FluidResource.of(Fluids.WATER),750,tx),750,"Water into real socket");
            tx.commit();
        }
        h.startSequence().thenWaitUntil(()->{
            h.assertValueEqual(tray(h,CHARGE,MachinePorts.Role.FEED),4,"Four ore pieces came from the real supply belt");
        }).thenExecuteAfter(30,()->{
            h.assertTrue(source.isEmpty()&&energy(h,burner)==28_000&&ProcessBuffer.water(l,h.absolutePos(O))==750,
                    "Reversed output ribbon must spend no fuel or coolant");
            h.assertValueEqual(tray(h,TAP,MachinePorts.Role.PRODUCT),0,"Closed belt has not poured a lot");
            belt(h,TAP.north(),Direction.NORTH);
        }).thenWaitUntil(()->{
            h.assertValueEqual(tray(h,TAP,MachinePorts.Role.PRODUCT),4,"One real ingot has left the five-ingot tap");
        }).thenExecuteAfter(45,()->{
            h.assertValueEqual(tray(h,TAP,MachinePorts.Role.PRODUCT),4,"Four ingots retained while real cargo blocks the belt");
            h.assertValueEqual(tray(h,CHARGE,MachinePorts.Role.FEED),0,"Debit exactly four ores");
            h.assertValueEqual(energy(h,burner),19_600,"Heat costs exactly 8400 J");
            h.assertValueEqual(ProcessBuffer.water(l,h.absolutePos(O)),500,"Heat costs exactly 250mB");
            box(h,OUT);
        }).thenWaitUntil(()->{
            h.assertValueEqual(h.getBlockEntity(OUT,BarrelBlockEntity.class).countItem(Items.COPPER_INGOT),5,"All poured ingots arrived on the conveyor");
            h.assertValueEqual(tray(h,TAP,MachinePorts.Role.PRODUCT),0,"No remaining inventory at the tap");
        }).thenExecute(()->{
            System.out.println("VEIL_CAST_RIBBON: 4 physical crushed copper by belt into a formed 3x3x3 furnace -> 5 real belt parcels; reversed belt spent nothing, 4 pieces held while first blocked; clear -> exactly 5 copper ingots. 8.4kJ + 250mB.");
        }).thenSucceed();
    }
}
