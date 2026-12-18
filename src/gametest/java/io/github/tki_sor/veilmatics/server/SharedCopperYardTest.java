package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Visible inter-district stock trunk: iron billets take a second pass; each actual copper
/// strip is allocated to one destination, never to both. No industrial intermediate is injected.
@EventBusSubscriber(modid="veilmatics")
public final class SharedCopperYardTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","rolled_copper_to_winding_and_dry_press");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SharedCopperYardTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1250,0,true)));}
    public record District(CopperStripLineTest.Yard rolling,BlockPos wet,BlockPos wetPower,BlockPos dryPower,BlockPos boards){}
    static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static Container bin(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    private static BlockPos battery(ServerLevel l,BlockPos terminal,Direction d){
        put(l,terminal.relative(d),POWER_CABLE.get());var a=terminal.relative(d,2);
        var s=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,d.getOpposite());
        l.setBlockAndUpdate(a,s);if(!EnergyBuffer.storeJ(l,a,s,12000))throw new IllegalStateException("missing supply");return a;
    }
    public static District build(ServerLevel l,BlockPos p){
        return link(l,CopperStripLineTest.buildSplit(l,p));
    }
    public static District link(ServerLevel l,CopperStripLineTest.Yard y){
        return link(l,y,0);
    }
    public static District link(ServerLevel l,CopperStripLineTest.Yard y,int extraBelt){
        if(extraBelt<0 || extraBelt>24)throw new IllegalArgumentException("unsupported crossing length");
        var p=y.stand().below();
        var e=p.offset(10+extraBelt,0,1);var mode=EtchSideCell.Stage.SIDE_PRESS;
        EtchSideCell.parts(mode).forEach((off,s)->l.setBlockAndUpdate(e.offset(off),s));
        var wet=e.offset(EtchSideCell.second(mode));var bed=e.offset(EtchSideCell.platen(mode));var boards=bed.west(2);
        bin(l,e.west(2));bin(l,e.east(2));bin(l,e.below(2));bin(l,boards);
        put(l,e.offset(EtchSideCell.FIRST).east().below(),Blocks.REDSTONE_BLOCK);
        var wetPower=battery(l,wet.east(),EAST);var dryPower=battery(l,bed.south(),SOUTH);
        connect(l,y,e.west(2));
        if(!VoxelPlant.refresh(l,e).formed())throw new IllegalStateException("integration crossing blocks the wet hoist");
        return new District(y,e,wetPower,dryPower,boards);
    }
    /// Lay the exposed B/C strip trunk into an EXISTING hall. Call this on the
    /// shared map instead of link(), which would install another etching shop.
    public static void connect(ServerLevel l,CopperStripLineTest.Yard y,PrecisionFactoryYard sharedHall){
        connect(l,y,sharedHall.origin().west(2));
    }
    private static void connect(ServerLevel l,CopperStripLineTest.Yard y,BlockPos receiver){
        var fork=y.stand().below().south().east();
        if(receiver.getY()!=fork.getY()||receiver.getZ()!=fork.getZ()||receiver.getX()<=fork.getX()+1
            || receiver.getX()-fork.getX()>96 || !(l.getBlockEntity(receiver) instanceof Container))
            throw new IllegalArgumentException("align the existing west stock barrel with the east copper takeoff");
        var east=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        for(BlockPos at=fork.east();at.getX()<receiver.getX();at=at.east())
            if(!l.isEmptyBlock(at)&&l.getBlockState(at)!=east)throw new IllegalStateException("existing structure in copper trunk at "+at);
        for(BlockPos at=fork.east();at.getX()<receiver.getX();at=at.east()){
            if(l.isEmptyBlock(at.below()))put(l,at.below(),SERVICE_DECK.get());
            if(l.isEmptyBlock(at))l.setBlockAndUpdate(at,east);
        }
    }
    public static void start(ServerLevel l,District site){
        startEtch(l,site);
        var ore=CopperStripLineTest.bin(l,site.rolling().source());
        ore.setItem(0,new ItemStack(Items.IRON_INGOT,2));ore.setItem(1,new ItemStack(Items.COPPER_INGOT,4));
    }
    public static void startEtch(ServerLevel l,District site){
        var e=site.wet();var raw=CopperStripLineTest.bin(l,e.west(2));raw.setItem(0,new ItemStack(Items.AMETHYST_SHARD));
        raw.setItem(1,new ItemStack(Items.COPPER_NUGGET,9));raw.setItem(2,new ItemStack(SILICA_PLATE.get()));
        var h=l.getCapability(Capabilities.Fluid.BLOCK,e.north(),NORTH);
        try(var tx=Transaction.openRoot()){if(h==null||h.insert(0,FluidResource.of(Fluids.WATER),250,tx)!=250)
            throw new IllegalStateException("could not feed the rinse inlet");tx.commit();}

    }
    private static int spend(ServerLevel l,BlockPos p,int initial){return initial-EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(7,5,6));var p=new BlockPos((seed.getX()>>4)*16+2,215,(seed.getZ()>>4)*16+4);
        var d=build(l,p);var e=d.wet();var y=d.rolling();start(l,d);
        t.startSequence().thenWaitUntil(()->{
            t.assertValueEqual(CopperStripLineTest.bin(l,y.sheets()).countItem(IRON_PLATE.get()),2,"two actual fine-rolled plates");
            t.assertValueEqual(CopperStripLineTest.bin(l,y.coils()).countItem(MOTOR_COIL.get()),2,"two strips allocated to winding");
            t.assertValueEqual(CopperStripLineTest.bin(l,d.boards()).countItem(CONTROL_CIRCUIT.get()),2,"other two strips arrived at the dry press");})
        // A finished board can leave before the empty clamp completes its paid return.
        .thenWaitUntil(()->t.assertTrue(l.getBlockEntity(e) instanceof EtchingGallery hall
                && !hall.saveWithFullMetadata(l.registryAccess()).contains("wet_gantry_loads"),
                "the real clamp paid its full cycle and parked"))
        .thenExecute(()->{
            t.assertTrue(CopperStripLineTest.bin(l,e.west(2)).isEmpty()&&CopperStripLineTest.bin(l,y.source()).isEmpty()
                    &&CopperStripLineTest.bin(l,y.shared()).isEmpty(),"no abandoned inputs or transfer stock");
            t.assertValueEqual(CopperStripLineTest.bin(l,e.below(2)).countItem(Items.COPPER_NUGGET),1,"wet byproduct");
            // Three horizontal rails to the bath, one to the discharge dock.
            // Both paths are travelled twice; stock, bath and dock each require down/up.
            int wetMotion=6*EtchGantryPlan.CARRIAGE_VERTICAL_J+2*(3+1)*EtchGantryPlan.CARRIAGE_SPAN_J;
            int wetEtching=io.github.tki_sor.veilmatics.simulation.Electrical.ELECTROLYSIS_J;
            t.assertValueEqual(spend(l,y.roughPower(),32000),6000,"four copper and two iron rough strokes");
            t.assertValueEqual(spend(l,y.finishPower(),32000),2000,"two fine plate strokes");
            t.assertValueEqual(spend(l,y.wirePower(),32000),2000,"two strip-and-coil strokes");
            t.assertValueEqual(spend(l,d.wetPower(),12000),wetEtching+wetMotion,"one wet batch and its fully parked clamp");
            t.assertValueEqual(spend(l,d.dryPower(),12000),4000,"two paid dry boards");
            System.out.println("COPPER_B_C_DISTRICT_PASS: four rolled strips split 2:2 -> 2 coils and 2 boards; two additional iron -> 2 fine plates; 250mB and "+(14000+wetEtching+wetMotion)+" J, of which "+wetMotion+" J paid for actual gantry travel");
        }).thenSucceed();
    }
}
