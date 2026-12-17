package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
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
public final class IsolationYardTest {
    static Identifier id(String path){return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,path);}
    static final Identifier ID=id("divided_machines");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,IsolationYardTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),id("workshop_test"),100,0,true)));}
    static void put(ServerLevel l,BlockPos p,BlockState state){l.setBlock(p,state,Block.UPDATE_ALL);}
    static int pour(ServerLevel l,BlockPos p,Direction d,int n){
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,p,d);if(cap==null)return 0;
        try(var tx=Transaction.openRoot()){int it=cap.insert(0,FluidResource.of(Fluids.WATER),n,tx);tx.commit();return it;}
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var a=h.absolutePos(new BlockPos(3,3,4));var b=a.east(3);
        var wall=a.east();var touch=b.west();
        var split=ISOLATION_FRAME.get().defaultBlockState().setValue(IsolationFrameBlock.FACING,EAST);
        var chamber=VESSEL_CHAMBER.get().defaultBlockState();var frame=PLANT_FRAME.get().defaultBlockState();
        for(var c:java.util.List.of(a,b)){put(l,c,WATERWORKS_CORE.get().defaultBlockState());put(l,c.above(),chamber);}
        put(l,a.west(),VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,WEST));
        put(l,b.east(),VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,EAST));
        put(l,wall,split);put(l,touch,frame);
        var right=VoxelPlant.refresh(l,b);var left=VoxelPlant.refresh(l,a);
        h.assertTrue(right.formed()&&left.formed()&&right.parts().size()==4&&left.parts().size()==4&&right.core().equals(b)&&left.core().equals(a),"adjacent cores belong to two complete and separate machines");
        h.assertTrue(!VoxelPlantBlock.joined(l.getBlockState(wall),EAST)&&!VoxelPlantBlock.joined(l.getBlockState(touch),WEST),"both baked skins close at the same contact plane");
        h.assertTrue(pour(l,a.west(),WEST,3510)==3510&&pour(l,b.east(),EAST,620)==620,"fill both real and independent water inventories");
        // A second, uncontrolled edge really does bypass the wall; sealing it restores the two plants.
        put(l,wall.above(),frame);put(l,touch.above(),frame);
        h.assertTrue(VoxelPlant.refresh(l,b).phase()==VoxelPlant.Phase.CONFLICT,"an unsealed second joint reaches both cores");
        put(l,touch.above(),split.setValue(IsolationFrameBlock.FACING,WEST));
        h.assertTrue(VoxelPlant.refresh(l,a).formed()&&VoxelPlant.refresh(l,b).formed(),"a seal on the far side is equally effective");
        // A structural loop reaches both of these members from above. It must never silently re-open the isolated face.
        put(l,wall,split.setValue(IsolationFrameBlock.FACING,WEST));
        h.assertTrue(VoxelPlant.refresh(l,b).phase()==VoxelPlant.Phase.CONFLICT,"rotating the lower bevel reopens contact through the neighbouring upper path");
        put(l,wall,split);VoxelPlant.refresh(l,a);VoxelPlant.refresh(l,b);
        h.assertTrue(((WaterworksEntity)l.getBlockEntity(a)).volume()==3510&&((WaterworksEntity)l.getBlockEntity(b)).volume()==620,"structural conflicts and restoration neither merge nor destroy stored liquid");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"split_fixture"));WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        actor.setPos(Vec3.atBottomCenterOf(a.north(2)));
        var cut=ModuleDrawing.capturePlant(actor,a);var plan=cut.drawing();
        h.assertTrue(plan.parts.size()==5 && plan.bill.stream().filter(k->k.item()==ISOLATION_FRAME_ITEM.get()).mapToInt(k->k.count()).sum()==1,"capture only this plant and bill the real gasketed frame, not the neighbour");
        var turn=Rotation.CLOCKWISE_90;var base=h.absolutePos(new BlockPos(10,3,4));
        for(int x=-4;x<=3;x++)for(int z=-2;z<=4;z++)put(l,base.offset(x,-1,z),BAY_PANEL.get().defaultBlockState());
        actor.setPos(Vec3.atBottomCenterOf(base.offset(-2,0,-1)));int slot=9;
        for(var it:plan.bill)actor.getInventory().setItem(slot++,new ItemStack(it.item(),it.count()));
        var build=new ModulePlacement(actor,plan,base,turn);
        h.assertTrue(build.issue==ModuleIssue.CLEAR,"real paid build fits: "+build.issue+" at "+build.problem);build.build();
        var copyWall=base.offset(wall.subtract(cut.base()).rotate(turn));var copyCore=base.offset(a.subtract(cut.base()).rotate(turn));
        h.assertTrue(actor.getInventory().isEmpty()&&l.getBlockState(copyWall).getValue(IsolationFrameBlock.FACING)==SOUTH&&VoxelPlant.refresh(l,copyCore).formed(),"quarter-turn preserves physical seal and pays every bill item");
        h.assertTrue(((WaterworksEntity)l.getBlockEntity(copyCore)).volume()==0,"a blueprint never copies either wet store");
        System.out.println("ISOLATED_PLANTS both_live=true shared_wall_faces=2 unsealed_bypass=conflict retained_water_mB=3510+620 copy_paid_cells=5 rotated_seal=south copy_mB=0");
        h.succeed();
    }
}
