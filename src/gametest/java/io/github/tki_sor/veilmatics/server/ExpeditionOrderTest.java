package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A shaft extension is built with material produced by the factory, not supplied by the fixture.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class ExpeditionOrderTest {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","machine_shop_equips_a_remote_drift");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,ExpeditionOrderTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),6000,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static Container box(ServerLevel l,BlockPos p,ItemStack... contents){put(l,p,Blocks.BARREL);var c=(Container)l.getBlockEntity(p);for(int i=0;i<contents.length;i++)c.setItem(i,contents[i]);c.setChanged();return c;}
    static void wire(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,PowerCableBlock.connections(l,p,POWER_CABLE.get().defaultBlockState(),Set.of()));}
    static void generator(ServerLevel l,BlockPos p,Direction out,int coal){
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,out));box(l,p.above(),new ItemStack(Items.COAL,coal));
        var water=box(l,p.relative(out.getOpposite()));for(int i=0;i<coal;i++)water.setItem(i,new ItemStack(Items.WATER_BUCKET));water.setChanged();
    }
    static OrderRackEntity rack(ServerLevel l,BlockPos pos,Direction facing,KitOrder... rows){
        l.setBlockAndUpdate(pos,ORDER_RACK.get().defaultBlockState().setValue(OrderRackBlock.FACING,facing));var r=(OrderRackEntity)l.getBlockEntity(pos);
        r.setItem(0,KitDocketItem.issue(new KitDocketItem.Bill(List.of(rows))));return r;
    }
    static BlockPos border(ServerLevel l,BlockPos origin){
        int cx=DeepLodes.cell(origin.getX()),cz=DeepLodes.cell(origin.getZ());
        for(int r=0;r<12;r++)for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(Math.max(Math.abs(i),Math.abs(j))!=r)continue;
            int x=(cx+i)*64-3,z=(cz+j)*64+24;
            var a=DeepLodes.at(l.getSeed(),x,z);var b=DeepLodes.at(l.getSeed(),x+3,z);
            if(a.present()&&b.present()&&a.material()!=b.material())return new BlockPos(x,0,z);
        }throw new IllegalStateException("No nearby adjacent iron and copper fields");
    }
    static ItemStack take(Container c,Item i,int amt){for(int s=0;s<c.getContainerSize();s++)if(c.getItem(s).is(i)&&c.getItem(s).getCount()>=amt)return c.removeItem(s,amt);throw new IllegalStateException("Unmade construction material "+i);}
    static void place(GameTestHelper t,FakePlayer worker,BlockPos support,Direction face,Block result){
        var l=t.getLevel();var at=support.relative(face);worker.setPos(Vec3.atCenterOf(at).add(1.5,1.5,1.5));worker.setYRot(-90);
        int n=worker.getMainHandItem().getCount();
        var hit=new BlockHitResult(Vec3.atCenterOf(support).add(.5*face.getStepX(),.5*face.getStepY(),.5*face.getStepZ()),face,support,false);
        var used=worker.gameMode.useItemOn(worker,l,worker.getMainHandItem(),MAIN_HAND,hit);
        t.assertTrue(used.consumesAction()&&l.getBlockState(at).is(result)&&worker.getMainHandItem().getCount()==n-1,
                "Survival installation at "+at+" costs exactly one manufactured "+result+"; got "+l.getBlockState(at)+" / "+used);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var bed=t.absolutePos(new BlockPos(8,3,8));var jig=bed.east();var drum=jig.north();var raw=bed.west();var out=jig.east();
        var head=raw.north();var core=head.north();var vice=head.west();var mouth=core.north();var stock=mouth.west(4);
        var horizontal=border(l,bed.offset(-2560,0,1536));var fchunks=new ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int cx=(horizontal.getX()-2)>>4;cx<=(horizontal.getX()+3)>>4;cx++){int cz=horizontal.getZ()>>4;if(l.setChunkForced(cx,cz,true))fchunks.add(new net.minecraft.world.level.ChunkPos(cx,cz));l.getChunk(cx,cz);}
        var store=box(l,raw,new ItemStack(Items.RAIL,3),new ItemStack(Items.IRON_NUGGET,12),new ItemStack(IRON_PLATE.get(),2),new ItemStack(Items.IRON_INGOT,2),new ItemStack(Items.HOPPER));var product=box(l,out);
        l.setBlockAndUpdate(bed,LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST));
        l.setBlockAndUpdate(jig,JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST));l.setBlockAndUpdate(bed.above(),AssemblyGantryBlock.fit(l,bed.above()));
        for(var p:List.of(bed,jig)){var s=l.getBlockState(p);MachinePorts.resolve(l,p,s).with(FEED,WEST).with(PRODUCT,EAST).with(POWER,DOWN).write(l,p,s);}
        l.setBlockAndUpdate(drum,DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING,SOUTH));
        var jPower=bed.west(2).below();generator(l,jPower,EAST,2);for(var p:List.of(raw.below(),bed.below(),jig.below()))wire(l,p);
        // The central bearing spindle discharges straight into the assembly workshop's raw inventory.
        put(l,core,PRECISION_WORKS.get());put(l,core.above(),PLANT_FRAME.get());put(l,head,BORING_SLIDE.get());put(l,vice,WORKHOLDING_BED.get());put(l,mouth,MACHINING_PORT.get());
        var sPower=core.west(2);generator(l,sPower,EAST,1);wire(l,core.west());
        var source=box(l,stock,new ItemStack(IRON_BLANK.get()),new ItemStack(COPPER_STRIP.get()));
        for(int d=1;d<=2;d++)l.setBlockAndUpdate(mouth.west(d),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        var feeder=mouth.west(3);l.setBlockAndUpdate(feeder,DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING,EAST));
        var form=VoxelPlant.refresh(l,core);t.assertTrue(FormedBoring.installed(l,core,form)==1,"Physical spindle, vice, shell opening and one active stock feeder");
        // The extension belongs to a factory that has already studied hoisting.
        // Only the technology history is supplied, not any requested material or finished article.
        var ledger=ResearchLedger.get(l);String tech="headframe_hoisting";
        if(!ResearchLedger.has(l,tech)){t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,tech),"Valid prior research chain");
            int guard=0;while(!ResearchLedger.has(l,tech)&&guard++<5000){var sample=ledger.request();t.assertTrue(sample!=null&&ledger.complete(l,sample),"Record prior research receipt");}}
        t.assertTrue(Manufacturing.missing(l,ORE_DRAWBELL_ITEM.get())==null,"Workshop is licensed");
        var upstream=rack(l,core.east(),WEST,new KitOrder(PRECISION_BEARING.get(),1));var downstream=rack(l,drum.above(),DOWN,new KitOrder(MINE_GALLERY_ITEM.get(),6),new KitOrder(ORE_DRAWBELL_ITEM.get(),1));
        var worker=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"mine-fitters")){@Override public void sendOverlayMessage(net.minecraft.network.chat.Component c){}};
        worker.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);worker.setShiftKeyDown(true);t.assertTrue(worker.getInventory().isEmpty(),"Construction crew starts empty");
        var excavated=new LinkedHashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        var foot=new BlockPos[1];int[] res=new int[2];boolean[] natural={false},carried={false};
        t.startSequence().thenWaitUntil(()->{
            for(int d=1;d<=2;d++)if(l.getBlockEntity(mouth.west(d)) instanceof TransportBlockEntity convey&&convey.hasCargo())carried[0]=true;
            if(t.getTick()%100==1)System.out.printf("EXPEDITION commissioning t=%d drum=%s table=%s goods=%d/%d stock=%d/%d bearing=%d sell=%d shop=%b assembly=%b%n",t.getTick(),((DieDrumEntity)l.getBlockEntity(drum)).phase(),((JigTableEntity)l.getBlockEntity(jig)).phase(),product.countItem(MINE_GALLERY_ITEM.get()),product.countItem(ORE_DRAWBELL_ITEM.get()),source.countItem(IRON_BLANK.get()),source.countItem(COPPER_STRIP.get()),store.countItem(PRECISION_BEARING.get()),upstream.returned(),upstream.clipped(),downstream.clipped());
            t.assertTrue(product.countItem(MINE_GALLERY_ITEM.get())==6&&product.countItem(ORE_DRAWBELL_ITEM.get())==1&&upstream.returned()==1&&downstream.returned()==1,"Full extension kit has arrived from the real works");
        }).thenExecute(()->{
            t.assertTrue(carried[0]&&source.isEmpty()&&store.isEmpty(),"Both raw machining parts were shipped, bearing entered the bell, and no other ingredient is left");
            var p=horizontal;int top=l.getHeight(Heightmap.Types.WORLD_SURFACE,p.getX()+3,p.getZ());
            for(int wy=top-1;wy>=l.getMinY()+1;wy--){var w=new BlockPos(p.getX()+3,wy,p.getZ());if(MineDrifts.wall(l,w,WEST)){foot[0]=new BlockPos(p.getX(),wy+2,p.getZ());natural[0]=true;break;}}
            if(foot[0]==null){foot[0]=new BlockPos(p.getX(),Math.max(top+6,90),p.getZ());var placedWall=foot[0].below(2).east(3);excavated.put(placedWall,l.getBlockState(placedWall));put(l,placedWall,Blocks.STONE);}
            var f=foot[0];var bend=f.below(2);var wall=bend.east(3);
            var shaft=f.west();var furnace=shaft.south(2);
            for(var at:List.of(f.below(),f.below().north(),bend.north(),bend.north().east(),bend.east(),bend.east(2),f,f.above(),f.above(2),f.above(2).north(),f.above(2).north(2),shaft,shaft.south(),furnace,furnace.above(),furnace.south())){
                t.assertTrue(l.getBlockEntity(at)==null,"Disallow an occupied commissioning site");excavated.put(at,l.getBlockState(at));
            }
            res[0]=DeepLodeReserves.remaining(l,f);res[1]=DeepLodeReserves.remaining(l,wall);
            // Excavation removes only the six commissioned track positions; the receiving native rock is untouched.
            for(var at:List.of(f.below(),f.below().north(),bend.north(),bend.north().east(),bend.east(),bend.east(2)))put(l,at,Blocks.AIR);
            put(l,f,SHAFT_COLLAR.get());put(l,f.above(),SKIP_GUIDE.get());put(l,f.above(2),HEAD_SHEAVE.get());
            l.setBlockAndUpdate(f.above(2).north(),ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,NORTH));box(l,f.above(2).north(2));
            var winder=f.west();put(l,winder,PIT_WINDER.get());generator(l,winder.south(2),NORTH,1);wire(l,winder.south());
            worker.setItemInHand(MAIN_HAND,take(product,MINE_GALLERY_ITEM.get(),6));
            place(t,worker,f,DOWN,MINE_GALLERY.get());place(t,worker,f.below(),NORTH,MINE_GALLERY.get());place(t,worker,f.below().north(),DOWN,MINE_GALLERY.get());
            place(t,worker,bend.north(),EAST,MINE_GALLERY.get());place(t,worker,bend.north().east(),SOUTH,MINE_GALLERY.get());
            var spare=worker.getMainHandItem();t.assertValueEqual(spare.getCount(),1,"Six built, five installed in the irregular dogleg");worker.getInventory().setItem(1,spare);
            worker.setItemInHand(MAIN_HAND,take(product,ORE_DRAWBELL_ITEM.get(),1));place(t,worker,bend.east(),EAST,ORE_DRAWBELL.get());
            t.assertTrue(product.isEmpty()&&worker.getInventory().countItem(MINE_GALLERY_ITEM.get())==1&&worker.getInventory().countItem(ORE_DRAWBELL_ITEM.get())==0,"Physical bill of materials is conserved");
            var connected=VoxelPlant.refresh(l,winder);t.assertTrue(connected.formed()&&PitWorks.haul(l,connected,bend.east(2))==6&&MineDrifts.wall(l,wall,WEST),"Self-made route reaches the ore-bearing wall");
        }).thenWaitUntil(()->{
            var f=foot[0];var wall=f.below(2).east(3);var far=DeepLodes.at(l.getSeed(),wall.getX(),wall.getZ());var near=DeepLodes.at(l.getSeed(),f.getX(),f.getZ());var bin=(Container)l.getBlockEntity(f.above(2).north(2));var ore=far.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
            t.assertValueEqual(bin.countItem(ore),far.grade(),"Commissioned extension is delivering real remote ore");t.assertTrue(near.material()!=far.material()&&DeepLodeReserves.remaining(l,f)==res[0]&&DeepLodeReserves.remaining(l,wall)==res[1]-far.grade(),"Only the adjoining deposit was debited");
            System.out.printf("EXPEDITION_ORDER_PASS real_stock_to_bearing=1 rail_and_nuggets_to_gallery=6 hoppers_to_drawbell=1 placed_by_survival=6 spare_gallery=1 remote=%s x%d remote_before=%d after=%d local_untouched=%d native_rock=%b%n",ore,far.grade(),res[1],res[1]-far.grade(),res[0],natural[0]);
            for(var at:new ArrayList<>(excavated.keySet()).reversed())l.setBlockAndUpdate(at,excavated.get(at));
            for(var c:fchunks)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
    private ExpeditionOrderTest(){}
}
