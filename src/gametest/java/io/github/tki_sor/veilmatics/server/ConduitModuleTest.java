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
        t.succeed();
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
