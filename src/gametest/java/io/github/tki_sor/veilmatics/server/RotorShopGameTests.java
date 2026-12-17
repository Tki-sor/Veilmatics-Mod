package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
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
public final class RotorShopGameTests {
    private static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","rotary_pump_shop");
    @SubscribeEvent public static void forms(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,RotorShopGameTests::shop));}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){
        e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),
                new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));
    }
    private static void place(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static void wire(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,PowerCableBlock.connections(l,p,POWER_CABLE.get().defaultBlockState(),Set.of()));}
    private static void shop(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(3,3,4));var bed=core.east();var head=bed.east();var src=core.west(2);
        place(l,core,PRECISION_WORKS.get());place(l,core.above(),PLANT_FRAME.get());place(l,bed,ROTARY_FIXTURE.get());place(l,head,PROFILE_SPINDLE.get());
        var inlet=bed.south();place(l,inlet,MACHINING_PORT.get());place(l,head.north(),Blocks.BARREL);var out=(Container)l.getBlockEntity(head.north());
        t.assertTrue(VoxelPlant.refresh(l,core).formed(),"A real rotary bed in the same irregular machining family accepts the profile spindle");
        l.setBlockAndUpdate(src,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        wire(l,core.west());t.assertTrue(EnergyBuffer.storeJ(l,src,l.getBlockState(src),24000),"A finite 24 kJ machine feed");
        var door=ProcessBuffer.get(l,inlet,false);
        // Use the normal route for all stock. Each of the seven slots is independent.
        for(var i:new Item[]{Items.COPPER_INGOT,Items.COPPER_INGOT,SHAFT_ITEM.get(),FLUID_PIPE_ITEM.get()})
            t.assertTrue(WorkshopHatch.accepts(l,door,SOUTH,new ItemStack(i),true),"Exterior feeder accepts "+i);
        var wet=t.absolutePos(new BlockPos(8,3,7));var in=wet.north();var high=wet.above(2);var lift=wet.south();var tank=wet.east();
        place(l,wet,WATERWORKS_CORE.get());place(l,tank,VESSEL_CHAMBER.get());place(l,wet.above(),PLANT_FRAME.get());
        l.setBlockAndUpdate(in,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,NORTH));
        l.setBlockAndUpdate(high,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,EAST).setValue(WaterworksBlock.Port.OUTLET,true));
        var receiver=high.east();place(l,receiver,ELECTROLYSIS_CELL.get());var state=l.getBlockState(receiver);
        MachinePorts.resolve(l,receiver,state).with(MachinePorts.Role.MEDIUM,WEST).write(l,receiver,state);
        t.assertTrue(VoxelPlant.refresh(l,wet).formed(),"Gravity-fed water station is legal before the upgrade");
        var water=l.getCapability(Capabilities.Fluid.BLOCK,in,NORTH);
        try(var tx=Transaction.openRoot()){
            t.assertTrue(water!=null&&water.insert(0,FluidResource.of(Fluids.WATER),1000,tx)==1000,"One finite bucket in the low vessel");tx.commit();
        }
        var battery=lift.south(2);l.setBlockAndUpdate(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,NORTH));wire(l,lift.south());
        t.assertTrue(EnergyBuffer.storeJ(l,battery,l.getBlockState(battery),8000),"Separate finite pump supply");
        var player=t.makeMockPlayer(GameType.SURVIVAL);int[] phase={0};long[] observed={0};
        t.succeedWhen(()->{
            var chuck=ProcessBuffer.get(l,bed,false);
            var total=(WaterworksEntity)l.getBlockEntity(wet);int raised=ProcessBuffer.water(l,receiver);
            if(phase[0]==0 && chuck.joules()==10000){phase[0]=1;observed[0]=l.getGameTime();}
            if(phase[0]==1 && l.getGameTime()-observed[0]>=25){
                t.assertTrue(raised==0 && total.volume()==1000 && chuck.joules()==10000 && out.isEmpty()
                    && EnergyBuffer.storedJ(l,src,l.getBlockState(src))==14000,"Unfinished rotor waits for the missing circuit. No pump, no lift, no extra work");
                t.assertTrue(WorkshopHatch.accepts(l,door,SOUTH,new ItemStack(CONTROL_CIRCUIT.get()),true),"Control circuit admitted at exposed port");phase[0]=2;
            }
            if(phase[0]==2 && out.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                t.assertTrue(chuck.joules()==0 && door.workshop().machiningTray(MachinePorts.Role.REAGENT).isEmpty()
                   && EnergyBuffer.storedJ(l,src,l.getBlockState(src))==4000,"Exactly one pump; no raw feed or duplicate charge");
                int slot=0;while(slot<out.getContainerSize() && !out.getItem(slot).is(VESSEL_IMPELLER_ITEM.get()))slot++;
                var product=out.removeItem(slot,1);out.setChanged();player.setItemInHand(MAIN_HAND,product);
                player.setPos(Vec3.atBottomCenterOf(lift.east(2)));
                var click=new BlockHitResult(Vec3.atCenterOf(wet).add(0,0,.5),SOUTH,wet,false);
                var answer=((BlockItem)product.getItem()).place(new BlockPlaceContext(player,MAIN_HAND,product,click));
                t.assertTrue(answer.consumesAction() && l.getBlockState(lift).is(VESSEL_IMPELLER.get()) && product.isEmpty(),
                    "Same produced item is consumed by survival block placement onto outer wall");
                wire(l,lift.south());VoxelPlant.refresh(l,wet);phase[0]=3;
            }
            if(phase[0]==3 && raised==1000){
                int remaining=EnergyBuffer.storedJ(l,battery,l.getBlockState(battery));
                t.assertTrue(total.volume()==0 && remaining<8000 && out.isEmpty(),"No water or free energy copied to upper receiver");
                System.out.println("ROTARY_PUMP_PASS machining_j=20000 copper=2 shaft=1 pipe=1 circuit=1 delivered_pump=1 raised_mb="+raised+" pump_source_remaining_j="+remaining);
            }else t.assertTrue(false,"Running from rotary milling to raised water: phase="+phase[0]+" paid="+chuck.joules()+" raised="+raised+" lower="+total.volume());
        });
    }
}
