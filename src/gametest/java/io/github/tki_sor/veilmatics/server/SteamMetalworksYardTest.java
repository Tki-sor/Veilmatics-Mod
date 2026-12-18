package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One live boiler feeds the axial train, then one physical cable tree feeds the metal shop.
/// No charged test accumulators are installed on the rolling or drawing line.
@EventBusSubscriber(modid="veilmatics")
public final class SteamMetalworksYardTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","steam_metalworks_yard");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteamMetalworksYardTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    record Yard(Works generator,CopperStripLineTest.Yard metals,SharedCopperYardTest.District wetBranch,Container steelBuffer,Container gears,TurbineMotorPressLine.Line flywheel){}
    static Yard build(ServerLevel l,BlockPos root,Check check){return build(l,root,check,null);}
    static Yard build(ServerLevel l,BlockPos root,Check check,PrecisionFactoryYard c){
        var w=SteamTrainProductionTest.build(l,root,SteamTrainDrawings.Arrangement.FLOOR,check);
        // The drawing helper briefly installs its old isolated electrolysis load.
        // Remove it before the first world tick: this shop uses the real terminal for a bus.
        var old=w.cell(); check.test(old.equals(root.west(3)),"floor turbine faces the metal shop");
        for(var q:new BlockPos[]{old.north(),old.south(),old.below(),old.west()}){
            if(l.getBlockEntity(q) instanceof Container bin)bin.clearContent();
            l.removeBlock(q,false);
        }
        l.removeBlock(old,false);l.removeBlock(root.west(2),false);
        var y=CopperStripLineTest.build(l,root.offset(-4,0,-7),false,true);
        SharedCopperYardTest.District campus;
        if(c==null)campus=SharedCopperYardTest.link(l,y,6);
        else {
            SharedCopperYardTest.connect(l,y,c);
            campus=new SharedCopperYardTest.District(y,c.origin(),c.wetPower(),c.dryPower(),((net.minecraft.world.level.block.entity.BlockEntity)c.boards()).getBlockPos());
        }
        // Do not turn a live nozzle or steam pipe into the neighbouring dry branch's battery.
        check.test(l.getBlockState(root.offset(3,0,-1)).is(TRAIN_INLET.get())&&l.getBlockState(root.offset(3,0,-2)).is(STEAM_DUCT.get()),"the wet branch leaves the turbine inlet and steam pipe intact");
        var furnace=y.sheets().above();var bed=furnace.above(2);
        put(l,furnace,ALLOY_FURNACE.get());var fs=l.getBlockState(furnace);
        check.test(MachinePorts.resolve(l,furnace,fs).with(FEED,DOWN).with(PRODUCT,UP)
            .with(FUEL,EAST).with(COOLING,SOUTH).with(POWER,NORTH).write(l,furnace,fs),"fine-rolled sheet enters the steel furnace from its actual barrel below");
        var chip=cargo(l,furnace.east());feed(chip,ARCANE_CHIP.get(),1);
        var steel=cargo(l,furnace.above());var gears=cargo(l,bed.west());
        put(l,bed,GEAR_LATHE.get()); var bs=l.getBlockState(bed);
        check.test(MachinePorts.resolve(l,bed,bs).with(FEED,DOWN).with(PRODUCT,WEST).with(POWER,NORTH).write(l,bed,bs),"hob reads only the induction furnace's actual output box");
        set(l,bed.east(),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,WEST));
        set(l,bed.east(2),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,WEST));
        set(l,bed.east(2).south(),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,NORTH));
        check.test(IndexingHeadBlock.size(IndexingHeadBlock.rack(l,bed))==4,"three mounted heads and the lathe's own arbor");
        // A low service bridge north of the machine hall. The furnace and the hobbing
        // mezzanine tap one riser, the mill the west branch; no accumulator injection.
        wire(l,root.offset(-1,1,0),check);
        for(int z=0;z>=-8;z--)wire(l,root.offset(-2,1,z),check);
        for(int x=0;x>=-4;x--)wire(l,root.offset(x,1,-8),check);
        for(int x=-2;x>=-4;x--)wire(l,root.offset(x,1,-2),check);
        wire(l,bed.north().below(),check);wire(l,bed.north(),check);
        check.test(l.getBlockState(y.draw().west()).is(POWER_CABLE.get())&&l.getBlockState(y.roughPower()).is(POWER_CABLE.get())&&l.getBlockState(y.finishPower()).is(POWER_CABLE.get()),"all rolling, drawing and hobbing lines take the turbine feed");
        check.test(!l.getBlockState(y.wirePower()).is(POWER_ACCUMULATOR.get()),"wire mill has no standalone battery");
        var flywheel=TurbineMotorPressLine.attach(l,root);
        return new Yard(w,y,campus,steel,gears,flywheel);
    }
    static void wire(ServerLevel l,BlockPos p,Check check){
        var s=l.getBlockState(p);check.test(s.isAir()||s.is(POWER_CABLE.get()),"groundworks left the cable tray clear at "+p);
        if(!s.is(POWER_CABLE.get()))put(l,p,POWER_CABLE.get());
    }
    static void fuel(Yard y){
        var w=y.generator();feed(w.coal(),Items.COAL,5);
        for(int i=1;i<5;i++)w.water().setItem(i,new ItemStack(Items.WATER_BUCKET));w.water().setChanged();
    }
    /// Block entities used by the wet process, the shaft and both power branches can
    /// sit in different chunks. Chunk residency alone is not a running factory.
    public static boolean yardTicking(ServerLevel l,BlockPos root){
        for(int x=root.west(12).getX()>>4;x<=root.east(18).getX()>>4;x++)
            for(int z=root.north(10).getZ()>>4;z<=root.south(16).getZ()>>4;z++)
                if(!PowerCableBlock.activePosition(l,new BlockPos(x*16+8,root.getY(),z*16+8)))return false;
        return true;
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var root=t.absolutePos(new BlockPos(8,6,8)).above(9);var pins=new ArrayList<ChunkPos>();
        for(int x=root.west(12).getX()>>4;x<=root.east(18).getX()>>4;x++)for(int z=root.north(10).getZ()>>4;z<=root.south(16).getZ()>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        Yard[] a={null};long[] stops={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(yardTicking(l,root),"plant chunks ready"))
        .thenExecute(()->{var y=build(l,root,t::assertTrue);a[0]=y;fuel(y);SharedCopperYardTest.start(l,y.wetBranch());})
        .thenWaitUntil(()->{var y=a[0];var m=y.metals();
            t.assertTrue(y.gears().countItem(STEEL_GEAR.get())==4,"two naturally produced steel sheets cut into four gears");
            t.assertTrue(CopperStripLineTest.bin(l,m.coils()).countItem(MOTOR_COIL.get())==2,"two copper strips branch into the wire payoff");
            t.assertTrue(CopperStripLineTest.bin(l,y.wetBranch().boards()).countItem(CONTROL_CIRCUIT.get())==2,"the other two copper strips reach chemistry and leave as circuits");
        })
        .thenExecute(()->{var y=a[0];var r=y.generator().wheel();stops[0]=r.strokes();t.assertTrue(r.deliveredJ()==34000,"mill, winding, steel heat and two gear pairs total 34 kJ at one meter");})
        .thenExecuteAfter(42,()->{var y=a[0];var r=y.generator().wheel();t.assertTrue(r.strokes()==stops[0]&&r.deliveredJ()==34000,"idle metal shop admits no extra steam");
            feed(CopperStripLineTest.bin(l,y.metals().source()),Items.IRON_INGOT,1);})
        .thenWaitUntil(()->t.assertTrue(a[0].gears().countItem(STEEL_GEAR.get())==6,"restocking the ore yard with one iron ingot makes a third gear pair"))
        .thenExecute(()->{var y=a[0];var m=y.metals();var w=y.generator();var r=w.wheel();
            t.assertTrue(r.deliveredJ()==48000&&w.coal().countItem(Items.COAL)<5&&w.water().countItem(Items.BUCKET)>0,"one physical turbine paid 48 kJ for rolling, steel, drawing and machining");
            t.assertTrue(y.steelBuffer().isEmpty()&&CopperStripLineTest.bin(l,m.sheets()).isEmpty()&&CopperStripLineTest.bin(l,m.source()).isEmpty()&&CopperStripLineTest.bin(l,m.shared()).isEmpty(),"both grade buffers cleared without a material injection");
            System.out.println("STEAM_METALWORKS_YARD_PASS: 01 -> 04/05/steel/06 plus C handoff; iron=3 copper=4 -> plates=3 steel=3 gears=6 coils=2 dry circuits=2; actual J="+r.deliveredJ()+" steam admitted="+r.admittedJ()+" idle strokes=0");
            y.flywheel().load(2);
        }).thenWaitUntil(()->t.assertTrue(a[0].flywheel().plates()==2,"electrical energy reaches both ingots only through the motor and physical crank axle"))
        .thenExecute(()->{var y=a[0];var press=y.flywheel();var wheel=y.generator().wheel();
            t.assertTrue(wheel.deliveredJ()==58000 && press.press().run().actualJ()>0,"one steam meter: 48 kJ to the metal line plus two real 5 kJ starter windings");
            System.out.println("B_COMPLETE_SHARED_GRID_PASS: 01,04,05,06,steel,00 and copper to 02; 2 press sheets + 2 wound coils + 6 gears + 2 circuits; actual_J="+wheel.deliveredJ()+" shaft_J="+press.press().run().actualJ());
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
