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
public final class FoundryJacketTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_remote_cooling");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryJacketTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),260,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.west(),CHARGE_HATCH.get());h.setBlock(P.south(),CASTING_TAP.get());
        h.setBlock(P.above(),MELT_CRUCIBLE.get());h.setBlock(P.above().west(),HEARTH_WINDING.get());
        h.setBlock(P.east(),PLANT_FRAME.get());h.setBlock(P.east(2),FOUNDRY_TUYERE.get());
        var s=l.getBlockState(p);var ports=MachinePorts.resolve(l,p,s).with(MachinePorts.Role.WATER,NORTH);
        h.assertTrue(ports.holds(l,p,s)||ports.write(l,p,s),"Could not set the inlet");
        VoxelPlant.refresh(l,p);
        for(int x=0;x<=2;x++)h.setBlock(P.north().east(x),FLUID_PIPE.get());
        // Same physical hearth: two neighbours on a corner merge two refractory
        // lips; diagonal contact and a frame never open the bath. Surveying
        // after removal restores the missing edge before the next work cycle.
        var pot=P.above();h.setBlock(pot.north(),MELT_CRUCIBLE.get());h.setBlock(pot.east(),MELT_CRUCIBLE.get());
        VoxelPlant.refresh(l,p);
        h.assertValueEqual(h.getBlockState(pot).getValue(OpenCrucible.SEAMS),3,"Shared north/east upper furnace rim");
        h.assertValueEqual(h.getBlockState(pot.north()).getValue(OpenCrucible.SEAMS),4,"Reciprocal wall opening");
        h.setBlock(pot.north(),PLANT_FRAME.get());VoxelPlant.refresh(l,p);
        h.assertValueEqual(h.getBlockState(pot).getValue(OpenCrucible.SEAMS),2,"Replacing a vessel with a frame restores its retaining rim");
        var port=p.east(2);
        var jacket=l.getCapability(Capabilities.Fluid.BLOCK,port,EAST);
        h.assertTrue(jacket!=null&&l.getCapability(Capabilities.Fluid.BLOCK,port,WEST)==null,"Interior face opened or exterior face missing");
        var water=FluidResource.of(Fluids.WATER);var lava=FluidResource.of(Fluids.LAVA);
        h.assertValueEqual(jacket.getCapacityAsLong(0,water),8000L,"Jacket reports the real controller tank");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(jacket.insert(0,lava,100,tx),0,"Lava must not enter");
            h.assertValueEqual(jacket.insert(0,water,500,tx),500,"Simulated water stroke");
        }
        h.assertValueEqual(ProcessBuffer.water(l,p),0,"Aborted stroke leaked");
        var shared=FluidLine.fromPipe(l,p.north().east());
        h.assertValueEqual(shared.machines(),1,"Loop contacted twice; tank must be counted once");
        h.assertValueEqual(shared.capacity(),8000,"Controller plus remote flange is not 16 buckets");
        h.assertValueEqual(shared.supply(6500,null),6500,"Pump connects to measured tank");
        h.assertValueEqual(ProcessBuffer.water(l,p),6500,"Liquid landed at the real furnace");
        h.setBlock(P.east(),Blocks.AIR);VoxelPlant.refresh(l,p);VoxelPlant.refresh(l,port);
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(jacket.insert(0,water,1000,tx),0,"Old handle crossed an open seam");
            tx.commit();
        }
        h.setBlock(P.east(),PLANT_FRAME.get());VoxelPlant.refresh(l,p);
        h.setBlock(P.north(),Blocks.AIR);h.setBlock(P.north().east(),Blocks.AIR);h.setBlock(P.north().east(2),Blocks.AIR);
        // The shared slot contains only this offset, isolated water bore.
        var inlet=port.east();
        var mask=LoomPart.bit(WEST)|LoomPart.bit(EAST);
        h.assertTrue(Conduits.set(l,inlet,java.util.List.of(new LoomPart(4,LoomPart.Kind.WATER,8,3,8,mask,0,63,63,true)),false),"Water lane installation");
        var bore=l.getCapability(Capabilities.Fluid.BLOCK,inlet,EAST);
        h.assertTrue(bore!=null,"Shared water lane unavailable");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(bore.insert(0,water,2000,tx),1500,"Remaining tank room through a shared lane");
            h.assertValueEqual(jacket.extract(0,water,1000,tx),0,"A feed is not a drain");
            tx.commit();
        }
        h.assertValueEqual(ProcessBuffer.water(l,p),8000,"Shared and ordinary pipe patched into the same reservoir");
        System.out.println("VEIL_FOUNDRY_WATER: core plus remote counted once; 6500 mB ordinary, 1500 mB offset shared lane, zero after split/abort, no lava or draw");
        // One paid batch, with two different settling towers looking at
        // two real outside wall faces. Only the more effective one receives it.
        h.setBlock(P.east(2).north(),WASH_GALLERY.get());
        h.setBlock(P.east(2).north().above(),WASH_GALLERY.get());
        h.setBlock(P.east(2).north(2),REFLUX_STILL.get());
        h.setBlock(P.east(2).south(),WASH_GALLERY.get());
        h.setBlock(P.east(2).south(2),REFLUX_STILL.get());
        h.setBlock(P.west(2),Blocks.BARREL);h.setBlock(P.south(2),Blocks.BARREL);
        var feed=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));
        var output=(net.minecraft.world.Container)l.getBlockEntity(p.south(2));
        feed.setItem(0,new net.minecraft.world.item.ItemStack(CRUSHED_COPPER.get(),4));
        var actual=l.getBlockState(p);
        var power=MachinePorts.resolve(l,p,actual).with(MachinePorts.Role.POWER,DOWN);
        h.assertTrue(power.holds(l,p,actual)||power.write(l,p,actual),"Electrical input");
        h.setBlock(P.below(),POWER_CABLE.get());
        h.setBlock(P.below().west(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,3));
        h.startSequence().thenWaitUntil(()->{
            h.assertValueEqual(output.countItem(net.minecraft.world.item.Items.COPPER_INGOT),5,"Real four-share copper heat");
        }).thenExecute(()->{
            var high=(RefluxDrive)l.getBlockEntity(port.north(2));
            var low=(RefluxDrive)l.getBlockEntity(port.south(2));
            h.assertValueEqual(ProcessBuffer.water(l,p),7750,"One cooling bill paid");
            h.assertValueEqual(high.pendingMb(),150,"Two-tier return captures 60% of the 250mB debit");
            h.assertValueEqual(low.pendingMb(),0,"One melt cannot fund two returns");
            System.out.println("VEIL_SHARED_BATH: corner opens N/E, fitting a frame closes N; five copper ingots, exactly 250mB spent and 150mB recovered once");
        }).thenSucceed();
    }
}
