package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PipeViseTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","machined_foundry_jacket");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PipeViseTests::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID), new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),550,0,true)));}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var c=new BlockPos(3,3,4);var k=t.absolutePos(c);var v=t.absolutePos(c.east());var inlet=t.absolutePos(c.east().south());
        t.setBlock(c,PRECISION_WORKS.get());t.setBlock(c.above(),PLANT_FRAME.get());t.setBlock(c.east(),PIPE_VISE.get());t.setBlock(c.east(2),BORING_SLIDE.get());
        t.setBlock(c.east().south(),MACHINING_PORT.get());t.setBlock(c.east(2).north(),Blocks.BARREL);
        var out=(Container)l.getBlockEntity(t.absolutePos(c.east(2).north()));
        var power=t.absolutePos(c.west(2));l.setBlockAndUpdate(power,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        l.setBlockAndUpdate(k.west(),PowerCableBlock.connections(l,k.west(),POWER_CABLE.get().defaultBlockState(),java.util.Set.of()));
        t.assertTrue(EnergyBuffer.storeJ(l,power,l.getBlockState(power),24000) && VoxelPlant.refresh(l,k).formed(),"Finite power, real cutter, open part-clamping station");
        var hatch=ProcessBuffer.get(l,inlet,false);
        for(var item:new Item[]{IRON_BLANK.get(),FLUID_PIPE_ITEM.get(),FLUID_PIPE_ITEM.get(),COPPER_STRIP.get()})
            t.assertTrue(WorkshopHatch.accepts(l,hatch,SOUTH,new ItemStack(item),true),"Failed to deliver "+item);
        var layout=new BlockPos(9,3,10);var furnace=t.absolutePos(layout);var joint=furnace.east();var jacket=joint.east();
        t.setBlock(layout,INDUCTION_HEARTH.get());t.setBlock(layout.west(),CHARGE_HATCH.get());t.setBlock(layout.south(),CASTING_TAP.get());
        t.setBlock(layout.above(),MELT_CRUCIBLE.get());t.setBlock(layout.above().west(),HEARTH_WINDING.get());t.setBlock(layout.east(),PLANT_FRAME.get());
        var fs=l.getBlockState(furnace);var face=MachinePorts.resolve(l,furnace,fs).with(WATER,NORTH);
        t.assertTrue(face.holds(l,furnace,fs)||face.write(l,furnace,fs),"Furnace feed");VoxelPlant.refresh(l,furnace);
        var player=t.makeMockPlayer(GameType.SURVIVAL);var water=FluidResource.of(Fluids.WATER);int[] phase={0};long[] since={0};
        t.succeedWhen(()->{
            var work=ProcessBuffer.get(l,v,false);int left=EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(phase[0]==0 && work.joules()==FormedBoring.JACKET_BORE_J){since[0]=l.getGameTime();phase[0]=1;}
            if(phase[0]==1 && l.getGameTime()-since[0]>=30){
                t.assertTrue(work.joules()==8000 && left==16000 && out.isEmpty() && hatch.workshop().machiningTray(REAGENT).countItem(COPPER_STRIP.get())==1,
                    "A single copper seal cannot finish a two-ended water jacket, and the spindle must stop drawing");
                t.assertTrue(WorkshopHatch.accepts(l,hatch,SOUTH,new ItemStack(COPPER_STRIP.get()),true),"Final copper strip accepted");phase[0]=2;
            }
            if(phase[0]==2 && out.countItem(FOUNDRY_TUYERE_ITEM.get())==1){
                t.assertTrue(work.joules()==0 && left==10000 && hatch.workshop().machiningTray(FEED).isEmpty() && hatch.workshop().machiningTray(REAGENT).isEmpty(),
                    "Exactly 14 kJ and both real pipes+both strips+one blank were consumed");
                int slot=0;while(!out.getItem(slot).is(FOUNDRY_TUYERE_ITEM.get()))slot++;
                var part=out.removeItem(slot,1);out.setChanged();player.setItemInHand(MAIN_HAND,part);player.setPos(Vec3.atBottomCenterOf(jacket.east(2)));
                var hit=new BlockHitResult(Vec3.atCenterOf(joint).add(.5,0,0),EAST,joint,false);
                t.assertTrue(((BlockItem)part.getItem()).place(new BlockPlaceContext(player,MAIN_HAND,part,hit)).consumesAction() && part.isEmpty() && l.getBlockState(jacket).is(FOUNDRY_TUYERE.get()),
                     "Mount the actual manufactured flange on the furnace wall");
                VoxelPlant.refresh(l,furnace);var valve=l.getCapability(Capabilities.Fluid.BLOCK,jacket,EAST);
                t.assertTrue(valve!=null,"Mounted water jacket has a physical external inlet");
                try(var tx=Transaction.openRoot()){t.assertTrue(valve.insert(0,water,250,tx)==250,"Machined water jacket did not accept coolant");tx.commit();}
                t.assertTrue(ProcessBuffer.water(l,furnace)==250,"Fluid went into the furnace, not a fake local store");
                t.setBlock(layout.east(),Blocks.AIR);VoxelPlant.refresh(l,furnace);VoxelPlant.refresh(l,jacket);
                try(var tx=Transaction.openRoot()){t.assertTrue(valve.insert(0,water,250,tx)==0,"Disconnected jacket still reaches the old furnace");tx.commit();}
                System.out.println("PIPE_VISE_PASS cuts=2 actual_j=14000 blank=1 glass_pipe=2 copper_strip=2 furnace_water_mb=250 detached_mb=0");phase[0]=3;
            }
            t.assertTrue(phase[0]==3,"Waiting: "+phase[0]+" machining="+work.joules()+" source="+left);
        });
    }
    private PipeViseTests(){}
}
