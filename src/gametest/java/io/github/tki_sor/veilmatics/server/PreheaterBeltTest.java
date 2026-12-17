package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PreheaterBeltTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","preheater_fuel_belt");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PreheaterBeltTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),780,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);var raw=CRUSHED_COPPER.get();
        var coal=net.minecraft.world.item.Items.CHARCOAL;var copper=net.minecraft.world.item.Items.COPPER_INGOT;
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.west(),CHARGE_HATCH.get());h.setBlock(P.east(),CASTING_TAP.get());
        h.setBlock(P.above(),MELT_CRUCIBLE.get());h.setBlock(P.above().west(),HEARTH_WINDING.get());
        // A roof-mounted stove, not a prescribed side or a filled cube.
        h.setBlock(P.above(2),CHARGE_REGENERATOR.get());
        for(int i=1;i<=2;i++){
            var line=P.above(2).south(i);h.setBlock(line.below(),Blocks.STONE);
            h.setBlock(line,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        }
        var roof=p.above(2);var kiln=roof.south(3);h.setBlock(P.above(2).south(3),CHARCOAL_KILN.get());
        var kt=MachinePorts.resolve(l,kiln,l.getBlockState(kiln));
        h.assertTrue(kt.side(MachinePorts.Role.PRODUCT)==NORTH,"Kiln mouth faces the belt");
        var log=kiln.relative(kt.side(MachinePorts.Role.FEED));var grate=kiln.relative(kt.side(MachinePorts.Role.FUEL));
        l.setBlockAndUpdate(log,Blocks.BARREL.defaultBlockState());l.setBlockAndUpdate(grate,Blocks.BARREL.defaultBlockState());
        var logs=(net.minecraft.world.Container)l.getBlockEntity(log);var starter=(net.minecraft.world.Container)l.getBlockEntity(grate);
        logs.setItem(0,net.minecraft.world.item.Items.OAK_LOG.getDefaultInstance());starter.setItem(0,net.minecraft.world.item.Items.COAL.getDefaultInstance());
        h.setBlock(P.west(2),Blocks.BARREL);h.setBlock(P.east(2),Blocks.BARREL);
        var feed=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));var finish=(net.minecraft.world.Container)l.getBlockEntity(p.east(2));
        var core=ProcessBuffer.get(l,p,true);var brick=ProcessBuffer.get(l,roof,true);fill(h,core,250);core.store(2400);VoxelPlant.refresh(l,p);
        h.startSequence().thenWaitUntil(()->h.assertTrue(brick.hatch!=null&&brick.hatch.tray(MachinePorts.Role.FUEL).countItem(coal)==1,
                      "Timber was carbonized and charcoal reached the roof on two belts"))
        .thenExecute(()->{
            h.assertValueEqual(logs.countItem(net.minecraft.world.item.Items.OAK_LOG),0,"Kiln took one log");
            h.assertValueEqual(starter.countItem(net.minecraft.world.item.Items.COAL),0,"Kiln paid its ignition coal");
            h.assertValueEqual(brick.blastCredit,0,"Delivering fuel does not light the bath");
            h.assertValueEqual(core.joules(),2400,"No furnace stock, no charge");
            h.assertTrue(!WorkshopHatch.accepts(l,brick,SOUTH,coal.getDefaultInstance(),false),"One-place hearth pocket");
            h.assertTrue(!WorkshopHatch.accepts(l,brick,SOUTH,raw.getDefaultInstance(),false),"Grate rejects ore");
            var reg=l.registryAccess();var saved=brick.saveWithoutMetadata(reg);brick.hatch=null;
            brick.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,saved));
            h.assertValueEqual(brick.hatch.tray(MachinePorts.Role.FUEL).countItem(coal),1,"Unburned charcoal survives save");
            feed.setItem(0,new net.minecraft.world.item.ItemStack(raw,4));
        }).thenWaitUntil(()->h.assertValueEqual(finish.countItem(copper),5,"Real preheated cast"))
        .thenExecute(()->{
            h.assertTrue(brick.hatch.tray(MachinePorts.Role.FUEL).isEmpty(),"Only the real piece burned");
            h.assertValueEqual(brick.blastCredit,5,"Five shares remain");
            h.assertValueEqual(core.joules(),0,"Winding took 2.4 kJ");h.assertValueEqual(core.waterMb(),0,"Spent 250mB of water");
            System.out.println("VEIL_FOUNDRY_BELT: 1 log + 1 ignition coal -> charcoal kiln -> 2 moving belts -> roof grate; 4 crushed copper + 2.4kJ + 250mB -> 5 ingots, 5 residual heat shares. Saved full pocket rejected a second fuel and wrong ore.");
        }).thenSucceed();
    }
    private static void fill(GameTestHelper h,ProcessBuffer b,int n){
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(b.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),n,tx),n,"Real quench reservoir");
            tx.commit();
        }
    }
}
