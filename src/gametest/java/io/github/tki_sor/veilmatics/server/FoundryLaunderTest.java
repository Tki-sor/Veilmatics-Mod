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
public final class FoundryLaunderTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_hot_launder");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryLaunderTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),260,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.west(),CHARGE_HATCH.get());
        h.setBlock(P.east(),CASTING_TAP.get());h.setBlock(P.above(),MELT_CRUCIBLE.get());
        h.setBlock(P.west().above(),HEARTH_WINDING.get());h.setBlock(P.west(2),Blocks.BARREL);
        var turn=P.east(2);
        var caster=turn.north();
        h.setBlock(turn,CASTING_TROUGH.get().defaultBlockState().setValue(CastingTroughBlock.FACING,WEST));
        h.setBlock(caster,CONTINUOUS_CASTER.get());
        h.setBlock(caster.north(),Blocks.BARREL);
        var end=h.absolutePos(caster);
        var mill=ProcessBuffer.get(l,end,true);
        var state=l.getBlockState(end);
        var ports=MachinePorts.resolve(l,end,state).with(MachinePorts.Role.FEED,SOUTH).with(MachinePorts.Role.PRODUCT,NORTH);
        h.assertTrue(ports.holds(l,end,state)||ports.write(l,end,state),"Casting basin ports");
        var bin=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));
        var out=(net.minecraft.world.Container)l.getBlockEntity(end.north());
        var raw=CRUSHED_COPPER.get();var copper=net.minecraft.world.item.Items.COPPER_INGOT;
        bin.setItem(0,new net.minecraft.world.item.ItemStack(raw,4));
        var buffer=ProcessBuffer.get(l,p,true);
        buffer.store(8400);fill(h,buffer,250);VoxelPlant.refresh(l,p);
        var basin=mill.workshop().tray(MachinePorts.Role.FEED);
        h.startSequence().thenIdle(20).thenExecute(()->{
            h.assertValueEqual(bin.countItem(raw),4,"Reversed channel took ore");
            h.assertValueEqual(buffer.joules(),8400,"Reversed channel took heat");
            h.setBlock(turn,CASTING_TROUGH.get().defaultBlockState().setValue(CastingTroughBlock.FACING,NORTH));
            basin.setItem(0,new net.minecraft.world.item.ItemStack(copper,13)); // Three spaces cannot hold a five-ingot heat.
        }).thenIdle(30).thenExecute(()->{
            h.assertValueEqual(buffer.joules(),8400,"Overbooking the continuous-caster basin");
            h.assertValueEqual(buffer.waterMb(),250,"Wrongly charged coolant");
            basin.clearContent();
        }).thenWaitUntil(()->{
            h.assertValueEqual(basin.countItem(copper),5,"The actual heat took the corner into the casting basin");
        }).thenExecute(()->{
            h.assertValueEqual(buffer.joules(),0,"Melt power");h.assertValueEqual(buffer.waterMb(),0,"Melt coolant");
            h.assertValueEqual(bin.countItem(raw),0,"No duplicate intake");
            h.assertValueEqual(io.github.tki_sor.veilmatics.simulation.CastingRun.warm(mill.casting,l.getGameTime()),5,"Complete hot charge");
            fill(h,mill,125);mill.store(2000); // A single warm strip costs 2kJ; a cold strip needs 4kJ.
        }).thenWaitUntil(()->{
            h.assertValueEqual(out.countItem(COPPER_STRIP.get()),1,"Fresh metal can really be cast on the lower energy budget");
        }).thenExecute(()->{
            h.assertValueEqual(basin.countItem(copper),4,"Only one ingot paid");
            h.assertValueEqual(mill.joules(),0,"Only the 2kJ hot casting allowance");
            h.assertValueEqual(mill.waterMb(),0,"One strip consumed the same 125mB quench");
            System.out.println("VEIL_HOT_CAST: blocked/full takes zero; 4 crushed copper,8400J+250mB → 5 molten charges; 2000J+125mB → 1 strip,4 ingots remaining");
        }).thenSucceed();
    }
    private static void fill(GameTestHelper h,ProcessBuffer b,int n){
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(b.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),n,tx),n,"Real quench reservoir");
            tx.commit();
        }
    }
}
