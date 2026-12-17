package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class SluicePocketTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bent_recovery_sluice");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SluicePocketTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),480,0,true)));
    }
    private static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static void tray(ServerLevel l,BlockPos pos,Direction face){l.setBlockAndUpdate(pos,RECOVERY_SLUICE.get().defaultBlockState().setValue(RecoverySluiceBlock.FACING,face));}
    private static void water(GameTestHelper t,BlockPos p,int mb){
        var cap=t.getLevel().getCapability(Capabilities.Fluid.BLOCK,p,DOWN);
        t.assertTrue(cap!=null,"a real water inlet");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(cap.insert(0,FluidResource.of(Fluids.WATER),mb,tx),mb,"water accepted through configured face");
            tx.commit();
        }
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,2,3));var a=p.east();var b=a.south();
        l.setBlockAndUpdate(p,RIFFLE_TABLE.get().defaultBlockState());
        l.setBlockAndUpdate(p.west(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        for(var pos:new BlockPos[]{p.above(),p.north(),p.south(),a.below()}) l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(b.below(),Blocks.HOPPER.defaultBlockState());
        tray(l,a,WEST);tray(l,b,NORTH);
        // Unpowered stills retain their collected volume. A side arm on a terminal mat cannot collect.
        var hg=p.below();var tg=b.south();var side=b.east();
        for(var g:new BlockPos[]{hg,tg,side}) l.setBlockAndUpdate(g,WashGalleryBlock.connections(l,g,WASH_GALLERY.get().defaultBlockState()));
        var headStill=hg.west();var tailStill=tg.south();var wrongStill=side.east();
        for(var g:new BlockPos[]{headStill,tailStill,wrongStill}) l.setBlockAndUpdate(g,REFLUX_STILL.get().defaultBlockState());
        t.assertTrue(l.getBlockState(tg).getValue(WashGalleryBlock.NORTH) && !l.getBlockState(side).getValue(WashGalleryBlock.WEST),
                "Only the terminal lip connects the return arm; screenshot and transfer use the same face");
        var s=l.getBlockState(p);var ports=MachinePorts.resolve(l,p,s).with(FEED,UP).with(PRODUCT,NORTH).with(BYPRODUCT,SOUTH).with(POWER,WEST).with(WATER,DOWN);
        t.assertTrue(ports.holds(l,p,s)||ports.write(l,p,s),"reconfigure station ends");
        t.assertValueEqual(l.getBlockState(a).getValue(RecoverySluiceBlock.OUTLET),RecoverySluiceBlock.Outlet.RIGHT,"turn in the actual direction of flow");
        t.assertValueEqual(RIFFLE_TABLE.get().tooling(l,p),2,"two real mats");
        var fitting = new FactoryModules();
        var liveTurn = l.getBlockState(a).setValue(RecoverySluiceBlock.ACTIVE,true);
        var preview = fitting.shell(liveTurn);
        t.assertFalse(preview.getValue(RecoverySluiceBlock.ACTIVE),"a blueprint never inherits running water");
        t.assertValueEqual(preview.getValue(RecoverySluiceBlock.OUTLET),RecoverySluiceBlock.Outlet.RIGHT,"the cold plan must still show the real curve");
        var front = fitting.shell(l.getBlockState(p));
        var end = fitting.shell(l.getBlockState(b));
        var drawing = new ModuleDrawing(new io.github.tki_sor.veilmatics.simulation.ModuleSpan(1,0,1),java.util.List.of(
                new ModuleDrawing.Part(BlockPos.ZERO,fitting,front,ModuleRule.Note.EMPTY,null,0,0),
                new ModuleDrawing.Part(new BlockPos(1,0,0),fitting,preview,ModuleRule.Note.EMPTY,null,0,0),
                new ModuleDrawing.Part(new BlockPos(1,0,1),fitting,end,ModuleRule.Note.EMPTY,null,0,0)));
        var flipped = ModuleReflect.of(drawing,p);
        var mirrored = flipped.parts.get(1).shape();
        t.assertValueEqual(mirrored.getValue(RecoverySluiceBlock.FACING),EAST,"input from its mirrored neighbor");
        t.assertValueEqual(mirrored.getValue(RecoverySluiceBlock.OUTLET),RecoverySluiceBlock.Outlet.LEFT,"YZ reflection swaps handed fitting");
        var rotated = fitting.rotate(mirrored,net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        t.assertValueEqual(rotated.getValue(RecoverySluiceBlock.OUTLET),RecoverySluiceBlock.Outlet.LEFT,"rotating a drawing must not swap handedness");
        t.assertValueEqual(ModuleReflect.of(flipped,p).parts,drawing.parts,"reflecting twice restores the same catch train");

        var pockets=bin(l,b.below());
        for(int i=0;i<pockets.getContainerSize();i++) pockets.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        int start=EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west()));
        bin(l,p.above()).setItem(0,new ItemStack(CRUSHED_COPPER.get(),1));
        water(t,p,499);
        t.startSequence().thenExecuteAfter(35,()->{
            t.assertValueEqual(ProcessBuffer.water(l,p),499,"one missing millibucket prevents the wash");
            t.assertValueEqual(bin(l,p.above()).countItem(CRUSHED_COPPER.get()),1,"no dry ore consumption");
            water(t,p,1);
        }).thenExecuteAfter(35,()->{
            t.assertValueEqual(start,EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),"full last pocket blocks entire wash before drawing power");
            t.assertValueEqual(ProcessBuffer.water(l,p),500,"jam does not drain water");
            t.assertValueEqual(bin(l,a.below()).countItem(Items.IRON_NUGGET),0,"first pocket does not pay early");
            for (var g:new BlockPos[]{headStill,tailStill,wrongStill})
                t.assertValueEqual(((RefluxDrive)l.getBlockEntity(g)).pendingMb(),0,"No unearned rinse recovery from a jammed batch");
            pockets.clearContent();
        }).thenWaitUntil(()->t.assertTrue(pockets.countItem(Items.IRON_NUGGET)==1,"end hopper takes its actual recovered metal"))
        .thenExecute(()->{
            t.assertValueEqual(bin(l,a.below()).countItem(Items.IRON_NUGGET),1,"elbow barrel also receives one");
            for(var v:new Object[][]{{Items.COPPER_NUGGET,11},{Items.IRON_NUGGET,3}}){
                var item=(net.minecraft.world.item.Item)v[0];
                t.assertValueEqual(bin(l,p.north()).countItem(item)+bin(l,p.south()).countItem(item),(int)v[1],"head still publishes original cuts");
            }
            t.assertValueEqual(ProcessBuffer.water(l,p),0,"250 mB wash + two 125 mB sluices");
            t.assertValueEqual(start-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),2000,"same actual 2 kJ cycle");
            t.assertValueEqual(((RefluxDrive)l.getBlockEntity(headStill)).pendingMb(),100,"40% of 250 mB base wash");
            t.assertValueEqual(((RefluxDrive)l.getBlockEntity(tailStill)).pendingMb(),100,"40% of the two real 125 mB rinses");
            t.assertValueEqual(((RefluxDrive)l.getBlockEntity(wrongStill)).pendingMb(),0,"No capture at the side wall");
            l.removeBlock(a,false);water(t,p,250);bin(l,p.above()).setItem(0,new ItemStack(Items.RAW_IRON,1));
        }).thenWaitUntil(()->t.assertTrue(bin(l,p.above()).countItem(Items.RAW_IRON)==0,"unextended shake table still washes original raw ore"))
        .thenExecute(()->{
            t.assertValueEqual(pockets.countItem(Items.IRON_NUGGET),1,"detached catcher does not recover from a second batch");
            t.assertValueEqual(ProcessBuffer.water(l,p),0,"no water charge for the detached branch");
            t.assertValueEqual(start-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),4000,"two real cycles");
            t.assertValueEqual(((RefluxDrive)l.getBlockEntity(tailStill)).pendingMb(),100,"No drain from a disconnected arm");
            t.assertValueEqual(((RefluxDrive)l.getBlockEntity(headStill)).pendingMb(),200,"Unextended ore uses only the head drain");
            System.out.println("RECOVERY_SLUICE_RETURN head=100mB tail=100mB side=0mB from 500mB; unpowered towers retain their share; no jam/drain duplication");
            System.out.println("RECOVERY_SLUICE_PASS crushedCu=1 yields=11Cu+3Fe+2Fe caught=barrel+hopper water=500mB heat=2000J turn=right; dry-before-500 blocked-before-work; unextended-raw=250mB/2000J");
        }).thenSucceed();
    }
}
