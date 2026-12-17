package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DraftWorksTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"exhaust_draft_stack");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION,r -> r.register(ID,DraftWorksTest::works));
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(ID);
        event.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),160,0,true)));
    }

    private static void works(GameTestHelper t) {
        var level = t.getLevel();
        var hub = new BlockPos(6,2,3);
        var low = hub.south(2).west(2);
        var high = hub.south(2).east(2).above();
        var exhaust = EXHAUST_TURBINE.get().defaultBlockState().setValue(ExhaustTurbineBlock.FACING,NORTH);
        var head = IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING,NORTH);
        var casing = RETURN_CASING.get().defaultBlockState();
        var route = List.of(hub.south(),hub.south(2),low.east(),high.below(),high.below().west());
        t.setBlock(hub,exhaust);
        t.setBlock(low,head);
        t.setBlock(high,head);
        for (var p : route) t.setBlock(p,casing);
        var fuel = low.south().above();
        var water = low.south(2);
        var boiler = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH);
        t.setBlock(low.south(),boiler);
        t.setBlock(fuel,Blocks.BARREL);
        t.setBlock(water,Blocks.BARREL);
        var coals = t.getBlockEntity(fuel,BarrelBlockEntity.class);
        var fill = t.getBlockEntity(water,BarrelBlockEntity.class);
        coals.setItem(0,new ItemStack(Items.COAL,1));
        fill.setItem(0,new ItemStack(Items.WATER_BUCKET));
        var base = hub.above();
        var worldHub = t.absolutePos(hub);
        var worldBase = t.absolutePos(base);
        var lowHead = t.absolutePos(low);
        var start = DRAFT_STACK.get().defaultBlockState();
        t.setBlock(base,DraftStackBlock.fitted(start,worldBase,level::getBlockState));
        var bank = ExhaustBank.inspect(level,worldHub);
        t.assertValueEqual(bank.rotors().size(),2,"one horizontal and one rising return branch");
        t.assertValueEqual(bank.stage,ExhaustTurbineBlock.Stage.HALF,"one short stack admits one air channel");
        t.assertValueEqual(bank.ratedW(),2_000,"one channel only recovers one rotor's rating");
        var assembly = t.getBlockEntity(hub,ProcessBuffer.class);
        var worker = new FakePlayer(level,new GameProfile(UUID.randomUUID(),"draft-crew"));
        worker.setPos(Vec3.atBottomCenterOf(lowHead.south().east()));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        var cut = t.absolutePos(low.east());
        var origin = Vec3.atCenterOf(cut.west());
        var target = Vec3.atCenterOf(cut);
        var activeHit = RETURN_CASING.get().getShape(casing,level,cut,CollisionContext.empty()).clip(origin,target,cut);
        t.assertTrue(activeHit != null && Math.abs(activeHit.getLocation().x()-cut.getX())<.001,
                "active outline extends to intake");
        t.startSequence().thenExecuteAfter(4, () -> {
            t.assertValueEqual(IMPULSE_TURBINE.get().generate(level,lowHead,head,NORTH,4000,true,true),
                    4000,"actual wet high-pressure boiler stroke");
            t.assertValueEqual(assembly.joules(),ExhaustTurbineBlock.RECOVERED_J/2,
                    "half of admitted exhaust recovered under one air channel");
            t.assertTrue(coals.isEmpty() && fill.getItem(0).is(Items.BUCKET),"actual coal used and bucket drained");
            t.assertTrue(level.getBlockState(worldBase).getValue(DraftStackBlock.DRAFT),"paid recovery drives the stack");
        }).thenExecuteAfter(12, () -> {
            for (int i=1; i<=2; i++)
                t.setBlock(base.above(i),DraftStackBlock.fitted(start,worldBase.above(i),level::getBlockState));
            t.assertTrue(!level.getBlockState(worldBase).getValue(DraftStackBlock.TOP),"shaft has no nested cap");
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),4000,"longer stack serves both rotors");
            t.setBlock(base.above(3),Blocks.STONE);
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).stage,ExhaustTurbineBlock.Stage.BLOCKED,
                    "a real roof closes the outlet");
            t.setBlock(base.above(3),Blocks.AIR);
            for (var d : List.of(NORTH,EAST,SOUTH,WEST)) t.setBlock(base.relative(d),Blocks.STONE);
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),0,"closed air intake cannot recover");
            t.setBlock(base.north(),Blocks.AIR);
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),4000,"one open side is enough");
            worker.setShiftKeyDown(true);
            var hit = new BlockHitResult(Vec3.atCenterOf(cut),WEST,cut,false);
            t.assertTrue(RETURN_CASING.get().useWithoutItem(casing,level,cut,worker,hit).consumesAction(),
                    "real empty-hand action closes just one face");
            var blind = level.getBlockState(cut);
            t.assertTrue(!ReturnCasingBlock.open(blind,WEST) && ReturnCasingBlock.open(blind,EAST),"one local face closed");
            t.assertTrue(!ReturnCasingBlock.open(RETURN_CASING.get().rotate(blind,Rotation.CLOCKWISE_90),NORTH)
                    && !ReturnCasingBlock.open(RETURN_CASING.get().mirror(blind,Mirror.FRONT_BACK),EAST),
                    "closure rotates and mirrors with geometry");
            var blindHit = RETURN_CASING.get().getShape(blind,level,cut,CollisionContext.empty()).clip(origin,target,cut);
            t.assertTrue(blindHit != null && blindHit.getLocation().x()>cut.getX()+.05,
                    "the blind plate ends inside the casting rather than keeping its old socket shape");
            var draft = new FactoryModules().shell(blind);
            t.assertTrue(!ReturnCasingBlock.open(ModuleRule.turn(draft,Rotation.CLOCKWISE_90),NORTH),
                    "the player's captured drawing preserves the rotated closure");
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).rotors().size(),1,"maintain the tall branch only");
            t.assertValueEqual(assembly.joules(),ExhaustTurbineBlock.RECOVERED_J/2,"closing one branch spends nothing");
            t.assertTrue(RETURN_CASING.get().useWithoutItem(blind,level,cut,worker,hit).consumesAction(),"reopen same port");
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).rotors().size(),2,"branch restores without rebuild");
            t.assertValueEqual(IMPULSE_TURBINE.get().generate(level,lowHead,head,NORTH,4000,true,true),
                    4000,"existing wet charge resumes with a longer stack");
            t.assertValueEqual(assembly.joules(),3*ExhaustTurbineBlock.RECOVERED_J/2,"no second fuel is used for recovery");
            t.assertTrue(level.getBlockState(worldBase.above(2)).getValue(DraftStackBlock.DRAFT),"only physical exhaust mouth warms");
            t.assertTrue(!level.getBlockState(worldBase).getValue(DraftStackBlock.DRAFT),"the lower cap is absent and dark");
        }).thenExecuteAfter(12, () -> {
            for (int y=0;y<=2;y++) t.setBlock(base.above(y),Blocks.AIR);
            var flue = EXHAUST_DUCT.get().defaultBlockState();
            var corner = flue.setValue(DraughtDuctBlock.IN,DOWN).setValue(DraughtDuctBlock.OUT,NORTH);
            var length = flue.setValue(DraughtDuctBlock.IN,SOUTH).setValue(DraughtDuctBlock.OUT,NORTH);
            var rise = flue.setValue(DraughtDuctBlock.IN,SOUTH).setValue(DraughtDuctBlock.OUT,UP);
            t.setBlock(base,corner);
            t.setBlock(base.north(),length);
            t.setBlock(base.north(2),rise);
            t.setBlock(base.above(),Blocks.STONE);
            t.setBlock(base.north().above(),Blocks.STONE);
            var foot = base.north(2).above();
            for (int y=0;y<=2;y++)
                t.setBlock(foot.above(y),DraftStackBlock.fitted(start,t.absolutePos(foot.above(y)),level::getBlockState));
            var vent = t.absolutePos(foot.above(2));
            t.assertTrue(level.getBlockState(t.absolutePos(foot)).getValue(DraftStackBlock.ROOT),"offset riser is physically seated");
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),4000,"divert the stack around a solid mezzanine");
            var ductTop=t.absolutePos(base.north(2));
            var stackFoot=t.absolutePos(foot);
            t.assertTrue((WetBlueprint.crossings(level,ductTop,rise,null,p->false)&ModuleRule.bit(UP))!=0
                    && (WetBlueprint.crossings(level,stackFoot,level.getBlockState(stackFoot),null,p->false)
                        &ModuleRule.bit(DOWN))!=0,
                    "a blueprint detects both ends of a foreign vent instead of joining silently");
            t.setBlock(base.north(),length.setValue(DraughtDuctBlock.OUT,WEST));
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),0,"misdirected duct can't borrow the other outlet");
            t.setBlock(base.north(),length);
            t.setBlock(foot.above(3),Blocks.STONE);
            t.assertValueEqual(ExhaustBank.inspect(level,worldHub).ratedW(),0,"blocking the remote mouth shuts down recovery");
            t.setBlock(foot.above(3),Blocks.AIR);
            int before = assembly.joules();
            t.assertValueEqual(IMPULSE_TURBINE.get().generate(level,lowHead,head,NORTH,4000,true,true),
                    4000,"continued paid production with the actual diverted stack");
            t.assertValueEqual(assembly.joules(),before+ExhaustTurbineBlock.RECOVERED_J,"no second charge or fake cooling");
            t.assertTrue(level.getBlockState(vent).getValue(DraftStackBlock.DRAFT),"the distant, mated outlet carries the pulse");
        }).thenSucceed();
    }
}
