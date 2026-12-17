package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A real four-shaft recipe is made from two iron and one copper ingot. The
/// test supplies parts and power, never shafts, paid progress or freight.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class GantryShippingTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("veilmatics", "gantry_freight");
    private static final Identifier BELT_ID = Identifier.fromNamespaceAndPath("veilmatics","gantry_belt");
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION, r -> {r.register(ID,GantryShippingTest::run);r.register(BELT_ID,GantryShippingTest::belt);});
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        var key=ResourceKey.create(Registries.TEST_FUNCTION,ID);
        e.registerTest(ID,new FunctionGameTestInstance(key,new TestData<>(e.registerEnvironment(ID),
                Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),430,0,true)));
        e.registerTest(BELT_ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,BELT_ID),
                new TestData<>(e.registerEnvironment(BELT_ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),440,0,true)));
    }
    private static void belt(GameTestHelper t) {
        var l=t.getLevel();
        var bed=t.absolutePos(new BlockPos(4,2,4)); var die=bed.east(); var start=bed.above();
        var s1=start.south(); var s2=s1.above(); var end=s2.east();
        var s=LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST);
        var j=JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST);
        l.setBlockAndUpdate(bed,s); l.setBlockAndUpdate(die,j);
        l.setBlockAndUpdate(start,AssemblyGantryBlock.fit(l,start));
        for (var b:List.of(s1,s2)) l.setBlockAndUpdate(b,KITTING_RAIL.get().defaultBlockState());
        l.setBlockAndUpdate(end,ASSEMBLY_OUTFEED.get().defaultBlockState());
        // A second overhead branch gives the productive shipper a real sibling
        // without making its finished-goods bin available as a source of blanks.
        var another=start.west(); l.setBlockAndUpdate(another,STOCK_GRIP.get().defaultBlockState());
        MachinePorts.resolve(l,bed,s).with(FEED,WEST).with(PRODUCT,EAST).with(POWER,DOWN).write(l,bed,s);
        MachinePorts.resolve(l,die,j).with(FEED,WEST).with(PRODUCT,EAST).with(POWER,DOWN).write(l,die,j);
        var boiler=die.below().east();
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(die.below(),PowerCableBlock.connections(l,die.below(),POWER_CABLE.get().defaultBlockState(),Set.of()));
        var jig=(JigTableEntity)l.getBlockEntity(die);
        var endBE=(AssemblyOutfeedEntity)l.getBlockEntity(end);

        var shaft=SHAFT_ITEM.get();
        jig.setSample(l,new ItemStack(shaft));
        var sheet=JigPattern.find(l,shaft,null);
        for(int i=0;i<9;i++) if (!sheet.empty(i)) jig.setItem(i,new ItemStack(sheet.choices(i).getFirst()));

        var foot=end.below();var output=foot.east();
        l.setBlockAndUpdate(foot,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        l.setBlockAndUpdate(output,WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,UP));
        var box=(Container)l.getBlockEntity(output);
        for(int i=0;i<box.getContainerSize();i++) box.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        var belt=(TransportBlockEntity)l.getBlockEntity(foot);
        t.assertTrue(l.getBlockState(end).getValue(AssemblyOutfeedBlock.BELT),"A real level belt opens the chute");
        int[] phase={0};long[] jam={0};
        t.succeedWhen(()->{
            long now=l.getGameTime();
            if(phase[0]==0 && belt.cargo().is(shaft) && endBE.aboard()==3) {
                jam[0]=now;phase[0]=1;
            }
            if(phase[0]==1 && now-jam[0]>26) {
                t.assertTrue(belt.cargo().getCount()==1 && endBE.aboard()==3 && box.countItem(shaft)==0,
                        "One real shaft backs up on the belt; its other three stay in the car");
                var saved=endBE.saveWithoutMetadata(l.registryAccess());
                endBE.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),saved));
                endBE.onLoad();box.removeItemNoUpdate(0);box.setChanged();phase[0]=2;
            }
            t.assertTrue(phase[0]==2 && endBE.stowed() && belt.cargo().isEmpty() && box.countItem(shaft)==4,
                    "Belt takes all four individually, no duplicates; stage "+phase[0]+", cargo "+endBE.aboard());
            t.assertTrue(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler))==28000-JigTableEntity.WORK_J,
                    "One authentic manufacturing stroke only");
        });
    }
    private static void run(GameTestHelper t) {
        var l=t.getLevel();
        var bed=t.absolutePos(new BlockPos(4,2,4)); var die=bed.east(); var start=bed.above();
        var s1=start.south(); var s2=s1.above(); var end=s2.east();
        var s=LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST);
        var j=JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE,EAST);
        l.setBlockAndUpdate(bed,s); l.setBlockAndUpdate(die,j);
        l.setBlockAndUpdate(start,AssemblyGantryBlock.fit(l,start));
        for (var b:List.of(s1,s2)) l.setBlockAndUpdate(b,KITTING_RAIL.get().defaultBlockState());
        l.setBlockAndUpdate(end,ASSEMBLY_OUTFEED.get().defaultBlockState());
        l.setBlockAndUpdate(end.below(),WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,UP));
        // A second overhead branch gives the productive shipper a real sibling
        // without making its finished-goods bin available as a source of blanks.
        var another=start.west(); l.setBlockAndUpdate(another,STOCK_GRIP.get().defaultBlockState());
        MachinePorts.resolve(l,bed,s).with(FEED,WEST).with(PRODUCT,EAST).with(POWER,DOWN).write(l,bed,s);
        MachinePorts.resolve(l,die,j).with(FEED,WEST).with(PRODUCT,EAST).with(POWER,DOWN).write(l,die,j);
        var boiler=die.below().east();
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(die.below(),PowerCableBlock.connections(l,die.below(),POWER_CABLE.get().defaultBlockState(),Set.of()));
        var jig=(JigTableEntity)l.getBlockEntity(die);
        var endBE=(AssemblyOutfeedEntity)l.getBlockEntity(end);

        var shaft=SHAFT_ITEM.get();
        jig.setSample(l,new ItemStack(shaft));
        var sheet=JigPattern.find(l,shaft,null);
        for(int i=0;i<9;i++) if (!sheet.empty(i)) jig.setItem(i,new ItemStack(sheet.choices(i).getFirst()));
        int[] stage={0}, wait={0}; long[] outage={0};
        // The physically nearer bay is a catch-all. Pinning a sample on a
        // specific upper shelf gives the distant, climbing branch priority.
        var spare=s1.west();
        l.setBlockAndUpdate(spare,ASSEMBLY_OUTFEED.get().defaultBlockState());
        l.setBlockAndUpdate(spare.below(),WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,UP));
        var spareCrate=(Container)l.getBlockEntity(spare.below());
        l.setBlockAndUpdate(end.below(),PALLET_RACK.get().defaultBlockState());
        var marked=(PalletRackEntity)l.getBlockEntity(end.below());
        marked.label(l,shaft);
        t.assertTrue(AssemblyOutfeedEntity.find(l,jig,new ItemStack(shaft)).head()==endBE,
                "Prefer the marked rack over a closer general store");
        t.assertTrue(AssemblyOutfeedEntity.find(l,jig,new ItemStack(Items.COPPER_INGOT)).head().getBlockPos().equals(spare),
                "A different product can use the other branch");
        // Two shafts belong to the customer before signing; the test jig
        // still has raw ingredients for exactly one fresh four-piece stroke.
        marked.setItem(0,new ItemStack(shaft,2)); marked.setChanged();
        var paper=KitDocketItem.issue(new KitDocketItem.Bill(List.of(new KitOrder(shaft,6))));
        jig.setSample(l,paper);
        t.assertTrue(jig.dialGoal()==6 && jig.dialFilled()==2,"Sign for four missing shafts, not six new ones");
        var jigTag=jig.saveWithoutMetadata(l.registryAccess());
        jig.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),jigTag));
        l.setBlockAndUpdate(die.east(),WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,UP));
        t.succeedWhen(()->{
            long now=l.getGameTime();int got=marked.countItem(shaft);
            var track=((LocatorTableEntity)l.getBlockEntity(bed)).track(l,l.getBlockState(start));
            if (stage[0]==0 && !endBE.stowed()) {
                t.assertTrue(track!=null && !track.paths().containsKey(end.below()) && track.outlets().containsKey(end),"Not raw stock");
                t.assertTrue(endBE.waypoint(0).equals(start)&&endBE.waypoint(1).equals(s1)
                     &&endBE.waypoint(2).equals(s2)&&endBE.waypoint(3).equals(end),"Rail bends and climbs as built");
                t.assertTrue(endBE.fetching() && endBE.steps()==3 && l.getBlockState(end).getValue(AssemblyOutfeedBlock.AWAY),
                      "The head sends its own parked car; parts wait at the origin");
                t.assertTrue(AssemblyOutfeedEntity.find(l,jig,new ItemStack(Items.COPPER_INGOT))==null,
                      "Do not launch another car into the same pickup throat");
                t.assertTrue(((Container)l.getBlockEntity(die.east())).isEmpty(),"A new local box cannot redirect signed freight");
                l.removeBlock(die.east(),false);
                jig.setSample(l,paper);
                t.assertTrue(jig.dialGoal()==6 && jig.dialFilled()==6,
                        "Second order includes 2 stored shafts and 4 genuinely committed to the car");
                var old=marked.removeItem(0,2);
                t.assertTrue(old.is(shaft) && old.getCount()==2,"Remove only the customer's original two shafts");
                l.removeBlock(s2,false);
                stage[0]=1;outage[0]=now;
            }
            if(stage[0]==1 && now-outage[0]>=27) {
                t.assertTrue(!endBE.stowed() && !endBE.rolling() && got==0,"Retained cargo on broken rail");
                marked.label(l,Items.AIR);
                for(int i=0;i<marked.getContainerSize();i++)marked.setItem(i,new ItemStack(Items.COBBLESTONE,64));
                marked.label(l,shaft);
                l.setBlockAndUpdate(s2,KITTING_RAIL.get().defaultBlockState());
                // A powered intermediate rail is a stop with no extra GUI or
                // energy bill. Energize the riser before the car can enter it.
                l.setBlockAndUpdate(s2.north(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                outage[0]=now; stage[0]=2;
            }
            if(stage[0]==2 && now-outage[0]>=35) {
                t.assertTrue(endBE.fetching() && endBE.steps()==3 && !endBE.rolling() && got==0,"Redstone holds the empty car at the drop head");
                l.removeBlock(s2.north(),false);stage[0]=3;
            }
            if(stage[0]==3 && !endBE.fetching() && endBE.steps()<=1) {
                t.assertTrue(AssemblyOutfeedEntity.find(l,jig,new ItemStack(Items.COPPER_INGOT))==null,
                      "Shared turnout stays reserved while the loaded car passes");
            }
            if(stage[0]==3 && endBE.steps()==endBE.length()&&!endBE.rolling() && ++wait[0]>=8) {
                t.assertTrue(!endBE.stowed() && spareCrate.isEmpty(),"Full destination holds the parcel");
                t.assertTrue(!endBE.fetching() && AssemblyOutfeedEntity.find(l,jig,new ItemStack(Items.COPPER_INGOT))!=null,
                      "An upper warehouse jam beyond the switch does not block another line");
                // No second cargo when the same dispatch survives save/load.
                var saved=endBE.saveWithoutMetadata(l.registryAccess());
                var io=net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),saved);
                endBE.loadWithComponents(io);endBE.onLoad();
                marked.removeItemNoUpdate(0);marked.setChanged();stage[0]=4;
            }
            t.assertTrue(stage[0]==4 && got==4 && spareCrate.isEmpty() && endBE.stowed() && !l.getBlockState(end).getValue(AssemblyOutfeedBlock.AWAY),"Await four real shafts in the upstairs crate; stage="+stage[0]);
            t.assertTrue(jig.isEmpty() && EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler))==28000-JigTableEntity.WORK_J,
                    "Two iron plus copper; one manufacturing stroke and no extra bill");
            jig.setSample(l,paper,true);
            t.assertTrue(jig.dialGoal()==6 && jig.dialFilled()==0,"An extra shipment never spends existing stock");
        });
    }
}
