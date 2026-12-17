package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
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

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class MachineCutTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"cut_one_formed_machine");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,MachineCutTests::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),100,0,true)));
    }

    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(2,2,4);var origin=h.absolutePos(p);
        for(int i=0;i<5;i++){
            h.setBlock(p.offset(i,0,0),PLANT_FRAME.get());
            h.setBlock(p.offset(i,0,4),PLANT_FRAME.get());
            h.setBlock(p.offset(0,0,i),PLANT_FRAME.get());
            h.setBlock(p.offset(4,i,4),PLANT_FRAME.get());
        }
        h.setBlock(p,INDUCTION_HEARTH.get());
        h.setBlock(p.above(),CHARGE_HATCH.get());
        h.setBlock(p.east().above(),MELT_CRUCIBLE.get());
        h.setBlock(p.east(),HEARTH_WINDING.get());
        var mouth=p.east(2).above();
        h.setBlock(mouth,CASTING_TAP.get());
        var oldHole=p.offset(2,1,2);
        h.setBlock(oldHole,Blocks.BARREL); // A real paid-buildable block, but not part of this machine.
        h.getBlockEntity(oldHole,BarrelBlockEntity.class).setItem(0,new ItemStack(Items.DIAMOND,7));
        var shell=VoxelPlant.refresh(l,origin);
        h.assertTrue(shell.formed()&&shell.bounds().x()==5&&shell.bounds().y()==5&&shell.bounds().z()==5,
                "Open asymmetric 5×5×5 source formed");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,origin,Direction.WEST);
        h.assertTrue(pipe!=null,"A real wet old core");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),1000,tx),1000,"Fill original, not the stencil");
            tx.commit();
        }
        var hit=h.absolutePos(mouth);
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"machine_cut"));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        actor.setPos(Vec3.atBottomCenterOf(hit.north(2).below()));
        var session=new ModuleSession();
        var note=session.handle(actor,new ModuleNet.Request(1,ModuleNet.Action.CAPTURE_PLANT.ordinal(),
                0,0,0,hit,hit));
        h.assertTrue(note!=null&&note.issue()==ModuleIssue.CLEAR&&note.pin().equals(origin)
                &&note.cells().size()==shell.parts().size(),"Actual planner return must use exact fitted cells and correct origin: "+note);
        var plan=ModuleDrawing.capturePlant(actor,hit).drawing();
        h.assertTrue(plan.bill.stream().noneMatch(b->b.item()==Items.BARREL||b.item()==Items.DIAMOND)
                &&plan.bill.stream().mapToInt(b->b.count()).sum()==plan.parts.size(),"Pay only the actual installed parts");
        var target=h.absolutePos(new BlockPos(12,2,4));
        var turn=Rotation.CLOCKWISE_90;
        for(var part:plan.parts)l.setBlockAndUpdate(target.offset(part.offset().rotate(turn)),Blocks.AIR.defaultBlockState());
        var newHole=target.offset(new BlockPos(2,1,2).rotate(turn));
        l.setBlockAndUpdate(newHole,Blocks.BARREL.defaultBlockState());
        var decoy=(BarrelBlockEntity)l.getBlockEntity(newHole);
        decoy.setItem(0,new ItemStack(Items.GOLD_INGOT,3));
        int slot=9;
        for(var item:plan.bill)actor.getInventory().setItem(slot++,new ItemStack(item.item(),item.count()));
        // The existing paid planner reaches taller builds only from a real
        // connected workshop floor, not by granting the actor creative range.
        for(int x=-4;x<=0;x++)for(int z=-2;z<=4;z++)
            l.setBlockAndUpdate(target.offset(x,-1,z),BAY_PANEL.get().defaultBlockState());
        actor.setPos(Vec3.atBottomCenterOf(target.offset(-2,0,-1)));
        var build=new ModulePlacement(actor,plan,target,turn);
        h.assertValueEqual(build.issue,ModuleIssue.CLEAR,"Deploy the rotated machine without overwriting its hole: "+build.problem);
        build.build();
        h.assertTrue(actor.getInventory().isEmpty() && VoxelPlant.refresh(l,target).parts().size()==shell.parts().size(),
                "Rotated machine uses exactly the paid parts");
        h.assertTrue(l.getBlockState(newHole).is(Blocks.BARREL)&&decoy.countItem(Items.GOLD_INGOT)==3
                && h.getBlockEntity(oldHole,BarrelBlockEntity.class).countItem(Items.DIAMOND)==7,
                "The surrounding live world and its inventory are not in the stencil");
        h.assertTrue(ProcessBuffer.water(l,target)==0&&ProcessBuffer.water(l,origin)==1000,
                "The copy carries no liquid or paid work");
        System.out.println("VEIL_MACHINE_CUT: one actual 5x5x5 foundry, exact "+plan.parts.size()
                +" occupied cells, rotated survival paid; unrelated barrel in original/target hole untouched, original 1000mB, copy 0mB");
        h.succeed();
    }
}
