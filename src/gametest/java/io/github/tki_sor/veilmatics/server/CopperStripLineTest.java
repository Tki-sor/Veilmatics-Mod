package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Two industries share a single ingot yard. The splitter sends actual ferrous
/// billets to a second pass, but the lateral copper strips go to the wire room.
@EventBusSubscriber(modid="veilmatics")
public class CopperStripLineTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","rough_roll_branches_to_wire_payoff");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CopperStripLineTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),750,0,true)));}
    public record Yard(BlockPos stand,BlockPos second,BlockPos draw,BlockPos source,BlockPos shared,BlockPos sheets,BlockPos coils,
                       BlockPos roughPower,BlockPos finishPower,BlockPos wirePower){}
    private static void box(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());}
    public static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static void battery(ServerLevel l,BlockPos p,Direction d){
        var s=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,d).setValue(PowerAccumulatorBlock.CHARGE,8);
        l.setBlockAndUpdate(p,s);EnergyBuffer.storeJ(l,p,s,32000);
    }
    public static Yard build(ServerLevel l,BlockPos p){
        return build(l,p,true,false);
    }
    public static Yard build(ServerLevel l,BlockPos p,boolean localAccumulators){return build(l,p,localAccumulators,false);}
    public static Yard buildSplit(ServerLevel l,BlockPos p){return build(l,p,true,true);}
    public static Yard build(ServerLevel l,BlockPos p,boolean localAccumulators,boolean shareCopper){
        var branch=p.east();var mid=p.east(2);var fine=p.east(3);var w=branch.south(shareCopper?5:4);
        var stock=p.west();var sheet=fine.east();var shared=w.north(3);var coils=w.south();
        for(var b:new BlockPos[]{stock,sheet,shared,coils})box(l,b);
        var east=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        for(var b:new BlockPos[]{p,mid,fine})l.setBlockAndUpdate(b,east);
        l.setBlockAndUpdate(branch,SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        ((TransportBlockEntity)l.getBlockEntity(branch)).setFilter(new ItemStack(IRON_BLANK.get()));
        l.setBlockAndUpdate(branch.north(),Blocks.STONE.defaultBlockState());
        if(shareCopper){
            // Keep the first filter: billets still go straight to their finish stand.
            // Pin a second two-way distributor so a stalled branch cannot silently steal its allotment.
            var turn=branch.south();
            l.setBlockAndUpdate(turn,SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
            if(!((TransportBlockEntity)l.getBlockEntity(turn)).indexOutlets(l,SplitIndex.FRONT|SplitIndex.LEFT))
                throw new IllegalStateException("unable to index copper allotments");
        }
        var a=p.above();var b=fine.above();var rs=ROLL_STAND.get().defaultBlockState();
        var rough=RollStandBlock.align(l,a,rs);var finish=RollStandBlock.align(l,b,rs);
        if(rough==null||finish==null)throw new IllegalStateException("The copper yard requires both recessed mill beds");
        l.setBlockAndUpdate(a,rough);l.setBlockAndUpdate(b,finish.setValue(RollStandBlock.FINISH,true));
        var pa=a.north(2);var pb=b.north(2);var pc=w.west(2);if(localAccumulators){battery(l,pa,SOUTH);battery(l,pb,SOUTH);battery(l,pc,EAST);}
        var mill=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(w,mill);
        MachinePorts.resolve(l,w,mill).with(FEED,EAST).with(PRODUCT,SOUTH).with(POWER,WEST).write(l,w,mill);
        l.setBlockAndUpdate(w.west(),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(w.north(),WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING,SOUTH));
        l.setBlockAndUpdate(w.north(2),STRIP_PAYOFF.get().defaultBlockState().setValue(StripPayoffBlock.FACING,SOUTH));
        return new Yard(a,b,w,stock,shared,sheet,coils,pa,pb,pc);
    }
    public static void load(ServerLevel l,Yard y){
        var bin=bin(l,y.source);bin.setItem(0,new ItemStack(Items.IRON_INGOT,4));bin.setItem(1,new ItemStack(Items.COPPER_INGOT,4));
    }
    private static int used(ServerLevel l,BlockPos p){return 32000-EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var y=build(l,t.absolutePos(new BlockPos(4,3,4)));load(l,y);
        t.startSequence().thenWaitUntil(()->{t.assertValueEqual(bin(l,y.sheets).countItem(IRON_PLATE.get()),4,"four iron billets move down the fine line");
            t.assertValueEqual(bin(l,y.coils).countItem(MOTOR_COIL.get()),4,"four real copper strips divert into the payoff");})
            .thenExecute(()->{t.assertTrue(bin(l,y.source).isEmpty()&&bin(l,y.shared).isEmpty(),"both source and handover barrels have cleared");
                t.assertValueEqual(used(l,y.roughPower),8000,"one rough pass for each of eight ingots");
                t.assertValueEqual(used(l,y.finishPower),4000,"fine roll charged only the four iron billets");
                t.assertValueEqual(used(l,y.wirePower),4000,"actual drawing and winding of four incoming copper strips");
                System.out.println("ROUGH_ROLL_SPLIT_PAYOFF_PASS: four iron + four copper -> 4 plate + 4 coil; 8/4/4 kJ, physical belt fork and common stock");}).thenSucceed();
    }
}
