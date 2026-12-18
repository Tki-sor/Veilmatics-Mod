package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.mojang.authlib.GameProfile;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.phys.Vec3;
@EventBusSubscriber(modid="veilmatics")
public final class LockDrawingClearanceTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","freight_lock_drawing_travel");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LockDrawingClearanceTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),220,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(7,9,8));var rig=CanalLiftTest.build(l,p,true);var src=VoxelPlant.refresh(l,rig.core());
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"freight_builder"));WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        actor.setPos(Vec3.atBottomCenterOf(rig.core().north(2).below()));var cut=ModuleDrawing.capturePlant(actor,rig.core());var drawing=cut.drawing();
        var target=p.south(13);var rotate=Rotation.CLOCKWISE_90;
        for(int x=-6;x<=2;x++)for(int z=-2;z<=6;z++){CanalLiftTest.put(l,target.offset(x,-1,z),BAY_PANEL.get().defaultBlockState());for(int y=0;y<5;y++)CanalLiftTest.put(l,target.offset(x,y,z),Blocks.AIR.defaultBlockState());}
        actor.setPos(Vec3.atBottomCenterOf(target.offset(-2,0,-1)));int slot=9;
        for(var cost:drawing.bill)actor.getInventory().setItem(slot++,new ItemStack(cost.item(),cost.count()));
        var ice=target.offset(p.south().above().subtract(cut.base()).rotate(rotate));
        var gateCore=target.offset(rig.core().subtract(cut.base()).rotate(rotate));
        var quote=new ModulePlacement(actor,drawing,target,rotate);h.assertTrue(quote.issue==ModuleIssue.CLEAR,"empty rotated L can be quoted: "+quote.issue+" at "+quote.problem);
        CanalLiftTest.put(l,ice,Blocks.BARREL.defaultBlockState());((Container)l.getBlockEntity(ice)).setItem(0,new ItemStack(Items.GOLD_INGOT,3));
        var denied=new ModulePlacement(actor,drawing,target,rotate);h.assertTrue(denied.issue==ModuleIssue.LIFT_ROOM&&denied.problem.equals(ice),"mark the precise movable bay and tier, not the core");
        boolean bounced=false;try{quote.build();}catch(ModuleDrawing.Refused refused){bounced=refused.issue==ModuleIssue.LIFT_ROOM&&refused.where.equals(ice);}
        h.assertTrue(bounced&&l.getBlockState(gateCore).isAir()&&!actor.getInventory().isEmpty()&&((Container)l.getBlockEntity(ice)).countItem(Items.GOLD_INGOT)==3,"obstruction after quote neither charged nor overwrote the barrel");
        ((Container)l.getBlockEntity(ice)).clearContent();CanalLiftTest.put(l,ice,Blocks.AIR.defaultBlockState());new ModulePlacement(actor,drawing,target,rotate).build();
        var formed=VoxelPlant.refresh(l,gateCore);h.assertTrue(actor.getInventory().isEmpty()&&formed.formed()&&formed.parts().size()==src.parts().size(),"clear the shaft to place the exact original paid parts");
        h.assertTrue(l.getBlockEntity(gateCore) instanceof CanalLockEntity lift&&lift.water()==0&&lift.cargo().isEmpty(),"no vessel water or payload copied");
        System.out.println("LOCK_BLUEPRINT_PASS rotate=90 shape=L bays=3 rise=3 paidFittings="+drawing.parts.size()+" blockedAt="+ice+" staleQuoteRefused=true storePreserved=3gold copyWater=0 copyFreight=0");h.succeed();
    }
}
