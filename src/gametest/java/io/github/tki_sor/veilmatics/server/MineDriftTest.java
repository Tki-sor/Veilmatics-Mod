package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class MineDriftTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"underground_haulage_drift");
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,MineDriftTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));
    }
    private static BlockPos border(ServerLevel l,BlockPos origin){
        int cx=DeepLodes.cell(origin.getX()),cz=DeepLodes.cell(origin.getZ());
        for(int radius=0;radius<12;radius++)for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
            if(Math.max(Math.abs(i),Math.abs(j))!=radius)continue;
            var p=new BlockPos((cx+i)*64-3,182,(cz+j)*64+24);var a=DeepLodes.at(l.getSeed(),p.getX(),p.getZ());
            var b=DeepLodes.at(l.getSeed(),p.getX()+3,p.getZ());
            if(a.present()&&b.present()&&a.material()!=b.material())return p;
        }
        throw new IllegalStateException("No adjacent iron/copper deposits near test");
    }
    private static void put(ServerLevel l,Set<BlockPos> cells,BlockPos p,BlockState s){
        cells.add(p);l.setBlockAndUpdate(p,s);
    }
    private static void put(ServerLevel l,Set<BlockPos> cells,BlockPos p,Block b){put(l,cells,p,b.defaultBlockState());}
    private static int power(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void setSample(GameTestHelper t,BlockPos pos,net.minecraft.world.item.Item sample){
        var l=t.getLevel();var actor=new net.neoforged.neoforge.common.util.FakePlayer(l,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"mine_sampler")){
            @Override public void sendOverlayMessage(net.minecraft.network.chat.Component c){}
        };
        actor.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos.south(2)));
        var stack=new net.minecraft.world.item.ItemStack(sample,2);var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        actor.setItemInHand(hand,stack);var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),Direction.UP,pos,false);
        t.assertTrue(l.getBlockState(pos).useItemOn(stack,l,actor,hand,hit).consumesAction(),"Real sample marks a physical unloading floor");
        t.assertValueEqual(stack.getCount(),2,"Routing with an ore sample consumes or creates no items");
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var foot=border(l,t.absolutePos(BlockPos.ZERO));var core=foot.west();var top=foot.above(2);var out=top.north();var bin=top.north(2);var upper=foot.above(3).east();var highBin=upper.east();
        var below=foot.below();var bend=foot.below(2);var wall=bend.east(3);var bell=wall.west();var bridge=bend.north().east();
        var boiler=core.south(2);var in=l.getSeed();var far=DeepLodes.at(in,wall.getX(),wall.getZ());var near=DeepLodes.at(in,foot.getX(),foot.getZ());
        var grade=far.grade();var item=far.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        var wrong=near.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        var cells=new LinkedHashSet<BlockPos>();int z=foot.getZ()>>4;var loaded=new ArrayList<Integer>();for(int i=(foot.getX()>>4);i<=(wall.getX()>>4);i++){if(l.setChunkForced(i,z,true))loaded.add(i);l.getChunk(i,z);}
        int[] start=new int[2],credit={0};long[] resumed={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,foot)&&MechanicalPressBlock.active(l,wall),"Both geological cells ticking"))
        .thenExecute(()->{
            for(int x=-2;x<=3;x++)for(int y=-3;y<=3;y++)for(int zz=-2;zz<=3;zz++)t.assertTrue(l.getBlockState(foot.offset(x,y,zz)).isAir(),"Clear native site");
            start[0]=DeepLodeReserves.remaining(l,foot);start[1]=DeepLodeReserves.remaining(l,wall);
            put(l,cells,foot,SHAFT_COLLAR.get());put(l,cells,foot.above(),SKIP_GUIDE.get());put(l,cells,top,SKIP_GUIDE.get());put(l,cells,foot.above(3),HEAD_SHEAVE.get());
            put(l,cells,out,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));put(l,cells,bin,Blocks.BARREL);
            put(l,cells,upper,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.EAST));
            put(l,cells,highBin,Blocks.BARREL);setSample(t,out,item);setSample(t,upper,item);
            // Temporarily hold the upper chute so the first round books the low floor.
            put(l,cells,upper.south(),Blocks.REDSTONE_BLOCK);
            put(l,cells,below,MINE_GALLERY.get());put(l,cells,bend,MINE_GALLERY.get());put(l,cells,bend.north(),MINE_GALLERY.get());put(l,cells,bridge,MINE_GALLERY.get());
            put(l,cells,bend.east(),MINE_GALLERY.get());put(l,cells,bell,ORE_DRAWBELL.get().defaultBlockState().setValue(MineDrifts.Drawbell.FACE,Direction.EAST));
            // bend.east() is directly adjacent to bend. Descend once more before
            // turning back so the player must really build the underground dogleg.
            put(l,cells,bend,Blocks.AIR);put(l,cells,below.north(),MINE_GALLERY.get());put(l,cells,wall,Blocks.AIR);
            put(l,cells,core,PIT_WINDER.get());put(l,cells,core.south(),POWER_CABLE.get());
            put(l,cells,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,3));
            var shape=VoxelPlant.refresh(l,core);t.assertTrue(shape.formed(),"Underground drift and tall shaft form a single irregular mining works");
            t.assertValueEqual(PitWorks.haul(l,shape,bell),6,"Shortest legal route takes 6 actual pieces including drawbell");
        }).thenExecuteAfter(26,()->{
            t.assertValueEqual(power(l,boiler),12000,"A drawbell in empty air does not prospect the headframe");
            put(l,cells,wall,Blocks.STONE);
        }).thenWaitUntil(()->{
            var holder=ProcessBuffer.get(l,foot,false);t.assertTrue(holder.joules()>0&&wall.equals(holder.pitOreFace),"Paid skip records the actual remote working face");
        }).thenExecute(()->{
            var holder=ProcessBuffer.get(l,foot,false);credit[0]=holder.joules();
            var r=l.registryAccess();var tag=holder.saveWithoutMetadata(r);holder.pitOreFace=null;
            holder.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,r,tag));
            t.assertTrue(wall.equals(holder.pitOreFace),"Remote deposit stays booked over save and reload");put(l,cells,bridge,Blocks.AIR);
            VoxelPlant.refresh(l,core);
        }).thenExecuteAfter(42,()->{
            t.assertValueEqual(DeepLodeReserves.remaining(l,wall),start[1],"No reserve debit through a severed drift");
            t.assertValueEqual(power(l,boiler),12000-credit[0],"No paid work or new output behind missing track");
            put(l,cells,bridge,MINE_GALLERY.get());VoxelPlant.refresh(l,core);resumed[0]=t.getTick();
        }).thenWaitUntil(()->t.assertValueEqual(((Container)l.getBlockEntity(bin)).countItem(item),grade,"Remote ore makes it through the dogleg and up the shaft; "+PitWorks.haul(l,VoxelPlant.read(l,core),bell)+" track pieces; collar="+ProcessBuffer.get(l,foot,false).joules()))
        .thenExecute(()->{
            t.assertValueEqual(((Container)l.getBlockEntity(bin)).countItem(wrong),0,"No ore stolen from the winding house's deposit");
            t.assertValueEqual(DeepLodeReserves.remaining(l,foot),start[0],"Shaft-side deposit unchanged");
            t.assertValueEqual(DeepLodeReserves.remaining(l,wall),start[1]-grade,"Face-side deposit debited only at physical delivery");
            t.assertValueEqual(power(l,boiler),6800,"4kJ hoist plus 6 real haul pieces at 200J");
            t.assertTrue(t.getTick()-resumed[0]<=140,"Haul clock excludes natural chunk generation");
            System.out.printf("VEIL_REMOTE_DRIFT: actual %s x%d from adjoining %d,%d, not local %s; 6 physical haul pieces + two-storey hoist 5200J; local %d unchanged, remote %d -> %d; track break/save/restore paid once.%n",item,grade,far.cellX(),far.cellZ(),wrong,start[0],start[1],start[1]-grade);
        }).thenWaitUntil(()->{
            var h=ProcessBuffer.get(l,foot,false);
            t.assertTrue(h.joules()>0&&wall.equals(h.pitOreFace),"Another copper trip has demonstrably paid real work");
        }).thenExecute(()->{
            credit[0]=ProcessBuffer.get(l,foot,false).joules();put(l,cells,bridge,Blocks.AIR);
            put(l,cells,below.west(),ORE_DRAWBELL.get().defaultBlockState().setValue(MineDrifts.Drawbell.FACE,Direction.WEST));
            put(l,cells,below.west(2),Blocks.STONE);VoxelPlant.refresh(l,core);
        }).thenExecuteAfter(30,()->{
            var h=ProcessBuffer.get(l,foot,false);
            t.assertValueEqual(h.joules(),credit[0],"A new iron branch does not steal paid distant copper work");
            t.assertValueEqual(power(l,boiler),6800-credit[0],"No power spent while the booked face is cut");
            var actor=new net.neoforged.neoforge.common.util.FakePlayer(l,
                      new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"mine_foreman")){
                @Override public void sendOverlayMessage(net.minecraft.network.chat.Component c){}
            };
            actor.setShiftKeyDown(true);actor.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(foot.south(2)));
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(foot),Direction.UP,foot,false);
            t.assertTrue(l.getBlockState(foot).useWithoutItem(l,actor,hit).consumesAction(),"Empty-handed foreman can release the broken drift");
            t.assertTrue(h.pitOreFace==null&&h.joules()==credit[0],"Manual release keeps work, not a duplicate ore claim");
            put(l,cells,upper.south(),Blocks.AIR); // Both floors still have the distant ore sample.
        }).thenExecuteAfter(30,()->{
            t.assertValueEqual(power(l,boiler),6800-credit[0],"No matching floor: second branch stays parked without buying power");
            t.assertValueEqual(((Container)l.getBlockEntity(highBin)).countItem(wrong),0,"No cross-feed despite an open upper barrel");
            setSample(t,upper,wrong); // Distinct upper destination for the new rock.
            var upperState=l.getBlockState(upper);
            t.assertValueEqual(((PitWorks.Tippler)upperState.getBlock()).planState(upperState).getValue(PitWorks.Tippler.ASSAY),
                    upperState.getValue(PitWorks.Tippler.ASSAY),"A paid blueprint retains its sample, not actual ore");
        }).thenWaitUntil(()->t.assertValueEqual(((Container)l.getBlockEntity(highBin)).countItem(wrong),near.grade(),"Actual receipt from second vein on third floor"))
        .thenExecute(()->{
            t.assertValueEqual(DeepLodeReserves.remaining(l,wall),start[1]-grade,"Released face is not mined a second time");
            t.assertValueEqual(DeepLodeReserves.remaining(l,foot),start[0]-near.grade(),"New face accounts only for its own delivered ore");
            t.assertValueEqual(power(l,boiler),1900,"Reassigned skip uses already paid work toward 4.9 kJ local route including the extra storey");
            t.assertValueEqual(((Container)l.getBlockEntity(bin)).countItem(wrong),0,"Third-floor ore never enters the low barrel");
            t.assertValueEqual(((Container)l.getBlockEntity(highBin)).countItem(item),0,"Second-floor ore never enters the upper barrel");
            setSample(t,upper,wrong);
            t.assertValueEqual((int)l.getBlockState(upper).getValue(PitWorks.Tippler.ASSAY),0,"Same sample again restores unrestricted dispatch");
            System.out.printf("VEIL_DRIFT_REASSIGN: preserved %dJ on player command after severed remote drift; two distinct sampled unloading floors delivered without mixing, now %d local ore, remote untouched, 1900J left of original 12000J.%n",credit[0],near.grade());
            for(var p:new ArrayList<>(cells).reversed())l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());for(int x:loaded)l.setChunkForced(x,z,false);
        }).thenSucceed();
    }
}
