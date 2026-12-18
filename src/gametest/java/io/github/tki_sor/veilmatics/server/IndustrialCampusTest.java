package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.*;

@EventBusSubscriber(modid="veilmatics")
public final class IndustrialCampusTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","run_connected_three_districts");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,IndustrialCampusTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),9500,0,true)));}
    private static void run(GameTestHelper h){
        var l=h.getLevel();l.getChunk(0,0);var p=new BlockPos(0,Math.max(l.getMinY()+8,l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0))+3,0);var pins=new ArrayList<ChunkPos>();
        for(int x=-3;x<=2;x++)for(int z=-2;z<=2;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var site=new IndustrialCampus.Districts[1];boolean[] done=new boolean[5];int[] elapsed={0};
        h.startSequence().thenWaitUntil(()->{for(int x=-2;x<=1;x++)for(int z=-1;z<=1;z++)
             h.assertTrue(PowerCableBlock.activePosition(l,new BlockPos((x<<4)+8,p.getY(),(z<<4)+8)),"all three real factory districts must tick before they receive commissioning fuel");})
         .thenExecute(()->{site[0]=IndustrialCampus.build(l,p);
             l.clockManager().setTotalTicks(l.dimensionType().defaultClock().orElseThrow(),16000);
             site[0].start();
             System.out.println("INDUSTRIAL_CAMPUS_STOCKED: one real chest cart carries 16 unprocessed raw iron; no iron or steel plate, copper strip, or wafer inserted between the departments.");
         });
        h.onEachTick(()->{
            var w=site[0];if(w==null||done[4])return;var b=w.metal();var c=w.fine();
            if(++elapsed[0]%600==0){
                var pit=OreReceivingYardTest.bin(l,w.ore().pit());var sand=OreReceivingYardTest.bin(l,w.ore().sand());
                var metalInput=CopperStripLineTest.bin(l,b.metals().source());
                System.out.println("CAMPUS_METER t="+elapsed[0]+" rawPit="+pit.countItem(Items.RAW_IRON)+" sand="+sand.countItem(Items.SAND)
                    +" ingotAtMill="+metalInput.countItem(Items.IRON_INGOT)+" copperAtMill="+metalInput.countItem(Items.COPPER_INGOT)
                    +" flywheelPlates="+b.flywheel().plates()+" gears="+b.gears().countItem(STEEL_GEAR.get())
                    +" shellsSteel="+c.steel().countItem(STEEL_PLATE.get())+" circuits="+c.boards().countItem(CONTROL_CIRCUIT.get())
                    +" coils="+CopperStripLineTest.bin(l,b.metals().coils()).countItem(MOTOR_COIL.get())+" finalWires="+c.wires(l)
                    +" "+c.terminalReading(l));
            }
            if(!done[0]&&c.light().reserve()>=16){done[0]=true;l.clockManager().setTotalTicks(l.dimensionType().defaultClock().orElseThrow(),6000);}
            if(c.wires(l)==4 && c.tray().countItem(MOON_CELL.get())==1
                    && b.flywheel().plates()==8&&b.gears().countItem(STEEL_GEAR.get())==8
                    &&CopperStripLineTest.bin(l,b.metals().coils()).countItem(MOTOR_COIL.get())==4){
                done[4]=true;h.assertTrue(c.charged(l)==1,"one of the two finished lunar cells powered the final wire mill");
                h.assertTrue(c.hall().water()==0&&c.grains().countItem(Items.COPPER_NUGGET)==2,"two actual wet batches");
                h.assertTrue(OreReceivingYardTest.bin(l,w.ore().sand()).countItem(Items.SAND)==16,"the ore yard retained its separate tailings");
                var index=(IndexCarrier)l.getBlockEntity(c.index());
                h.assertTrue(index!=null&&index.job()==io.github.tki_sor.veilmatics.simulation.IndexCarousel.CELLS,"the real shell assembly fixture still owns the batch");
                int heldStock=0;
                for(int i=0;i<4;i++){
                    int n=index.nest(i);
                    if(n==io.github.tki_sor.veilmatics.simulation.IndexCarousel.PLATES)heldStock+=2;
                    else h.assertTrue(n==io.github.tki_sor.veilmatics.simulation.IndexCarousel.EMPTY||n==io.github.tki_sor.veilmatics.simulation.IndexCarousel.EJECTED,"no second wafer, shell or finished lot credited as loose steel");
                }
                int readySteel=c.steel().countItem(STEEL_PLATE.get());
                h.assertTrue(readySteel+heldStock==2,"four steel reached assembly, two used, two at the stock box/bare-pallet boundary");
                System.out.println("CAMPUS_STEEL_LEDGER spareSteelInBin="+readySteel+" spareSteelInActualUninsertedPallet="+heldStock);
                System.out.println("CAMPUS_SHARED_PASS: one cart, 16 sand, 16 real ingots split 8/8. 8 flywheel plates, 8 gears from four produced steel, 2 steel paid for shells and 2 excess accounted separately as stock/in-process, 4 wound coils, 2 circuits, two actual charged cells, 4 payoff wires. B meter J="+b.generator().wheel().deliveredJ());
                for(var q:pins)l.setChunkForced(q.x(),q.z(),false);h.succeed();
            }
        });
    }
}
