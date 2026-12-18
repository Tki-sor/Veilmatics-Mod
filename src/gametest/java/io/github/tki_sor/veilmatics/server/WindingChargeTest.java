package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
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

@EventBusSubscriber(modid="veilmatics")
public final class WindingChargeTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","wire_train_winding_charge");
    private static final Identifier BANK=Identifier.fromNamespaceAndPath("veilmatics","wire_train_four_strips");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{
        r.register(ID,WindingChargeTest::run);r.register(BANK,WindingChargeTest::fourStrips);
    });}
    @SubscribeEvent public static void test(RegisterGameTestsEvent e){
        for(var id:new Identifier[]{ID,BANK})
            e.registerTest(id,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,id),
                new TestData<>(e.registerEnvironment(id),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),300,0,true)));
    }
    private static Container box(ServerLevel l, BlockPos p) { return (Container)l.getBlockEntity(p); }
    private static int energy(ServerLevel l, BlockPos p) { return EnergyBuffer.storedJ(l,p,l.getBlockState(p)); }
    private static void run(GameTestHelper t) {
        var l = t.getLevel();
        var p = t.absolutePos(new BlockPos(5,3,5));
        var base = WIRE_MILL.get().defaultBlockState();
        l.setBlockAndUpdate(p,base);
        t.assertTrue(MachinePorts.resolve(l,p,base).with(FEED,SOUTH).with(PRODUCT,NORTH)
                .with(POWER,WEST).write(l,p,base),"real mill ports");
        var generator = p.west();
        var gs = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE,7);
        l.setBlockAndUpdate(generator,gs);
        t.assertTrue(MachinePorts.resolve(l,generator,gs).with(POWER_OUT,EAST).write(l,generator,gs),"independent power");
        var head=p.east();
        l.setBlockAndUpdate(head,WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING,WEST));
        l.setBlockAndUpdate(p.south(),Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(p.north(),Blocks.BARREL.defaultBlockState());
        var in=box(l,p.south());var out=box(l,p.north());var h=(WindingCharge)l.getBlockEntity(head);
        in.setItem(0,new ItemStack(COPPER_WIRE.get(),3));
        t.startSequence().thenWaitUntil(()->t.assertTrue(h.loaded(),"mandrel should acquire two real wires"))
          .thenExecute(()->{
              t.assertValueEqual(energy(l,generator),27750,"first winding pass costs half a batch");
              t.assertTrue(in.countItem(COPPER_WIRE.get())==1 && out.isEmpty(),"unpaired wire stays at the source");
              var copy=(WindingCharge)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(head,l.getBlockState(head),
                      h.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
              t.assertTrue(copy!=null && copy.loaded() && copy.changedAt()==h.changedAt(),"half-wound order survives serialization");
              l.setBlockAndUpdate(p.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
          }).thenExecuteAfter(21,()->{
              t.assertTrue(h.loaded() && out.isEmpty() && energy(l,generator)==27750,"arbor holds half coil, no idle charge");
              l.setBlockAndUpdate(p.below(),Blocks.AIR.defaultBlockState());
          }).thenWaitUntil(()->t.assertValueEqual(out.countItem(MOTOR_COIL.get()),1,"only actual closed order may eject"))
          .thenExecuteAfter(17,()->{
              t.assertTrue(!h.loaded() && in.countItem(COPPER_WIRE.get())==1 && energy(l,generator)==27500,"no duplication and no second invoice");
              System.out.println("WIRE_WINDING_WIP_PASS: 3 wires -> 1 coil + 1 wire; half coil held/serialized, 250 + 250 J");
          }).thenSucceed();
    }

    record Bank(BlockPos bench, Container outlet, ProcessBuffer unit) {}
    /// Each bench has independent power and receiver. The last bench keeps
    /// both heads physically fitted, but its upper payoff has no material.
    static Bank layBank(GameTestHelper t,BlockPos p,int horizontal,int upper,boolean secondHead){
        var l=t.getLevel();var base=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(p,base);
        t.assertTrue(MachinePorts.resolve(l,p,base).with(FEED,SOUTH).with(PRODUCT,NORTH).with(POWER,WEST).write(l,p,base),"mill ports");
        var g=p.west();var gs=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE,7);
        l.setBlockAndUpdate(g,gs);t.assertTrue(MachinePorts.resolve(l,g,gs).with(POWER_OUT,EAST).write(l,g,gs),"independent power");
        for(var side:secondHead?new net.minecraft.core.Direction[]{EAST,UP}:new net.minecraft.core.Direction[]{EAST}){
            var toward=side.getOpposite();l.setBlockAndUpdate(p.relative(side),WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING,toward));
            l.setBlockAndUpdate(p.relative(side,2),STRIP_PAYOFF.get().defaultBlockState().setValue(StripPayoffBlock.FACING,toward));
            l.setBlockAndUpdate(p.relative(side,3),Blocks.BARREL.defaultBlockState());int count=side==EAST?horizontal:upper;
            if(count>0)box(l,p.relative(side,3)).setItem(0,new ItemStack(COPPER_STRIP.get(),count));
        }
        l.setBlockAndUpdate(p.north(),Blocks.BARREL.defaultBlockState());
        return new Bank(p,box(l,p.north()),ProcessBuffer.get(l,p,true));
    }
    private static void fourStrips(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,3,3));
        var banks=new Bank[]{layBank(t,p,4,0,false),layBank(t,p.south(5),2,2,true),layBank(t,p.south(10),4,0,true)};
        long[] completed={-1,-1,-1};long start=l.getGameTime();
        t.onEachTick(()->{for(int i=0;i<banks.length;i++)if(completed[i]<0&&banks[i].outlet.countItem(MOTOR_COIL.get())==4)
            completed[i]=l.getGameTime()-start;});
        t.startSequence().thenWaitUntil(()->t.assertTrue(completed[0]>=0&&completed[1]>=0&&completed[2]>=0,"all three physical installations discharge"))
            .thenExecuteAfter(15,()->{
                for(var b:banks){
                    t.assertValueEqual(b.outlet.countItem(MOTOR_COIL.get()),4,"four strips make exactly four complete coils");
                    t.assertTrue(b.unit.staged(FEED,COPPER_WIRE.get())==0 && b.outlet.countItem(COPPER_WIRE.get())==0,"no accidental wire by-product");
                    t.assertTrue(energy(l,b.bench.west())==24000,"drawing and winding billed once each per strip");
                }
                t.assertTrue(completed[1]<completed[0]&&completed[1]<completed[2],"two supplied heads finish before either single-source configuration");
                System.out.println("WIRE_PAYOFF_BANKS_PASS: each 4 strips -> 4 coils, 0 extra wires, 4000 J. Single / dual / dual starved: "
                        +completed[0]+" / "+completed[1]+" / "+completed[2]+" ticks");
            }).thenSucceed();
    }
}
