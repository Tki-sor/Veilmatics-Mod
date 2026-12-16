package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.WEST;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BlockEntity;

/// Exercise the real transfer ledger in the same package without widening the runtime API.
public final class HydraulicBenchChecks {
    private HydraulicBenchChecks() {}

    public static void pump(GameTestHelper test, BlockPos pos, MachinePortsMenu menu) {
        var world = test.getLevel();
        var state = world.getBlockState(pos);
        var pump = (HydraulicDrive) world.getBlockEntity(pos);
        // The chamber is filled and emptied within one settlement. Polling its
        // final amount alone would freeze the display for every small request.
        int moved = 0;
        for (int stroke = 1; stroke <= 17; stroke++) {
            int volume = stroke % 2 == 0 ? 125 : 97;
            int work = volume*Electrical.PUMP_J_PER_MB;
            test.assertTrue(EnergyBuffer.storeJ(world,pos,state,work), "paid");
            test.assertTrue(EnergyBuffer.storeJ(world,pos,state,0), "delivered");
            HydraulicDrive.publish(world,pos,state,ProcessBuffer.RUNNING);
            moved += volume;
            menu.broadcastChanges();
            test.assertValueEqual(menu.storedJ(),0,"no outstanding work");
            test.assertValueEqual(menu.crankJ(),moved*Electrical.PUMP_J_PER_MB % Electrical.PUMP_J,"crank position");
            test.assertValueEqual(menu.releaseMark(),stroke % 8,"release edge");
            test.assertValueEqual(menu.deliveryMb(),moved,"delivered water, not an estimate");
            test.assertTrue(menu.programCode() <= Short.MAX_VALUE,"one positive menu data word");
        }
        HydraulicDrive.publish(world,pos,state,ProcessBuffer.PAUSED);
        menu.broadcastChanges();
        test.assertValueEqual(menu.releaseMark(),1,"stopping is not a stroke");
        test.assertValueEqual(menu.mode(),ProcessBuffer.PAUSED,"brake");
        test.assertTrue(EnergyBuffer.storeJ(world,pos,state,500),"new partial stroke");
        var tag = pump.saveWithFullMetadata(world.registryAccess());
        var restored = (HydraulicDrive) BlockEntity.loadStatic(pos,state,tag,world.registryAccess());
        test.assertValueEqual(restored.joules(),500,"unfinished work survives reload");
        test.assertValueEqual(restored.mode(),ProcessBuffer.IDLE,"no lingering motion");
        test.assertValueEqual(restored.recent(world.getGameTime()),0,"old deliveries do not replay");
        test.assertValueEqual(restored.meter(),500,"prime dial from unfinished work");
    }

    public static void charge(GameTestHelper t, BlockPos pos) {
        t.assertTrue(ProcessBuffer.absorb(t.getLevel(), pos), "thermal charge");
    }

    public static void heat(GameTestHelper t, BlockPos pos, int expected) {
        var jacket = ProcessBuffer.cooling(t.getLevel(), pos);
        t.assertTrue(jacket != null, "thermal reservoir");
        t.assertValueEqual(jacket.heatJ(), expected, "evaporation energy balance");
    }

    public static void boil(GameTestHelper t, BlockPos pos) {
        charge(t, pos);
        t.assertFalse(ProcessBuffer.absorb(t.getLevel(), pos), "one-bucket tank cannot pay for a second charge");
    }

    public static void storage(GameTestHelper test, BlockPos site) {
        var world = test.getLevel();
        var state = world.getBlockState(site);
        var source = (ProcessBuffer) world.getBlockEntity(site);
        test.assertTrue(ProcessBuffer.absorb(world,site),"accept a real closed-loop thermal charge");
        var meta = source.saveWithFullMetadata(world.registryAccess());
        var loaded = (ProcessBuffer) BlockEntity.loadStatic(site,state,meta,world.registryAccess());
        test.assertValueEqual(loaded.waterMb(),5500,"persist water");
        test.assertValueEqual(loaded.floorBuckets(),1,"persist protected level");
        test.assertValueEqual(loaded.jacket(world).heatJ(),CondensingJacket.HEAT_PER_BATCH_J,"persist jacket energy");
        test.assertValueEqual(loaded.recent(world.getGameTime(),true),0,"no replay of historical input");
        test.assertValueEqual(loaded.recent(world.getGameTime(),false),0,"no replay of historical output");
    }

    public static void manifold(GameTestHelper test) {
        var world = test.getLevel();
        for (int i=0; i<64; i++) test.setBlock(pipe(i),FLUID_PIPE.get());
        for (int i=0; i<9; i++) test.setBlock(machine(i),ELECTROLYSIS_CELL.get());
        var start = test.absolutePos(pipe(0));
        var bounded = FluidLine.fromPump(world,start,WEST);
        test.assertValueEqual(bounded.length(),64,"cycles count each pipe once");
        test.assertValueEqual(bounded.machines(),9,"nine distinct ports");
        test.assertValueEqual(bounded.capacity(),9*ProcessWater.CAPACITY_MB,"usable volume");
        test.assertValueEqual(bounded.supply(1800,null),1800,"distributed");
        test.setBlock(pipe(64),FLUID_PIPE.get());
        var overflow = FluidLine.fromPump(world,start,WEST);
        test.assertTrue(overflow.exhausted(),"overflow");
        test.assertValueEqual(overflow.supply(900,null),0,"an incomplete scan cannot commit");
        for (int i=0; i<9; i++)
            test.assertValueEqual(ProcessBuffer.water(world,test.absolutePos(machine(i))),200,"no partial payment");
        test.setBlock(pipe(64),FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.SEALED));
        var restored = FluidLine.fromPump(world,start,WEST);
        test.assertFalse(restored.exhausted(),"an isolated pipe leaves the network");
        test.assertValueEqual(restored.supply(900,null),900,"repair resumes transfer");
        for (int i=0; i<9; i++)
            test.assertValueEqual(ProcessBuffer.water(world,test.absolutePos(machine(i))),300,"equal deliveries");
        // No permanent inlet wins the rounding remainder. Nine one-mB pulses must
        // reach all nine tanks, even if their breadth-first ordering never changes.
        int expected = 300;
        for (int dose : new int[] { 1, 125, 97 }) {
            for (int burst = 1; burst <= 9; burst++) {
                var fresh = FluidLine.fromPump(world,start,WEST);
                test.assertValueEqual(fresh.supply(dose,null),dose,"small stroke accounted");
                int low = expected + burst * dose / 9;
                int high = expected + Math.ceilDiv(burst * dose,9);
                int total = 0;
                for (int i = 0; i < 9; i++) {
                    int amount = ProcessBuffer.water(world,test.absolutePos(machine(i)));
                    test.assertTrue(amount >= low && amount <= high, "split drift at receiver " + i);
                    total += amount;
                }
                test.assertValueEqual(total, expected * 9 + burst * dose,"water conserved");
            }
            expected += dose;
        }
        test.succeed();
    }

    private static BlockPos pipe(int i) { return new BlockPos(i % 5,2 - i / 25,i / 5 % 5); }
    private static BlockPos machine(int i) { return new BlockPos(i % 3,3,i / 3); }
}
