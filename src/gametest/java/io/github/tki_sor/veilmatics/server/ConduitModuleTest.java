package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.LoomPart.Kind.*;
import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Rotation.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ConduitModuleTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "module_service_runs");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(TEST, ConduitModuleTest::check));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var scene = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var data = new TestData<>(event.registerEnvironment(TEST), scene, 150, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void pay(ServerPlayer actor, ModuleDrawing drawing) {
        actor.getInventory().clearContent();
        int slot = 9;
        for (var cost : drawing.bill) actor.getInventory().setItem(slot++,new ItemStack(cost.item(),cost.count()));
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var worker = new FakePlayer(level,new GameProfile(UUID.randomUUID(),"lineworker"));
        var center = t.absolutePos(new BlockPos(6,2,5));
        worker.setPos(Vec3.atBottomCenterOf(center.west()));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        t.assertFalse(worker.hasInfiniteMaterials(),"Use survival billing");
        var start = center.north(2).west(2);
        int ports = bit(WEST) | bit(EAST);
        var lines = List.of(new LoomPart(7,CABLE,8,3,3,ports,0,bit(WEST),bit(EAST),true),
                new LoomPart(12,WATER,8,3,13,ports,0,bit(WEST),bit(EAST),true),
                new LoomPart(2,STEAM,8,3,8,ports,0,63,63,false));
        for (int i = 0; i < 3; i++) {
            var pos = start.east(i);
            level.setBlockAndUpdate(pos,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
            t.assertTrue(Conduits.set(level,pos,lines,false),"Three services under one belt");
        }
        var centerBay = ModuleDrawing.capture(worker,start.east(),start.east());
        pay(worker,centerBay);
        var gap = center.offset(1,0,1);
        var lead = List.of(lines.getFirst());
        t.assertTrue(Conduits.set(level,gap.east(),lead,false),"East socket");
        var quote = new ModulePlacement(worker,centerBay,gap,NONE);
        t.assertValueEqual(quote.issue,ModuleIssue.CLEAR,"One matching external circuit is legal");
        t.assertTrue(Conduits.set(level,gap.west(),lead,false),"West socket after quote");
        t.assertValueEqual(new ModulePlacement(worker,centerBay,gap,NONE).issue,ModuleIssue.CROSSED,
                "Matching sockets must not short different circuits");
        try {
            quote.build();
            t.fail("A second connection after the survey must cancel placement");
        } catch (ModuleDrawing.Refused refused) {
            t.assertValueEqual(refused.issue,ModuleIssue.CROSSED,"Check again after placement hooks");
        }
        t.assertTrue(level.isEmptyBlock(gap) && level.getBlockEntity(gap) == null,"Rollback the sleeve");
        for (var cost : centerBay.bill) t.assertValueEqual(worker.getInventory().countItem(cost.item()),
                cost.count(),"Don't debit rolled-back work");
        for (var pos : List.of(gap.east(),gap.west())) Conduits.set(level,pos,List.of(),false);
        var roll = centerBay.repeat(new ModuleRow(3,0,true),start);
        var mirrored = ModuleReflect.of(roll,start);
        t.assertValueEqual(ModuleReflect.of(mirrored,start).parts,roll.parts,"Two reflections restore all valve settings");
        pay(worker,mirrored);
        var end = gap.south();
        new ModulePlacement(worker,mirrored,end,CLOCKWISE_90).build();
        var flipped = lines.stream().map(p -> p.mirror(Mirror.FRONT_BACK).rotate(CLOCKWISE_90)).toList();
        for (int i = 0; i < 3; i++) {
            var pos = end.north(i);
            t.assertTrue(BeltLoom.uncover(level,pos),"Withdraw only the upper deck");
            t.assertValueEqual(Conduits.at(level,pos),flipped,"Preserve individual lanes and check valves");
        }
        post(t,worker,center);
        aimUnderBelt(t,worker,center);
        brackets(t,worker,center.above(4));
    }

    private static void brackets(GameTestHelper t,ServerPlayer worker,BlockPos pos) {
        var level = t.getLevel();
        int sides = bit(WEST) | bit(EAST);
        var wire = new LoomPart(1,CABLE,8,8,3,sides,0,63,63,true);
        var water = new LoomPart(2,WATER,8,8,13,sides,0,63,63,true);
        t.assertTrue(Conduits.set(level,pos,List.of(wire,water),false),"Run two services along the wall");
        var rack = level.getBlockState(pos);
        var frame = PIPE_STAND.get();
        var stand = pos.south();
        var eye = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos),SOUTH,pos,false);
        var place = new net.minecraft.world.item.context.BlockPlaceContext(worker,InteractionHand.MAIN_HAND,
                new ItemStack(PIPE_STAND_ITEM.get()),eye);
        var mounted = frame.getStateForPlacement(place);
        t.assertTrue(mounted != null && mounted.getValue(PipeStandBlock.FACING) == NORTH,
                "The shoe should face the pipe, not the wall behind the worker");
        level.setBlockAndUpdate(stand,mounted);
        var source = new ModuleRule.Source(level,pos,rack,null,pos::equals);
        t.assertFalse(new ConduitModules().removable(source),"The attached bracket is outside the cut");
        t.assertFalse(PipeCut.isolated(new ModuleRule.Source(level,stand,mounted,null,stand::equals)),
                "Do not take a bracket off someone else's rack");
        t.assertTrue(PipeCut.isolated(new ModuleRule.Source(level,stand,mounted,null,p -> p.equals(stand)||p.equals(pos))),
                "A complete bracket and utility rack can be moved together");
        t.assertFalse(LoomBrace.grips(level,pos,rack,UP),"A ceiling clamp above the gap cannot touch either service");
        var plated = pos.east(2);
        t.assertTrue(Conduits.set(level,plated,List.of(wire),true),"Build a covered utility bay");
        var upper = new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(plated.above()),UP,plated,false);
        var upright = frame.getStateForPlacement(new net.minecraft.world.item.context.BlockPlaceContext(worker,
                InteractionHand.MAIN_HAND,new ItemStack(PIPE_STAND_ITEM.get()),upper));
        t.assertTrue(upright != null && upright.getValue(PipeStandBlock.FACING) == UP,
                "A solid inspection cover still supports an upright. Do not reach through it.");
        t.runAfterDelay(1,() -> {
            var shoes = ((ConduitHost)level.getBlockEntity(pos)).conduits().geometry().braces();
            t.assertValueEqual(shoes.size(),1,"Only a real, directed bracket extends into the bay");
            t.assertTrue(shoes.getFirst().pad().minZ > 14,"The shoe lands on the nearest glass, not the cable behind it");
            t.succeed();
        });
    }

    private static void aimUnderBelt(GameTestHelper t, ServerPlayer worker, BlockPos pos) {
        var level = t.getLevel();
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        level.setBlockAndUpdate(pos,belt);
        int sides = bit(WEST) | bit(EAST);
        var wire = new LoomPart(8,CABLE,8,3,3,sides,0,63,63,true);
        var water = new LoomPart(11,WATER,8,3,13,sides,0,63,63,true);
        t.assertTrue(Conduits.set(level,pos,List.of(wire,water),false),"Two separately targetable utilities");
        var state = level.getBlockState(pos);
        var sideEye = Vec3.atLowerCornerOf(pos).add(.5, 2.5/16, 2);
        var along = sideEye.add(0, 0, -3);
        t.assertTrue(Conduits.exposedToRay(level,pos,wire,sideEye,along)
                && Conduits.exposedToRay(level,pos,water,sideEye,along), "A side view can cycle both visible runs");
        var above = Vec3.atLowerCornerOf(pos).add(.5, 2, 13.0/16);
        t.assertFalse(Conduits.exposedToRay(level,pos,water,above,above.add(0,-3,0)),
                "A previous probe selection cannot put a bucket through the belt");
        var near = Vec3.atLowerCornerOf(pos).add(-1, 2.5/16, 13.0/16);
        t.assertTrue(Conduits.exposedToRay(level,pos,water,near,near.add(3,0,0))
                && !Conduits.exposedToRay(level,pos,wire,near,near.add(3,0,0)),
                "Looking along one pipe cannot silently select the parallel cable");
        var tank = pos.east();
        level.setBlockAndUpdate(tank,SURGE_TANK.get().defaultBlockState());
        var vessel = level.getBlockState(tank);
        t.assertTrue(MachinePorts.resolve(level,tank,vessel).with(MachinePorts.Role.WATER,WEST)
                .write(level,tank,vessel),"Line up the tank inlet");
        var fluid = Capabilities.Fluid.BLOCK;
        var tap = level.getCapability(fluid,pos,WEST);
        var medium = FluidResource.of(Fluids.WATER);
        t.assertTrue(tap != null && level.getCapability(fluid,pos,UP) == null,"Expose the installed pipe, not the belt deck");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(tap.insert(0,medium,250,tx),250,"A side feeder can pump through the belt");
            tx.commit();
        }
        t.assertValueEqual(ProcessBuffer.water(level,tank),250,"The tank owns the transferred water");
        worker.getInventory().clearContent();
        worker.setYRot(-90);
        worker.setYHeadRot(-90);
        worker.setXRot(0);
        worker.setPos(pos.getX()-.5,pos.getY()+3/16d-worker.getEyeHeight(worker.getPose()),pos.getZ()+13/16d);
        t.assertValueEqual(Conduits.pick(level,pos,worker),11,"A side view reaches the water pipe first");
        t.assertTrue(state.getBlock().getCloneItemStack(level,pos,state,false,worker).is(FLUID_PIPE_ITEM.get()),
                "Pick block copies the exposed pipe instead of its host");
        worker.gameMode.destroyBlock(pos);
        t.assertTrue(level.getBlockState(pos).is(BELT.get()) && Conduits.at(level,pos).equals(List.of(wire)),
                "Mining from below keeps the working track and the other line");
        t.assertValueEqual(worker.getInventory().countItem(FLUID_PIPE_ITEM.get()),1,"Only the pipe is refunded");
        t.assertTrue(level.getCapability(fluid,pos,WEST) == null,"Removing just the water pipe withdraws the capability");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(tap.insert(0,medium,250,tx),0,"Old handles cannot fill a removed pipe");
        }
        worker.setXRot(90);
        worker.setPos(pos.getX()+.5,pos.getY()+2-worker.getEyeHeight(worker.getPose()),pos.getZ()+3/16d);
        t.assertValueEqual(Conduits.pick(level,pos,worker),0,"The deck occludes the remaining cable from above");
        t.assertTrue(state.getBlock().getCloneItemStack(level,pos,state,false,worker).is(BELT_ITEM.get()),
                "Pick block still copies the conveyor from above");
        worker.gameMode.destroyBlock(pos);
        t.assertTrue(level.getBlockState(pos).is(CONDUIT.get()) && Conduits.at(level,pos).equals(List.of(wire)),
                "Harvesting the track from above leaves the cable in place");
    }

    private static void post(GameTestHelper t, ServerPlayer worker, BlockPos center) {
        var level = t.getLevel();
        var foot = center.offset(-3,0,1);
        var path = List.of(foot,foot.above(),foot.above(2));
        for (var pos : path) level.setBlockAndUpdate(pos,PIER_COLUMN.get().defaultBlockState());
        t.assertTrue(Conduits.route(level,path,CABLE,UP,4).isEmpty(),"Never drill through the solid spine");
        for (int slot : new int[]{0,2,6,8}) {
            var kind = slot == 0 ? STEAM : slot == 2 ? WATER : CABLE;
            worker.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kind.item(),3));
            t.assertTrue(Conduits.lay(worker,path,kind,UP,slot),"Paid vertical chase");
            t.assertValueEqual(worker.getInventory().countItem(kind.item()),0,"No free fittings");
        }
        var stack = ModuleDrawing.capture(worker,foot,foot.above(2));
        t.assertValueEqual(stack.bill.stream().mapToInt(ModuleRule.Cost::count).sum(),15,"3 columns and 12 lines");
        pay(worker,stack);
        var other = center.offset(-1,0,2);
        new ModulePlacement(worker,stack,other,CLOCKWISE_90).build();
        for (int i = 0; i < 3; i++) {
            var a = foot.above(i);
            var b = other.above(i);
            var lanes = Conduits.at(level,a);
            t.assertValueEqual(Conduits.at(level,b),lanes.stream().map(p -> p.rotate(CLOCKWISE_90)).toList(),
                    "Preserve local bore and id");
            t.assertTrue(SleevedPierBlock.expose(level,a,level.getBlockState(a))
                    && Conduits.at(level,a).equals(lanes),"Remove support without taking any pipes");
            t.assertTrue(Conduits.set(level,b,List.of(),false) && level.getBlockState(b).is(PIER_COLUMN.get())
                    && level.getBlockEntity(b) == null,"Last conduit restores a plain steel column");
        }
        for (var face : Direction.values()) for (var turn : Rotation.values()) for (var flip : Mirror.values()) {
            var a = new LoomPart(71,CABLE,3,8,3,63,0,63,63,true);
            var b = new LoomPart(6,CABLE,13,8,13,63,0,63,63,true);
            var pair = List.of(a.mirror(flip).rotate(turn),b.mirror(flip).rotate(turn));
            var socket = turn.rotate(flip.mirror(face));
            t.assertValueEqual(LoomLinks.terminal(pair,socket,true,true),6,"Twin inlet follows the fitting");
            t.assertValueEqual(LoomLinks.terminal(pair,socket,true,false),71,"Keep the outlet isolated");
        }
    }
}
