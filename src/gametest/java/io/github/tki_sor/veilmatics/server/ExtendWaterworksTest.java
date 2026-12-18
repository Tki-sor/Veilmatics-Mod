package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.WEST;

import com.mojang.authlib.GameProfile;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class ExtendWaterworksTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","extend_same_paid_plant");
    private static FluidResource water(){return FluidResource.of(Fluids.WATER);}
    private static final BlockPos INLET=new BlockPos(0,0,1);
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ExtendWaterworksTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),300,0,true)));
    }

    private static Map<BlockPos,BlockState> fittings(boolean wide){
        var frame=PLANT_FRAME.get().defaultBlockState();var chamber=VESSEL_CHAMBER.get().defaultBlockState();
        var c=new LinkedHashMap<BlockPos,BlockState>();
        c.put(BlockPos.ZERO,WATERWORKS_CORE.get().defaultBlockState());
        c.put(INLET,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,WEST));
        c.put(new BlockPos(1,0,0),chamber);
        c.put(new BlockPos(0,0,2),chamber);
        c.put(new BlockPos(2,0,0),frame);
        c.put(new BlockPos(2,0,1),frame);
        c.put(new BlockPos(2,0,2),frame);
        c.put(new BlockPos(2,1,2),frame);
        c.put(new BlockPos(2,2,2),VESSEL_GLASS.get().defaultBlockState());
        if(wide){
            c.put(new BlockPos(3,0,2),chamber);
            c.put(new BlockPos(4,0,2),frame);
            c.put(new BlockPos(4,0,3),chamber);
            c.put(new BlockPos(4,0,4),frame);
            c.put(new BlockPos(4,1,4),chamber);
            c.put(new BlockPos(4,2,4),frame);
            c.put(new BlockPos(4,3,4),chamber);
            c.put(new BlockPos(4,4,4),frame);
        }
        return c;
    }
    private static void set(ServerLevel l,BlockPos p,Map<BlockPos,BlockState> layout,Rotation turn){
        layout.forEach((offset,s)->l.setBlockAndUpdate(p.offset(offset.rotate(turn)),s.rotate(turn)));
    }
    private static ResourceHandler<FluidResource> tank(GameTestHelper t,BlockPos core,Rotation turn){
        var cap=t.getLevel().getCapability(Capabilities.Fluid.BLOCK,core.offset(INLET.rotate(turn)),turn.rotate(WEST));
        t.assertTrue(cap!=null,"real retained inlet exposes its water inventory");return cap;
    }
    private static void fill(GameTestHelper t,ResourceHandler<FluidResource> cap,int volume){
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(cap.insert(0,water(),volume,tx),volume,"preexisting retained water is real stored fluid");
            tx.commit();
        }
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var source=t.absolutePos(new BlockPos(3,3,3));var target=t.absolutePos(new BlockPos(14,3,7));
        var large=fittings(true);var small=fittings(false);var turn=Rotation.CLOCKWISE_90;
        for(var cell:large.keySet())l.setBlockAndUpdate(target.offset(cell.rotate(turn)),Blocks.AIR.defaultBlockState());
        set(l,source,large,Rotation.NONE);set(l,target,small,turn);
        var original=VoxelPlant.refresh(l,source);var old=VoxelPlant.refresh(l,target);
        t.assertTrue(original.formed()&&original.bounds().x()==5&&original.bounds().y()==5&&original.bounds().z()==5
                &&old.formed()&&old.bounds().x()==3&&old.bounds().y()==3&&old.bounds().z()==3,"two genuine machines at different dimensions");
        var src=tank(t,source,Rotation.NONE);var dst=tank(t,target,turn);
        fill(t,src,400);fill(t,dst,2500);long prior=dst.getCapacityAsLong(0,water());
        var liveCore=l.getBlockEntity(target);
        var hole=target.offset(new BlockPos(1,1,1).rotate(turn));
        l.setBlockAndUpdate(hole,Blocks.BARREL.defaultBlockState());
        var unrelated=(BarrelBlockEntity)l.getBlockEntity(hole);
        unrelated.setItem(0,new ItemStack(Items.IRON_INGOT,7));
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"plant_extension"));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        var hit=source.offset(INLET);
        actor.setPos(Vec3.atBottomCenterOf(hit.west(2).below()));
        var session=new ModuleSession();
        var survey=session.handle(actor,new ModuleNet.Request(1,ModuleNet.Action.CAPTURE_PLANT.ordinal(),0,0,0,hit,hit));
        t.assertTrue(survey!=null&&survey.kept()==0&&survey.ticket()>0,"the normal live survey knows only the original layout");
        var plan=ModuleDrawing.capturePlant(actor,hit).drawing();
        t.assertValueEqual(plan.parts.size(),large.size(),"only the authentic occupied cells were captured");
        for(int x=-5;x<=1;x++)for(int z=-2;z<=5;z++)
            l.setBlockAndUpdate(target.offset(x,-1,z),BAY_PANEL.get().defaultBlockState());
        actor.setPos(Vec3.atBottomCenterOf(target.offset(-2,0,-1)));
        var out=target.offset(INLET.rotate(turn));var aligned=l.getBlockState(out);
        l.setBlockAndUpdate(out,aligned.setValue(WaterworksBlock.Port.FACING,Direction.UP));
        var obstructed=new ModulePlacement(actor,plan,target,turn);
        t.assertValueEqual(obstructed.issue,ModuleIssue.OBSTRUCTED,"existing fitting facing the wrong way must never be overwritten");
        l.setBlockAndUpdate(out,aligned);
        VoxelPlant.refresh(l,target);
        var extra=target.offset(new BlockPos(5,4,4).rotate(turn));
        l.setBlockAndUpdate(extra,WATERWORKS_CORE.get().defaultBlockState());
        boolean secondRejected=false;
        try{new ModulePlacement(actor,plan,target,turn);}catch(ModuleDrawing.Refused stopped){secondRejected=stopped.issue==ModuleIssue.SPLIT;}
        t.assertTrue(secondRejected,"an existing second core touching the proposed wing must be rejected before charging");
        l.setBlockAndUpdate(extra,Blocks.AIR.defaultBlockState());
        var pre=new ModulePlacement(actor,plan,target,turn);
        t.assertValueEqual(pre.purchase.stream().mapToInt(c->c.count()).sum(),large.size()-small.size(),
                "overlapping machine parts are not on the quote again");
        int slot=9;
        for(var cost:pre.purchase)actor.getInventory().setItem(slot++,new ItemStack(cost.item(),cost.count()));
        var quote=session.handle(actor,new ModuleNet.Request(2,ModuleNet.Action.REVIEW.ordinal(),survey.ticket(),0,turn.ordinal(),target,target));
        t.assertTrue(quote!=null&&quote.issue()==ModuleIssue.CLEAR&&quote.kept()==small.size()
                &&quote.cells().size()-quote.kept()==8&&quote.parts().stream().mapToInt(ModuleNet.Material::count).sum()==8,
                "live replacement quote distinguishes genuinely installed pieces from bought work");
        var wire=io.netty.buffer.Unpooled.buffer();
        try{
            ModuleNet.Report.CODEC.encode(wire,quote);
            var actual=ModuleNet.Report.CODEC.decode(wire);
            t.assertValueEqual(actual,quote,"the exact local client quote carries retained flags through the wire");
        }finally{wire.release();}
        var commit=session.handle(actor,new ModuleNet.Request(3,ModuleNet.Action.BUILD.ordinal(),survey.ticket(),
                quote.sequence(),turn.ordinal(),target,target));
        t.assertTrue(commit!=null&&commit.issue()==ModuleIssue.CLEAR&&commit.kept()==small.size(),
                "normal confirmed request places the eight new blocks with retained count intact");
        var expanded=VoxelPlant.refresh(l,target);
        t.assertTrue(expanded.formed()&&expanded.parts().size()==large.size()&&expanded.bounds().y()==5
                &&l.getBlockEntity(target)==liveCore&&actor.getInventory().isEmpty(),"only paid new cells added; no replacement controller");
        t.assertTrue(l.getBlockEntity(hole)==unrelated&&unrelated.countItem(Items.IRON_INGOT)==7,"working around a real untouched opening");
        t.assertValueEqual(dst.getAmountAsLong(0),2500L,"existing handle and actual stored water were preserved");
        t.assertTrue(dst.getCapacityAsLong(0,water())>prior&&src.getAmountAsLong(0)==400,"added chambers increase capacity without generating or copying water");
        var unchanged=new ModulePlacement(actor,plan,target,turn);
        t.assertTrue(unchanged.purchase.isEmpty()&&unchanged.issue==ModuleIssue.CLEAR,"an all-matching repeated plan is a free no-op");
        unchanged.build();
        t.assertValueEqual(dst.getAmountAsLong(0),2500L,"repeat still preserves water");
        System.out.println("BLUEPRINT_RECEIPT_PASS real rotated 3 cubed to 5 cubed, only 8 net paid cells; 2500mB and existing controller retained; wrong port, second core and unused through-space protected.");
        t.succeed();
    }
}
