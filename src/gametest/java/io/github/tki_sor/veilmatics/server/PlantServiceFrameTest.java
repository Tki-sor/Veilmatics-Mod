package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.LoomPart.bit;

import java.util.List;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class PlantServiceFrameTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","formed_service_frame");
    private static final Identifier SEAM=Identifier.fromNamespaceAndPath("veilmatics","independent_plant_service_seam");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{ r.register(ID,PlantServiceFrameTest::service); r.register(SEAM,PlantServiceFrameTest::seam); });}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(SEAM,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,SEAM),
                new TestData<>(e.registerEnvironment(SEAM),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),140,0,true)));
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),600,0,true)));
    }
    private static void service(GameTestHelper t){
        var l=t.getLevel();long clock=l.getOverworldClockTime();t.setTime(15000);
        var rack=new BlockPos(6,4,6);var anchor=t.absolutePos(rack);
        var hall=rack.south();var outlet=rack.west();var side=hall.south();
        for(int y=3;y<=10;y++)t.setBlock(side.above(y),Blocks.AIR);
        t.setBlock(hall,LUNARIUM.get());
        t.setBlock(rack,PLANT_SERVICE_FRAME.get());
        t.setBlock(outlet,LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,EAST));
        t.setBlock(side,PLANT_FRAME.get());t.setBlock(side.above(),PLANT_FRAME.get());
        t.setBlock(side.above(2),LUNAR_APERTURE.get());
        var body=VoxelPlant.refresh(l,t.absolutePos(hall));
        t.assertTrue(body.formed() && !body.parts().get(t.absolutePos(outlet)).exposed(EAST),
                "one physical utility frame connects the interior grid terminal into the real assembly");
        int ew=bit(EAST)|bit(WEST), nw=bit(NORTH)|bit(DOWN), signal=bit(UP)|bit(SOUTH);
        var lines=List.of(new LoomPart(2,LoomPart.Kind.WATER,8,3,3,nw,0,nw,nw,true),
                new LoomPart(7,LoomPart.Kind.CABLE,8,8,8,ew,0,ew,ew,true),
                new LoomPart(11,LoomPart.Kind.SIGNAL,8,13,13,signal,0,signal,signal,true));
        t.assertTrue(Conduits.set(l,anchor,lines,false),"three separate paid positions within hollow structural corners");
        var tank=rack.north();var tankAt=t.absolutePos(tank);
        t.setBlock(tank,SURGE_TANK.get());
        var tankState=l.getBlockState(tankAt);
        t.assertTrue(MachinePorts.resolve(l,tankAt,tankState).with(MachinePorts.Role.WATER,SOUTH).write(l,tankAt,tankState),
                     "real surge tank inlet aligned to its north-facing water run");
        var tap=l.getCapability(Capabilities.Fluid.BLOCK,anchor,DOWN);
        t.assertTrue(tap!=null&&l.getCapability(Capabilities.Fluid.BLOCK,anchor,UP)==null,"only the water endpoint yields a fluid capability");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(tap.insert(0,FluidResource.of(Fluids.WATER),250,tx),250,"250 mB through the true bent water pipe");
            tx.commit();
        }
        t.assertValueEqual(ProcessBuffer.water(l,tankAt),250,"separate external tank owns the water");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"servicebuilder"));
        // Reserve a real open maintenance square, facing the rack instead
        // of trying to sight its midpoint through the surge tank or hall.
        for(int dx=1;dx<=3;dx++)for(int y=0;y<=2;y++)t.setBlock(rack.east(dx).above(y),Blocks.AIR);
        actor.setPos(Vec3.atBottomCenterOf(anchor.east(2)));WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        t.assertTrue(PortReadout.allowedSight(actor,anchor),"worker steps away from the wall to inspect the corner frame");
        var sketch=ModuleDrawing.capture(actor,anchor,anchor);
        t.assertTrue(sketch.bill.stream().anyMatch(c->c.item()==PLANT_SERVICE_FRAME_ITEM.get()),"frame is billed separately from lanes");
        int slot=0;
        for(var c:sketch.bill)actor.getInventory().setItem(slot++,new ItemStack(c.item(),c.count()));
        var copy=anchor.south(3).west(2);
        actor.setPos(Vec3.atBottomCenterOf(copy.east()));
        new ModulePlacement(actor,sketch,copy,Rotation.CLOCKWISE_90).build();
        t.assertTrue(l.getBlockState(copy).is(PLANT_SERVICE_FRAME.get()),"paid rotation keeps the actual structural carrier");
        t.assertValueEqual(Conduits.at(l,copy),lines.stream().map(p->p.rotate(Rotation.CLOCKWISE_90)).toList(),"rotate all independent physical runs");
        for(var c:sketch.bill)t.assertValueEqual(actor.getInventory().countItem(c.item()),0,"each part paid exactly once");

        var reserve=t.getBlockEntity(hall,LunariumStore.class);
        var copper=rack.east();var mill=copper.above();
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(reserve.reserve(),8,"one physical roof harvests an ordinary full reserve"))
          .thenExecute(()->{
              t.setTime(6000);t.setBlock(rack.above(),Blocks.REDSTONE_BLOCK);
              t.setBlock(copper,POWER_CABLE.get());
              t.setBlock(mill,WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,NORTH));
              t.setBlock(mill.south(),Blocks.BARREL);t.setBlock(mill.north(),Blocks.BARREL);
              t.getBlockEntity(mill.south(),BarrelBlockEntity.class).setItem(0,new ItemStack(COPPER_STRIP.get()));
              t.assertTrue(VoxelPlant.refresh(l,t.absolutePos(hall)).formed(),"the real wire mill bins must not replace the roof bearing");
          }).thenWaitUntil(()->t.assertTrue(SignalLanes.held(l,t.absolutePos(hall)),"embedded independent control line actually reaches the hall"))
          .thenExecuteAfter(30,()->{
              t.assertValueEqual(reserve.electricAvailable(),20_000,"controller branch stopped the powered load without draining light");
              t.assertValueEqual(t.getBlockEntity(mill.north(),BarrelBlockEntity.class).countItem(COPPER_WIRE.get()),0,"no production while held");
              t.assertValueEqual(ProcessBuffer.water(l,tankAt),250,"control did not drain a different physical lane");
              t.setBlock(rack.above(),Blocks.AIR);
          }).thenWaitUntil(()->t.assertValueEqual(t.getBlockEntity(mill.north(),BarrelBlockEntity.class).countItem(COPPER_WIRE.get()),2,"release runs a real wire draw across the internal cable"))
          .thenExecute(()->{
              t.assertValueEqual(reserve.electricAvailable(),19_500,"actual 500J charged through the shared frame");
              var support=t.getBlockEntity(rack,ConduitEntity.class);
              t.assertTrue(PlantServiceFrame.detach(l,anchor,l.getBlockState(anchor),support),"Remove just the structural carrier");
              t.assertTrue(!VoxelPlant.refresh(l,t.absolutePos(hall)).formed(),"removing structure breaks the correct topology");
              t.assertValueEqual(Conduits.at(l,anchor),lines,"removing structural corners preserves all paid utility identities");
              t.setTime(clock);
              System.out.println("PLANT_SERVICE_PASS real 250mB + 500J + independent control through one fitted structural volume; rotate and detach retain all physical rights");
          }).thenSucceed();
    }
    private static void seam(GameTestHelper t){
        var l=t.getLevel();var p=new BlockPos(6,4,6);var q=p.east();
        var a=p.south();var b=q.north();
        t.setBlock(p,PLANT_SERVICE_FRAME.get());t.setBlock(q,PLANT_SERVICE_FRAME.get());
        for(var core:List.of(a,b)){
            t.setBlock(core,LUNARIUM.get());t.setBlock(core.above(),LUNAR_APERTURE.get());
            var bed=core.equals(a)?core.west():core.east();
            t.setBlock(bed,LUNAR_TEMPER.get().defaultBlockState().setValue(LunarTemperBlock.FACING,SOUTH));
        }
        var pp=t.absolutePos(p);var aAt=t.absolutePos(a);var bAt=t.absolutePos(b);var qq=t.absolutePos(q);
        int ew=bit(EAST)|bit(WEST);
        var wire=new LoomPart(40,LoomPart.Kind.CABLE,8,8,8,ew,0,ew,ew,true);
        t.assertTrue(Conduits.set(l,pp,List.of(wire),false)&&Conduits.set(l,qq,List.of(wire),false),
                "independent paid identities cross two touching structural carriers");
        t.assertValueEqual(VoxelPlant.refresh(l,aAt).phase(),VoxelPlant.Phase.CONFLICT,"two touching controllers conflict before isolating");
        var player=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"seamfitter"));
        player.setPos(Vec3.atBottomCenterOf(pp.east(2)));
        player.setShiftKeyDown(true);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(POWER_PROBE.get()));
        var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atLowerCornerOf(pp).add(1,.6,.04),EAST,pp,false);
        var state=l.getBlockState(pp);
        t.assertValueEqual(PLANT_SERVICE_FRAME.get().useItemOn(player.getMainHandItem(),state,l,pp,player,net.minecraft.world.InteractionHand.MAIN_HAND,hit),
                net.minecraft.world.InteractionResult.SUCCESS,"survey probe touches an actual post");
        t.assertTrue(VoxelPlant.refresh(l,aAt).formed()&&VoxelPlant.refresh(l,bAt).formed(),
                "separating one actual structural face allows two adjacent open mills");
        t.assertTrue(VoxelPlant.read(l,pp).core().equals(aAt)&&VoxelPlant.read(l,qq).core().equals(bAt),
                "the sleeve carrier belongs to its own frame assembly, no invented shared capacity");
        var plan=PlantServiceFrame.copyOf(l.getBlockState(pp)).rotate(Rotation.CLOCKWISE_90);
        t.assertValueEqual(plan.getValue(PlantServiceFrame.SEAM),PlantServiceFrame.Joint.SOUTH,"construction preserves and turns the actual seam");
        t.assertValueEqual(LoomLinks.mate(Conduits.at(l,pp),Conduits.at(l,qq),wire,EAST),wire.id(),
                "sealing the steel joint does not disconnect the separate paid cable");
        state=l.getBlockState(pp);
        PLANT_SERVICE_FRAME.get().useItemOn(player.getMainHandItem(),state,l,pp,player,net.minecraft.world.InteractionHand.MAIN_HAND,hit);
        t.assertValueEqual(VoxelPlant.refresh(l,bAt).phase(),VoxelPlant.Phase.CONFLICT,"opening the seam joins the structures without copying a controller");
        t.assertValueEqual(Conduits.at(l,pp),List.of(wire),"opening the structural joint does not alter the circuit slots");
        t.succeed();
    }
}
