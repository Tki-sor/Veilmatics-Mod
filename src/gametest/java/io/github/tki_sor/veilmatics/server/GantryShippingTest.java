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
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION, r -> r.register(ID, GantryShippingTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        var key=ResourceKey.create(Registries.TEST_FUNCTION,ID);
        e.registerTest(ID,new FunctionGameTestInstance(key,new TestData<>(e.registerEnvironment(ID),
                Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),430,0,true)));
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
        var bin=(Container)l.getBlockEntity(end.below());
        var shaft=SHAFT_ITEM.get();
        jig.setSample(l,new ItemStack(shaft));
        var sheet=JigPattern.find(l,shaft,null);
        for(int i=0;i<9;i++) if (!sheet.empty(i)) jig.setItem(i,new ItemStack(sheet.choices(i).getFirst()));
        int[] stage={0}, wait={0}; long[] outage={0};
        t.succeedWhen(()->{
            long now=l.getGameTime();int got=bin.countItem(shaft);
            var track=((LocatorTableEntity)l.getBlockEntity(bed)).track(l,l.getBlockState(start));
            if (stage[0]==0 && !endBE.stowed()) {
                t.assertTrue(track!=null && !track.paths().containsKey(end.below()) && track.outlets().containsKey(end),"Not raw stock");
                t.assertTrue(endBE.waypoint(0).equals(start)&&endBE.waypoint(1).equals(s1)
                     &&endBE.waypoint(2).equals(s2)&&endBE.waypoint(3).equals(end),"Rail bends and climbs as built");
                l.removeBlock(s2,false);
                stage[0]=1;outage[0]=now;
            }
            if(stage[0]==1 && now-outage[0]>=27) {
                t.assertTrue(!endBE.stowed() && !endBE.rolling() && got==0,"Retained cargo on broken rail");
                for(int i=0;i<bin.getContainerSize();i++)bin.setItem(i,new ItemStack(Items.COBBLESTONE,64));
                l.setBlockAndUpdate(s2,KITTING_RAIL.get().defaultBlockState());
                stage[0]=2;
            }
            if(stage[0]==2 && endBE.steps()==endBE.length()&&!endBE.rolling() && ++wait[0]>=8) {
                t.assertTrue(!endBE.stowed() && got==0,"Full destination holds the parcel");
                // No second cargo when the same dispatch survives save/load.
                var saved=endBE.saveWithoutMetadata(l.registryAccess());
                var io=net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),saved);
                endBE.loadWithComponents(io);endBE.onLoad();
                bin.removeItemNoUpdate(0);bin.setChanged();stage[0]=3;
            }
            t.assertTrue(stage[0]==3 && got==4 && endBE.stowed(),"Await four real shafts in the upstairs crate; stage="+stage[0]);
            t.assertTrue(jig.isEmpty() && EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler))==28000-JigTableEntity.WORK_J,
                    "Two iron plus copper; one manufacturing stroke and no extra bill");
        });
    }
}
