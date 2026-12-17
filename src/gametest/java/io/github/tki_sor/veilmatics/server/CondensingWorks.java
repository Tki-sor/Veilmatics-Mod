package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A finite boiler, common return tank and electrolysis line. The optional
/// north-facing feeder at (3, 0, 0) connects a second workshop to the same grid.
public final class CondensingWorks {
    private static final int W = LoomPart.bit(WEST), E = LoomPart.bit(EAST);
    private CondensingWorks() {}
    private static void set(ServerLevel l, BlockPos p, BlockState s) { l.setBlockAndUpdate(p, s); }
    private static void block(ServerLevel l, BlockPos p, Block b) { set(l,p,b.defaultBlockState()); }
    private static void socket(ServerLevel l, BlockPos p, MachinePorts.Role role, Direction side) {
        var s=l.getBlockState(p);
        if (!MachinePorts.resolve(l,p,s).with(role,side).write(l,p,s))
            throw new IllegalStateException("port " + p + " " + role);
    }
    private static void chest(ServerLevel l, BlockPos p, ItemStack stack) {
        set(l,p,WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,UP));
        var bin=(Container)l.getBlockEntity(p);
        if (!stack.isEmpty()) { bin.setItem(0,stack); bin.setChanged(); }
    }
    private static void prime(ServerLevel l, BlockPos p, int water) {
        var buf=ProcessBuffer.get(l,p,false);
        try(var tx=Transaction.openRoot()){
            if (buf.handler(null,true).insert(0,FluidResource.of(Fluids.WATER),water,tx)!=water)
                throw new IllegalStateException("initial water charge " + p);
            tx.commit();
        }
    }
    private static LoomPart run(int id, Kind k, int y, int z, int mask, int in, int out) {
        return new LoomPart(id,k,8,y,z,mask,0,in,out,true);
    }
    public static void build(ServerLevel l, BlockPos p) {
        var boiler=p; var cell=p.offset(2,0,1); var motor=p.offset(4,0,-1); var tank=p.east(6);
        for(int z=-3;z<=5;z++)for(int x=-2;x<=7;x++) {
            var floor=p.offset(x,-1,z);
            block(l,floor,x==-2||x==7||z==-3||z==5?BAY_PANEL.get():MILL_FLOOR.get());
        }
        set(l,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        chest(l,boiler.north(),new ItemStack(Items.COAL,24));
        socket(l,boiler,FUEL,NORTH); socket(l,boiler,WATER,EAST); socket(l,boiler,PRODUCT,EAST);
        socket(l,boiler,POWER_OUT,EAST); socket(l,boiler,COOLING,SOUTH);
        for (int d=1;d<=4;d++)set(l,boiler.south(d),FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.FACING,NORTH));
        block(l,tank,SURGE_TANK.get()); block(l,tank.north(),CISTERN.get());
        socket(l,tank,WATER,WEST);
        set(l,tank.north().west(),CISTERN_VALVE.get().defaultBlockState()
                .setValue(CisternValveBlock.FACING,WEST).setValue(CisternValveBlock.OUTLET,true));
        set(l,motor,RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.FACING,SOUTH));
        socket(l,motor,WATER,EAST); socket(l,motor,PRODUCT,SOUTH); socket(l,motor,POWER,SOUTH);
        block(l,cell,ELECTROLYSIS_CELL.get());
        socket(l,cell,POWER,NORTH); socket(l,cell,MEDIUM,NORTH); socket(l,cell,FEED,UP);
        socket(l,cell,REAGENT,DOWN); socket(l,cell,PRODUCT,SOUTH); socket(l,cell,BYPRODUCT,EAST);
        chest(l,cell.above(),new ItemStack(Items.COPPER_INGOT,32));
        chest(l,cell.below(),new ItemStack(Items.AMETHYST_SHARD,32));
        chest(l,cell.south(),ItemStack.EMPTY); chest(l,cell.east(),ItemStack.EMPTY);
        int n=LoomPart.bit(NORTH),s=LoomPart.bit(SOUTH);
        for (int x=1;x<=5;x++) {
            var parts=new ArrayList<LoomPart>();
            if (x<=4) {
                int power=W | (x==4?n:E) | (x==2?s:x==3?n:0);
                // The pressure-water bore comes from the pump on the north face of the last split.
                int feed=W | (x==4?n:E) | (x==2?s:0);
                parts.add(run(11,Kind.CABLE,3,3,power,63,63));
                parts.add(run(21,Kind.WATER,8,8,feed,x==1?E:63,x==1?W:63));
            }
            parts.add(run(51,Kind.WATER,13,13,E|W,x==1?W:63,x==1?E:63));
            if (!Conduits.set(l,p.east(x),parts,false))throw new IllegalStateException("rack at "+x);
        }
        prime(l,tank,15000); prime(l,boiler,1000);
    }
    public record Reading(int bankMb,int boilerMb,int cellMb,int coal,int crystals,int nuggets,
                          int gridW,int feedMb,int returnedMb) {
        public boolean produced() {
            return crystals>=1 && nuggets>=1 && coal<24 && feedMb>0 && returnedMb>0;
        }
    }
    public static Reading read(ServerLevel l, BlockPos p) {
        var cell=p.offset(2,0,1); var rack=Conduits.get(l,p.east());
        var bank=p.east(6);
        int bankStock=ProcessBuffer.water(l,bank)+ProcessBuffer.water(l,bank.north());
        return new Reading(bankStock,ProcessBuffer.water(l,p),ProcessBuffer.water(l,cell),
                ((Container)l.getBlockEntity(p.north())).countItem(Items.COAL),
                ((Container)l.getBlockEntity(cell.south())).countItem(ETCHED_CRYSTAL.get()),
                ((Container)l.getBlockEntity(cell.east())).countItem(Items.COPPER_NUGGET),
                PowerCircuit.laneW(l,p.east(),11),rack.receipt(1).value(),rack.receipt(2).value());
    }
}
