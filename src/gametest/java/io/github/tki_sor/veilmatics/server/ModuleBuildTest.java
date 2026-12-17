package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Rotation.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ModuleBuildTest {
    private static final Identifier BLUEPRINT = id("module_blueprint");
    private static final Identifier SECTION = id("module_section");
    private static final Identifier CASES = id("module_cases");
    private static final Identifier SERVICE = id("module_service");
    private static final Identifier GRIPPERS = id("module_grippers");
    private static final Identifier SHELF = id("module_shelf");
    private static final Identifier TRIAL = id("module_trial");
    private static final Identifier QUOTES = id("module_quotes");
    private static final Identifier FLOOR = id("module_floor");
    private static final Identifier TURN = id("module_paid_turn");
    private static final Identifier EDGE = id("module_seams");
    private static final Identifier POINTS = id("module_yard_points");
    private static final Identifier SLOPE = id("module_yard_bend");
    private static final Identifier YARD = id("module_yard");
    private static final Identifier GIRDER = id("module_girder");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(BLUEPRINT, ModuleBuildTest::blueprint);
            r.register(SECTION, ModuleBuildTest::section);
            r.register(CASES, ModuleBuildTest::cases);
            r.register(SERVICE, ModuleBuildTest::service);
            r.register(GRIPPERS, ModuleBuildTest::grippers);
            r.register(SHELF, ModuleBuildTest::shelf);
            r.register(TRIAL, ModuleBuildTest::trial);
            r.register(TURN, ModuleBuildTest::turn);
            r.register(FLOOR, ModuleBuildTest::floor);
            r.register(QUOTES, ModuleBuildTest::quotes);
            r.register(EDGE, ModuleBuildTest::edge);
            r.register(POINTS, ModuleBuildTest::points);
            r.register(SLOPE, ModuleBuildTest::excursion);
            r.register(YARD, ModuleBuildTest::yard);
            r.register(GIRDER, ModuleBuildTest::girder);
        });
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(TURN);
        for (var key : List.of(BLUEPRINT, TURN, EDGE, QUOTES, FLOOR, TRIAL, SHELF, SERVICE, GRIPPERS, CASES, SECTION, GIRDER, YARD, POINTS, SLOPE)) {
            var test = new TestData<>(env, id("workshop_test"), 60, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), test));
        }
    }

    private static FakePlayer worker(GameTestHelper t, BlockPos near) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "millwright"));
        player.setPos(Vec3.atBottomCenterOf(near));
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        t.assertFalse(player.hasInfiniteMaterials(), "Real material payment required");
        return player;
    }

    private static void supply(FakePlayer player, ModuleDrawing plan) {
        int index = 9;
        for (var need : plan.bill) player.getInventory().setItem(index++, new ItemStack(need.item(), need.count()));
    }

    private static <T> T wire(net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf,T> codec, T value) {
        var bytes = io.netty.buffer.Unpooled.buffer();
        try {
            codec.encode(bytes,value);
            var result = codec.decode(bytes);
            if (!value.equals(result) || bytes.isReadable()) throw new AssertionError("Drawing packet lost a field");
            return result;
        } finally {
            bytes.release();
        }
    }

    private static ModuleNet.Report command(ModuleSession session, FakePlayer p, int id, ModuleNet.Action action,
                                             long cut, int quote, int turn, BlockPos pin, BlockPos corner) {
        p.tickCount += 5;
        var req = new ModuleNet.Request(id, action.ordinal(), cut, quote, turn, pin, corner);
        var view = session.handle(p,wire(ModuleNet.Request.CODEC,req));
        if (view == null) throw new AssertionError("Missing reply for " + action);
        return wire(ModuleNet.Report.CODEC,view);
    }

    private static ModuleTrial.Log reading(ModuleSession session, FakePlayer player, long ticket, int previous) {
        player.tickCount += 10;
        var request = wire(ModuleTrial.Ask.CODEC, new ModuleTrial.Ask(player.tickCount, ticket, previous));
        var result = session.compare(player, request);
        if (result == null) throw new AssertionError("Missing trial reply");
        return wire(ModuleTrial.Log.CODEC, result);
    }

    /// The request does not carry coordinates. Only paid stamps become
    /// destinations, even after the live drawing is released.
    private static void trial(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2,2,2);
        var to = new BlockPos(6,2,2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t,src.south(2).east(2));
        t.setBlock(from,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        t.setBlock(from.east(),MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,EAST));
        WorkshopMeter.press(level,src.east(),true);
        ModuleBench.press(level,src.east(),ModuleBench.Stop.OUTPUT);
        var session = new ModuleSession();
        var draft = command(session,player,1,ModuleNet.Action.CAPTURE,0,0,0,src,src.east());
        t.assertValueEqual(draft.issue(),ModuleIssue.CLEAR,"Survey with recent press history");
        long id = draft.ticket();
        t.assertTrue(reading(session,player,0,0).invalid(),"No placement yet");
        t.assertTrue(reading(session,player,id+1,0).invalid(),"A guessed survey is not authorised");
        var first = reading(session,player,id,0);
        t.assertValueEqual(first.count(),0,"Preview does not add machines to a test");
        t.assertValueEqual(first.stations().size(),1,"Motor-less press only, no receipt for a belt");
        t.assertTrue(first.stations().getFirst().initial().items()==1
                && first.stations().getFirst().initial().watts()==-1,"No synthetic power or item rate");
        t.assertTrue(session.compare(player,new ModuleTrial.Ask(200,id,0))==null,"Polling is bounded");
        var refused = command(session,player,2,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(refused.issue(),ModuleIssue.STOCK,"Preview without a budget");
        t.assertTrue(reading(session,player,0,0).invalid(),"A stock refusal has no target");
        supply(player,ModuleDrawing.capture(player,src,src.east()));
        var ready = command(session,player,3,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(ready.issue(),ModuleIssue.CLEAR,"Placement can proceed");
        var built = command(session,player,4,ModuleNet.Action.BUILD,id,3,1,dst,dst);
        t.assertValueEqual(built.issue(),ModuleIssue.CLEAR,"First footprint paid");
        ModuleBench.press(level,src.east(),ModuleBench.Stop.MATERIAL);
        ModuleBench.press(level,dst.south(),ModuleBench.Stop.AXLE);
        var log = reading(session,player,id,0);
        var entry = log.stations().getFirst();
        t.assertTrue(log.number()==1 && log.turn()==CLOCKWISE_90 && log.origin().equals(src)
                && log.copy().equals(dst),"Map the matching workstation through rotation");
        t.assertValueEqual(entry.initial().stop(),ModuleBench.Stop.OUTPUT,"Cut-time state remains frozen");
        t.assertValueEqual(entry.origin().stop(),ModuleBench.Stop.MATERIAL,"Re-read old workcell");
        t.assertTrue(entry.copy().stop()==ModuleBench.Stop.AXLE
                && entry.copy().items()==0,"Matching new press without its own stock");
        t.assertTrue(reading(session,player,id,1).invalid(),"No phantom second placement");
        var start = wire(ModuleRace.Ask.CODEC, new ModuleRace.Ask(29,id,1,0,0,200,ModuleRace.Op.START.ordinal()));
        var clock = session.watch(player,start);
        t.assertTrue(clock != null && clock.status() == ModuleRace.Status.LIVE, "Start matched watch");
        var empty = wire(ModuleRace.Sheet.CODEC, clock);
        t.assertTrue(empty.source().present() && empty.copy().present() && !empty.prior().present()
                && empty.source().pieces() == 0 && empty.source().joules() == 0
                && !empty.source().wired(), "Do not count deliveries before the window or charge a free axle");
        t.assertTrue(session.watch(player,start) == null, "No reset spam");
        var stranger = worker(t,src.south(1));
        var other = new ModuleSession().watch(stranger,start);
        t.assertTrue(other != null && other.status() == ModuleRace.Status.STALE, "Per-player tickets");
        player.tickCount += 6;
        var mismatch = session.watch(player,new ModuleRace.Ask(30,id,1,0,0,200,ModuleRace.Op.POLL.ordinal()));
        t.assertTrue(mismatch != null && mismatch.status() == ModuleRace.Status.LOST, "No guessed run number");
        t.assertTrue(session.watch(player,new ModuleRace.Ask(29,id,1,0,0,200,ModuleRace.Op.STOP.ordinal())) == null, "Exit closes recording");
        player.tickCount += 6;
        var stopped = session.watch(player,new ModuleRace.Ask(29,id,1,0,0,200,ModuleRace.Op.POLL.ordinal()));
        t.assertTrue(stopped != null && stopped.status() == ModuleRace.Status.LOST, "Aborted run cannot resume");
        t.assertTrue(session.watch(player,new ModuleRace.Ask(30,id,1,0,0,199,ModuleRace.Op.START.ordinal())) == null,
                "Reject unchecked periods");
        player.tickCount += 6;
        var badIndex = session.watch(player,new ModuleRace.Ask(31,id,1,0,1,200,ModuleRace.Op.START.ordinal()));
        t.assertTrue(badIndex != null && badIndex.status() == ModuleRace.Status.STALE, "Only enrolled stations");
        player.tickCount += 6;
        var badStamp = session.watch(player,new ModuleRace.Ask(32,id,2,0,0,200,ModuleRace.Op.START.ordinal()));
        t.assertTrue(badStamp != null && badStamp.status() == ModuleRace.Status.STALE, "Paid copies only");
        WorkshopReach.update(stranger.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),false);
        session.handle(player,new ModuleNet.Request(5,ModuleNet.Action.RELEASE.ordinal(),id,0,0,dst,dst));
        t.assertTrue(reading(session,player,id,0).invalid(),"Cut cannot outlive release");
        t.assertValueEqual(reading(session,player,0,0).number(),1,"An explicit request reopens the paid test");
        t.setBlock(to.south(),Blocks.BRICKS);
        player.tickCount += 6;
        var changed = session.watch(player,start);
        t.assertTrue(changed != null && changed.status() == ModuleRace.Status.CHANGED, "No watch on replaced site");
        t.assertValueEqual(reading(session,player,0,0).stations().getFirst().copy().stop(),
                ModuleBench.Stop.REPLACED,"A replacement does not masquerade as an idle machine");
        player.setPos(Vec3.atBottomCenterOf(src.south(60)));
        var distant = reading(session,player,0,0).stations().getFirst();
        var forbidden = session.watch(player,start);
        t.assertTrue(forbidden != null && forbidden.status() == ModuleRace.Status.RANGE, "No watch from outside the area");
        t.assertTrue(distant.origin().stop()==ModuleBench.Stop.OUT_OF_REACH
                && distant.copy().stop()==ModuleBench.Stop.OUT_OF_REACH,"No remote meter reads");
        player.tickCount += ModuleSession.SESSION + 1;
        t.assertTrue(reading(session,player,0,0).invalid(),"A build record expires");
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),false);
        t.succeed();
    }

    private static void quotes(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2,2,2);
        var to = new BlockPos(5,2,3);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t,src.south(2).east(1));
        t.setBlock(from, BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        var forms = new ModuleSession();
        var camera = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        WorkshopReach.update(camera,false);
        var disabled = command(forms,player,1,ModuleNet.Action.CAPTURE,0,0,0,src,src);
        t.assertValueEqual(disabled.issue(),ModuleIssue.PROTECTED,"Ordinary play has no copy authority");
        WorkshopReach.update(camera,true);
        var cut = command(forms,player,2,ModuleNet.Action.CAPTURE,0,0,0,src,src);
        t.assertValueEqual(cut.issue(),ModuleIssue.CLEAR,"Small survey approved");
        t.assertValueEqual(cut.missing(),1,"Real survey reports the missing belt");
        var bill = command(forms,player,3,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        t.assertValueEqual(bill.issue(),ModuleIssue.STOCK,"Unpaid survey cannot be built");
        player.getInventory().setItem(11,new ItemStack(BELT.get(),2));
        var forged = command(forms,player,4,ModuleNet.Action.BUILD,cut.ticket(),3,1,dst,dst);
        t.assertValueEqual(forged.issue(),ModuleIssue.CHANGED,"A failed estimate is never a permit");
        var seen = command(forms,player,5,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        t.assertValueEqual(seen.issue(),ModuleIssue.CLEAR,"Corrected estimate");
        var moved = command(forms,player,6,ModuleNet.Action.BUILD,cut.ticket(),5,1,dst.south(),dst);
        t.assertValueEqual(moved.issue(),ModuleIssue.CHANGED,"Cannot slide an approved placement");
        command(forms,player,7,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        t.setBlock(to,Blocks.BRICKS);
        var blocked = command(forms,player,8,ModuleNet.Action.BUILD,cut.ticket(),7,1,dst,dst);
        t.assertValueEqual(blocked.issue(),ModuleIssue.OBSTRUCTED,"A later placement wins");
        t.assertTrue(level.getBlockState(dst).is(Blocks.BRICKS) && player.getInventory().getItem(11).getCount()==2,
                "No overwrite or lost stock");
        t.setBlock(to,Blocks.AIR);
        command(forms,player,9,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        player.tickCount += 101;
        var late = command(forms,player,10,ModuleNet.Action.BUILD,cut.ticket(),9,1,dst,dst);
        t.assertValueEqual(late.issue(),ModuleIssue.CHANGED,"A stale quote can never spend stock");
        command(forms,player,11,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        var built = command(forms,player,12,ModuleNet.Action.BUILD,cut.ticket(),11,1,dst,dst);
        t.assertValueEqual(built.issue(),ModuleIssue.CLEAR,"One explicit placement approved");
        t.assertTrue(level.getBlockState(dst).getValue(TransportBlock.FACING)==SOUTH
                && player.getInventory().getItem(11).getCount()==1,"One quarter turn costs exactly one belt");
        var replay = command(forms,player,13,ModuleNet.Action.BUILD,cut.ticket(),11,1,dst,dst);
        t.assertValueEqual(replay.issue(),ModuleIssue.CHANGED,"Old quote was spent");
        player.tickCount += 12001;
        var closed = command(forms,player,14,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        t.assertValueEqual(closed.issue(),ModuleIssue.EXPIRED,"Forgotten live drawings expire");
        System.out.println("MODULE/QUOTE wire=14 active=true refused_unpaid=true changed_cell=kept expired=true debit=1");
        t.succeed();
    }

    private static ModuleService.Quote serve(ModuleSession state, FakePlayer player, long ticket,
                                             ModuleService.Job job, int serial) {
        player.tickCount += 3;
        var request = new ModuleService.Ask(player.tickCount, ticket, job, serial);
        var result = state.service(player, wire(ModuleService.Ask.CODEC, request));
        if (result == null) throw new AssertionError("Missing service receipt");
        return wire(ModuleService.Quote.CODEC, result);
    }

    private static ModuleNet.Report kits(ModuleSession session, FakePlayer player, int id,
                                         long ticket, int review, BlockPos pin) {
        player.tickCount += 5;
        var command = review == 0 ? ModuleNet.Action.REVIEW : ModuleNet.Action.BUILD;
        var req = new ModuleNet.Request(id,command.ordinal(),ticket,review,1,pin,pin,true);
        var reply = session.handle(player,wire(ModuleNet.Request.CODEC,req));
        if (reply == null) throw new AssertionError("No kit reply");
        return wire(ModuleNet.Report.CODEC,reply);
    }

    private static void cases(GameTestHelper t) {
        var from = new BlockPos(2,2,2);
        var world = t.getLevel();
        var src = t.absolutePos(from);
        var dst = t.absolutePos(new BlockPos(7,2,2));
        var player = worker(t,src.south(2).east(2));
        var pack = player.getInventory();
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        for (int i = 0; i < 3; i++) t.setBlock(from.east(i),belt);
        t.setBlock(from.east(3), MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING,EAST));
        var a = new ItemStack(SITE_CASE.get());
        var b = new ItemStack(SITE_CASE.get());
        var custom = new ItemStack(SITE_CASE.get());
        SiteCaseItem.adjust(custom,BELT_ITEM.get(),19);
        custom.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("Hands off"));
        SiteCaseItem.adjust(a,BELT_ITEM.get(),1);
        SiteCaseItem.adjust(b,MECHANICAL_PRESS_ITEM.get(),1);
        SiteCaseItem.adjust(b,BELT_ITEM.get(),3);
        SiteCaseItem.adjust(b,POWER_CABLE_ITEM.get(),4);
        pack.setItem(9,custom);
        pack.setItem(10,a);
        pack.setItem(11,b);
        pack.setItem(1,new ItemStack(BELT_ITEM.get(),1));
        var forms = new ModuleSession();
        var cut = command(forms,player,1,ModuleNet.Action.CAPTURE,0,0,0,src,src.east(3));
        t.assertTrue(cut.missing()==3 && cut.boxed()==0, "Packed kits opt out on capture");
        var ticket = cut.ticket();
        var plain = command(forms,player,2,ModuleNet.Action.REVIEW,ticket,0,1,dst,dst);
        t.assertValueEqual(plain.issue(),ModuleIssue.STOCK,"Carried kits are inaccessible by default");
        var preview = ModuleStock.preview(pack,cut.parts());
        var read = kits(forms,player,3,ticket,0,dst);
        t.assertTrue(read.issue()==ModuleIssue.CLEAR && read.boxed()==3
                && read.parts().equals(preview) && SiteCaseItem.filled(a)==1 && SiteCaseItem.filled(b)==8,
                "Read-only preview and authorised case allocation match");
        var mismatch = command(forms,player,4,ModuleNet.Action.BUILD,ticket,3,1,dst,dst);
        t.assertValueEqual(mismatch.issue(),ModuleIssue.CHANGED,"Mismatched permission");
        kits(forms,player,5,ticket,0,dst);
        pack.setItem(1,new ItemStack(BELT_ITEM.get(),2));
        t.assertValueEqual(kits(forms,player,6,ticket,5,dst).issue(),ModuleIssue.CHANGED,
                "Extra loose parts change the sealed debit");
        pack.setItem(1,new ItemStack(BELT_ITEM.get(),1));
        kits(forms,player,7,ticket,0,dst);
        SiteCaseItem.adjust(b,POWER_CABLE_ITEM.get(),1);
        t.assertValueEqual(kits(forms,player,8,ticket,7,dst).issue(),ModuleIssue.CHANGED,
                "A resealed case also invalidates approval");
        SiteCaseItem.adjust(b,POWER_CABLE_ITEM.get(),-1);
        var drawing = ModuleDrawing.capture(player,src,src.east(3));
        var staged = new ModuleStock(player,drawing.bill,true);
        pack.setItem(11,ItemStack.EMPTY);
        t.assertTrue(!staged.pay(player) && SiteCaseItem.filled(a)==1 && pack.countItem(BELT_ITEM.get())==1
                && world.isEmptyBlock(dst),"Never charge loose stock before all cases are verified");
        pack.setItem(11,b);
        kits(forms,player,9,ticket,0,dst);
        var finalBill = kits(forms,player,10,ticket,9,dst);
        t.assertTrue(finalBill.issue()==ModuleIssue.CLEAR && world.getBlockState(dst).is(BELT.get())
                && world.getBlockState(dst.south(3)).is(MECHANICAL_PRESS.get()),"Rotate and build");
        t.assertTrue(pack.countItem(SITE_CASE.get())==3 && SiteCaseItem.filled(custom)==19
                && pack.countItem(BELT_ITEM.get())==0 && SiteCaseItem.filled(a)==0
                && SiteCaseItem.filled(b)==6 && SiteCaseItem.packed(pack,BELT_ITEM.get())==2
                && SiteCaseItem.packed(pack,POWER_CABLE_ITEM.get())==4
                && SiteCaseItem.packed(pack,MECHANICAL_PRESS_ITEM.get())==0,
                "Empty case returned, untouched kit rows kept, named case excluded");
        t.assertValueEqual(kits(forms,player,11,ticket,9,dst).issue(),ModuleIssue.CHANGED,"No duplicate charge");
        System.out.println("MODULE/CASES loose=1 sealed=3 remains=2+4 named=19 one_shot=true");
        t.succeed();
    }

    /// A bill is tied to the original ports, not just the arm casing.
    /// The two straight heads share one permission and stock transaction.
    private static void grippers(GameTestHelper t) {
        var line = new BlockPos(2,2,2);
        var world = t.getLevel();
        var pin = t.absolutePos(line);
        var player = worker(t, pin.south(2).east(1));
        var bag = player.getInventory();
        var arm = PICKER_ARM.get().defaultBlockState().setValue(PickerArmBlock.FACING, NORTH);
        var fitted = arm.setValue(PickerArmBlock.ROTARY, true);
        for (int i = 0; i <= 4; i++) t.setBlock(line.east(i), i == 2 ? fitted : arm);
        var elbow = MachinePorts.resolve(world,pin.east(3),arm).with(PRODUCT,EAST);
        var lift = MachinePorts.resolve(world,pin.east(4),arm).with(FEED,UP);
        var through = MachinePorts.resolve(world,pin.east(),arm).with(FEED,EAST).with(PRODUCT,WEST);
        t.assertTrue(elbow.write(world,pin.east(3),arm) && lift.write(world,pin.east(4),arm)
                && through.write(world,pin.east(),arm),"Arm routes: straight, elbow and lift");
        var original = (PickerArmEntity)world.getBlockEntity(pin.east());
        original.tune(world, Items.COPPER_INGOT);
        var state = new ModuleSession();
        var cut = command(state,player,1,ModuleNet.Action.CAPTURE,0,0,0,pin,pin.east(4));
        t.assertValueEqual(cut.issue(),ModuleIssue.CLEAR,"Survey five arms");
        var job = ModuleService.Job.GRIPPERS;
        long ticket = cut.ticket();
        var shortage = serve(state,player,ticket,job,0);
        t.assertTrue(shortage.result() == ModuleService.Result.SHORT && shortage.count() == 2
                && shortage.fitted() == 1 && shortage.parts().size() == 1,
                "Only the two straight single heads need parts");
        var part = ROTARY_GRIPPER.get();
        bag.setItem(10,new ItemStack(part,2));
        var quote = serve(state,player,ticket,job,0);
        t.assertValueEqual(quote.result(),ModuleService.Result.READY,"Parts present");
        t.assertValueEqual(serve(state,player,ticket,ModuleService.Job.DRIVES,quote.serial()).result(),
                ModuleService.Result.CHANGED,"A gripper receipt cannot upgrade belts");
        quote = serve(state,player,ticket,job,0);
        bag.setItem(10,new ItemStack(part));
        var changed = serve(state,player,ticket,job,quote.serial());
        t.assertTrue(changed.result()==ModuleService.Result.SHORT && bag.getItem(10).getCount()==1
                && world.getBlockState(pin)==arm && world.getBlockState(pin.east())==arm,
                "Lost a part: neither arm was charged or changed");
        bag.setItem(10,new ItemStack(part,2));
        quote = serve(state,player,ticket,job,0);
        var paid = serve(state,player,ticket,job,quote.serial());
        t.assertTrue(paid.result()==ModuleService.Result.DONE && bag.isEmpty()
                && world.getBlockState(pin)==fitted && world.getBlockState(pin.east())==fitted
                && world.getBlockEntity(pin.east())==original && original.pattern()==Items.COPPER_INGOT
                && MachinePorts.resolve(world,pin.east(),fitted).equals(through)
                && world.getBlockState(pin.east(2))==fitted && world.getBlockState(pin.east(3))==arm
                && world.getBlockState(pin.east(4))==arm, "Retain the taught sample, ports and excluded arms");
        t.assertValueEqual(serve(state,player,ticket,job,quote.serial()).result(),
                ModuleService.Result.REDRAW,"No replay");
        var fresh = command(state,player,2,ModuleNet.Action.CAPTURE,0,0,0,pin,pin.east(4));
        var done = serve(state,player,fresh.ticket(),job,0);
        t.assertTrue(done.result()==ModuleService.Result.FINISHED && done.fitted()==3,
                "No further cost for the same three straight heads");
        System.out.println("MODULE/GRIPPER paid=2 fitted=1 skipped=2 retained=ports,sample veto=swapped,short,replay");
        t.succeed();
    }

    private static void service(GameTestHelper t) {
        var line = new BlockPos(2, 2, 2);
        var world = t.getLevel();
        var pin = t.absolutePos(line);
        var player = worker(t, pin.south(2).east(1));
        var bag = player.getInventory();
        var old = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        var split = SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING,EAST);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST);
        t.setBlock(line, old);
        t.setBlock(line.east(), split);
        t.setBlock(line.east(2), press);
        t.setBlock(line.east(3), old.setValue(TransportBlock.UPGRADED, true));
        t.setBlock(line.east(4), Blocks.BARREL);
        var bin = (Container)world.getBlockEntity(pin.east(4));
        var sort = (TransportBlockEntity)world.getBlockEntity(pin.east());
        var marker = BuiltInRegistries.ITEM.getKey(Items.COPPER_INGOT);
        t.assertTrue(sort != null && sort.restoreFilter(marker, 16), "Filter on original splitter");
        var outlet = MachinePorts.resolve(world,pin.east(2),press).with(PRODUCT,UP);
        t.assertTrue(outlet.write(world,pin.east(2),press), "Side outlet");
        var state = new ModuleSession();
        var cut = command(state,player,1,ModuleNet.Action.CAPTURE,0,0,0,pin,pin.east(4));
        t.assertValueEqual(cut.issue(),ModuleIssue.CLEAR,"Track five actual pieces");
        var drives = ModuleService.Job.DRIVES;
        var salvage = ModuleService.Job.RECOVER;
        var ticket = cut.ticket();
        var shortage = serve(state,player,ticket,drives,0);
        t.assertTrue(shortage.result()==ModuleService.Result.SHORT && shortage.count()==3
                && shortage.fitted()==1 && shortage.parts().size()==2, "Pay for three, exclude one");
        bag.setItem(10, new ItemStack(MOON_DRIVE.get(), 2));
        bag.setItem(11, new ItemStack(MOON_STEEL.get(), 1));
        var order = serve(state, player, ticket, drives, 0);
        t.assertValueEqual(order.result(), ModuleService.Result.READY, "Drives quote");
        var switchJob = serve(state,player,ticket,salvage,order.serial());
        t.assertValueEqual(switchJob.result(),ModuleService.Result.CHANGED,"Cannot repurpose a drive quote");
        order = serve(state, player, ticket, drives, 0);
        world.setBlock(pin.east(2), press.setValue(MechanicalPressBlock.PROGRESS,4),2);
        var jam = serve(state, player, ticket, drives, order.serial());
        t.assertTrue(jam.result()==ModuleService.Result.BUSY && jam.problem().equals(pin.east(2))
                && bag.getItem(10).getCount()==2 && world.getBlockState(pin)==old,"New active batch blocks whole retrofit");
        world.setBlock(pin.east(2), press,2);
        var spent = serve(state,player,ticket,drives,order.serial());
        t.assertValueEqual(spent.result(),ModuleService.Result.CHANGED,"Busy line consumed quote");
        order = serve(state, player, ticket, drives, 0);
        var applied = serve(state, player, ticket, drives, order.serial());
        var current = world.getBlockState(pin.east(2));
        t.assertTrue(applied.result()==ModuleService.Result.DONE && bag.isEmpty()
                && world.getBlockState(pin)==old.setValue(TransportBlock.UPGRADED,true)
                && world.getBlockState(pin.east())==split.setValue(TransportBlock.UPGRADED,true)
                && current==press.setValue(MechanicalPressBlock.UPGRADED,true)
                && MachinePorts.resolve(world,pin.east(2),current).equals(outlet)
                && world.getBlockEntity(pin.east())==sort && sort.parcelSize()==16 && marker.equals(sort.filterKey()),
                "One bill, retain every orientation, filter, and outlet");
        var again = serve(state,player,ticket,drives,order.serial());
        t.assertValueEqual(again.result(),ModuleService.Result.REDRAW,"Applied once");
        var quote = command(state,player,2,ModuleNet.Action.CAPTURE,0,0,0,pin,pin.east(4));
        ticket = quote.ticket();
        t.assertValueEqual(serve(state,player,ticket,drives,0).result(), ModuleService.Result.FINISHED,"Skip fitted");
        var fresh = ModuleDrawing.capture(player,pin,pin.east(4));
        var data = world.getBlockEntity(pin.east(4)).getPersistentData();
        data.putInt("test_marker", 5);
        var marked = serve(state,player,ticket,salvage,0);
        t.assertTrue(marked.result()==ModuleService.Result.BUSY && pin.east(4).equals(marked.problem()),
                "Extra persistent data cannot be turned into a plain barrel");
        data.remove("test_marker");
        var ready = serve(state,player,ticket,salvage,0);
        t.assertValueEqual(ready.result(),ModuleService.Result.READY,"Idle, settleable group: "+ready.problem());
        bin.setItem(0,new ItemStack(Items.COPPER_INGOT,18));
        var full = serve(state,player,ticket,salvage,ready.serial());
        t.assertTrue(full.result()==ModuleService.Result.BUSY && full.problem().equals(pin.east(4))
                && bin.getItem(0).getCount()==18 && bag.isEmpty(),"Fresh warehouse delivery stays put");
        bin.clearContent();
        for (int i = 0; i < 36; i++) bag.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        t.assertValueEqual(serve(state,player,ticket,salvage,0).result(),ModuleService.Result.NO_ROOM,"No spill on floor");
        bag.clearContent();
        t.setBlock(line.east(4).above(2),CRANE_RAIL.get());
        t.assertValueEqual(serve(state,player,ticket,salvage,0).result(),ModuleService.Result.BUSY,"Reserve rail pickup");
        t.setBlock(line.east(4).above(2),Blocks.AIR);
        var poi = world.getPoiManager();
        var counter = pin.east(4);
        var claim = poi.take(any -> true, (any, position) -> position.equals(counter), counter, 1);
        t.assertTrue(claim.isPresent(), "Reserve the empty barrel as a fishing workstation");
        int outside = world.capturedBlockSnapshots.size();
        t.setBlock(line.east(4).above(),Blocks.TORCH);
        var protect = serve(state,player,ticket,salvage,0);
        if (protect.result()==ModuleService.Result.READY) protect = serve(state,player,ticket,salvage,protect.serial());
        t.assertTrue(protect.result()==ModuleService.Result.ATTACHED && bag.isEmpty()
                && world.getBlockState(pin.east(4)).is(Blocks.BARREL)
                && world.getBlockState(pin.east(4).above()).is(Blocks.TORCH)
                && ModuleDrawing.capture(player,pin,pin.east(4)).parts.equals(fresh.parts),
                "Preserve unsupported neighbour and rollback exact settings");
        t.assertTrue(!world.captureBlockSnapshots && !world.restoringBlockSnapshots
                && world.capturedBlockSnapshots.size() == outside && poi.getType(counter).isPresent()
                && poi.take(any -> true, (any, position) -> position.equals(counter), counter, 1).isEmpty(),
                "An aborted teardown must keep the exact occupied job site and clear snapshots");
        t.setBlock(line.east(4).above(),Blocks.AIR);
        bag.setItem(9, new ItemStack(MOON_DRIVE.get(),63));
        var accepted = serve(state,player,ticket,salvage,0);
        t.assertValueEqual(accepted.result(),ModuleService.Result.READY,"Complete work order");
        var done = serve(state,player,ticket,salvage,accepted.serial());
        t.assertTrue(done.result()==ModuleService.Result.DONE && done.count()==5
                && new ModuleStock(player,fresh.bill).missing==0 && bag.getItem(9).getCount()==64
                && bag.countItem(MOON_DRIVE.get())==66 && bag.countItem(MOON_STEEL.get())==1,
                "Recover original fitted components once into plain partial stacks");
        t.assertTrue(poi.getType(counter).isEmpty() && world.capturedBlockSnapshots.size() == outside
                && !world.captureBlockSnapshots && !world.restoringBlockSnapshots,
                "Only the committed removal unregisters the fisher's workstation");
        for (int n=0;n<5;n++) t.assertTrue(world.isEmptyBlock(pin.east(n)), "No ghost part");
        t.assertValueEqual(serve(state,player,ticket,salvage,accepted.serial()).result(),
                ModuleService.Result.REDRAW,"No repeat sale");
        System.out.println("MODULE/SERVICE upgraded=3 fitted=1 receipts=one-shot veto=stock,busy,rail,torch occupied_poi=retained recovered=5+4");
        t.succeed();
    }

    private static ModuleShelf.Index browse(ModuleSession session, FakePlayer actor, ModuleShelf.Command command,
            int slot, long revision, long ticket) {
        actor.tickCount += 5;
        var binding = new ModuleShelf.Binding(1, 7, SOUTH, 32);
        var ask = new ModuleShelf.Ask(actor.tickCount, command, slot, revision, ticket, binding, "  三号母线  ");
        var result = session.browse(actor,wire(ModuleShelf.Ask.CODEC,ask));
        if (result == null) throw new AssertionError("No filing reply for " + command);
        return wire(ModuleShelf.Index.CODEC, result);
    }

    /// A nested data round trip, followed by paid construction from a new
    /// receipt. Neither slot numbers nor old price keys authorise a build.
    private static void blueprint(GameTestHelper t) {
        var level = t.getLevel();
        var origin = new BlockPos(2,2,2);
        var at = origin.south(2);
        var pos = t.absolutePos(at);
        var source = t.absolutePos(origin);
        var owner = worker(t,pos.south(1));
        var visitor = worker(t,pos.south(2).east());
        t.setBlock(origin,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        t.setBlock(origin.east(),Blocks.BARREL);
        var bin = (Container)level.getBlockEntity(source.east());
        bin.setItem(0,new ItemStack(Items.COPPER_INGOT,17));
        var diagram = ModuleDrawing.capture(owner,source,source.east());
        var page = new ModuleArchive.Page("Copper",new ModuleShelf.Binding(1,7,SOUTH,32),diagram);
        var local = ModuleArchive.shelf(owner);
        var remote = ModuleArchive.shelf(visitor);
        t.assertTrue(local.replace(1,page),"Two-cell drawing with the barrel as the local anchor");

        t.setBlock(at,BLUEPRINT_BENCH.get());
        var bench = (BlueprintEntity)level.getBlockEntity(pos);
        bench.install(owner);
        var signed = new ItemStack(Items.PAPER);
        signed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("Keep"));
        owner.getInventory().setItem(9,signed);
        t.assertFalse(BlueprintMenu.snapshot(1,owner,bench).paper(),"Named paper is not a currency");
        owner.getInventory().setItem(10,new ItemStack(Items.PAPER,2));
        visitor.getInventory().setItem(10,new ItemStack(Items.PAPER,2));
        var edit = BlueprintMenu.snapshot(2,owner,bench);
        owner.containerMenu = edit;
        t.assertTrue(edit.editor() && edit.stillValid(owner) && edit.permits(1)
                && !edit.clickMenuButton(visitor,1) && !edit.clickMenuButton(owner,0)
                && edit.clickMenuButton(owner,1) && !edit.clickMenuButton(owner,1),"Post one's own page once");
        t.assertTrue(owner.getInventory().getItem(9)==signed && owner.getInventory().getItem(10).getCount()==1
                && bench.page()!=null && bench.page().layout().equals(page.layout()),"One blank sheet pays for posting");
        t.assertTrue(local.replace(1,null) && bench.occupied(),"Public master is not a link to a private slot");
        var tag = bench.getUpdateTag(level.registryAccess());
        t.assertTrue(tag.keySet().equals(java.util.Set.of("footprint"))
                && tag.getIntArray("footprint").orElseThrow().length==4,"Only the 1×2 silhouette is broadcast");
        var saved = bench.saveWithFullMetadata(level.registryAccess());
        var reload = (BlueprintEntity)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                pos,bench.getBlockState(),saved,level.registryAccess());
        t.assertTrue(reload!=null && reload.editable(owner) && !reload.editable(visitor)
                && reload.image().equals(bench.image()) && reload.image().anchor()==32
                && reload.page().drawing().parts.equals(diagram.parts),"Owner, anchor and machine choices survive reload");

        var take = BlueprintMenu.snapshot(3,visitor,bench);
        visitor.containerMenu = take;
        int copy = BlueprintMenu.COPY + 2;
        t.assertTrue(!take.editor() && take.card(1)==null && take.mounted()!=null
                && !take.clickMenuButton(visitor,BlueprintMenu.REMOVE) && take.clickMenuButton(visitor,copy)
                && !take.clickMenuButton(visitor,copy),"Visitor may file only into their own shelf");
        t.assertTrue(remote.occupied(2) && remote.get(2).drawing().parts.equals(diagram.parts)
                && remote.get(2).layout().equals(page.layout()) && !local.occupied(2)
                && visitor.getInventory().getItem(10).getCount()==1,"One blank sheet pays for one private copy");
        t.assertTrue(bin.getItem(0).getCount()==17 && new ModuleStock(visitor,remote.get(2).drawing().bill).missing==2,
                "Printed plans neither take cargo nor provide any construction materials");

        var stale = BlueprintMenu.snapshot(4,visitor,bench);
        visitor.containerMenu = stale;
        t.assertFalse(stale.permits(copy),"A second copy cannot overwrite a saved slot");
        var remove = BlueprintMenu.snapshot(5,owner,bench);
        owner.containerMenu = remove;
        t.assertTrue(remove.clickMenuButton(owner,BlueprintMenu.REMOVE) && !bench.occupied()
                && !stale.stillValid(owner),"Only the installer can clear the public print");
        stale.clickMenuButton(visitor,copy+1);
        t.assertTrue(visitor.getInventory().getItem(10).getCount()==1 && !remote.occupied(3) && remote.occupied(2)
                && owner.getInventory().getItem(10).getCount()==1,"Changed master: no silent charge or withdrawal");

        t.assertTrue(bench.pin(owner,page),"Install another master");
        var wait = BlueprintMenu.snapshot(6,visitor,bench);
        visitor.containerMenu = wait;
        visitor.setPos(Vec3.atBottomCenterOf(pos.south(10)));
        t.assertTrue(!wait.stillValid(visitor) && !wait.clickMenuButton(visitor,copy+1)
                && !remote.occupied(3) && visitor.getInventory().getItem(10).getCount()==1,
                "Out-of-reach visitors cannot redeem a stale open menu");
        visitor.closeContainer();
        t.succeed();
    }

    private static void shelf(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var to = new BlockPos(7, 2, 2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t, src.south(2).east(2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST).setValue(TransportBlock.UPGRADED, true);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST)
                .setValue(MechanicalPressBlock.UPGRADED, true).setValue(MechanicalPressBlock.PROGRESS, 5);
        var split = SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(from, belt);
        t.setBlock(from.east(), press);
        t.setBlock(from.east(2), split);
        t.setBlock(from.east(3), Blocks.BARREL);
        t.setBlock(from.east().above(2), CRANE_RAIL.get());
        t.setBlock(to.south().above(2), CRANE_RAIL.get());
        var marker = BuiltInRegistries.ITEM.getKey(Items.COPPER_INGOT);
        var old = (TransportBlockEntity)level.getBlockEntity(src.east(2));
        t.assertTrue(old != null && old.restoreFilter(marker, 12), "Source parcel label");
        var bin = (Container)level.getBlockEntity(src.east(3));
        bin.setItem(0, new ItemStack(Items.COPPER_INGOT, 17));
        var wiring = MachinePorts.resolve(level, src.east(), press).with(FEED, UP).with(PRODUCT, SOUTH);
        t.assertTrue(wiring.write(level, src.east(), press), "Explicit two-face press");
        var group = ModuleDrawing.capture(player, src, src.east(3));
        var session = new ModuleSession();
        var draft = command(session,player,1,ModuleNet.Action.CAPTURE,0,0,0,src,src.east(3));
        t.assertValueEqual(draft.issue(), ModuleIssue.CLEAR, "Survey before filing");
        var key = draft.span().pack(1,0,0);
        var drawing = draft.cells().stream().filter(c -> c.key()==key).findFirst().orElseThrow();
        t.assertTrue(drawing.rolesOn(UP,NONE)==1<<FEED.ordinal()
                && drawing.rolesOn(SOUTH,NONE)==1<<PRODUCT.ordinal()
                && drawing.rolesOn(WEST,CLOCKWISE_90)==1<<PRODUCT.ordinal()
                && drawing.rolesOn(SOUTH,CLOCKWISE_90)==0, "Survey labels follow paid port settings and quarter turns");
        // Chassis and recipe egress need not point the same way. A saved
        // machine uses the filed opening even after the original is changed.
        for (var turn : net.minecraft.world.level.block.Rotation.values()) {
            t.assertTrue(drawing.shape().rotate(turn).getValue(MechanicalPressBlock.FACING) == turn.rotate(EAST)
                    && drawing.outlets(turn) == 1 << turn.rotate(SOUTH).ordinal(),
                    "Do not paint a machine-front arrow over a custom outlet");
        }
        var lifted = new ModuleNet.Ink(key, press, ModuleIssue.CLEAR, 0, 0, 0,
                ModuleNet.Ink.layout(wiring.with(PRODUCT,DOWN)));
        t.assertValueEqual(lifted.outlets(CLOCKWISE_180), 1 << DOWN.ordinal(), "Vertical outputs stay vertical");
        var twin = new ModuleNet.Ink(0, TWIN_OUTFEED.get().defaultBlockState(), ModuleIssue.CLEAR, 0, 0, 0,
                ModuleNet.Ink.layout(new MachinePorts(PortStencil.TWIN,NORTH,0)));
        t.assertValueEqual(twin.outlets(CLOCKWISE_90), (1<<NORTH.ordinal()) | (1<<SOUTH.ordinal()),
                "Show both arms of a true splitter");
        var runner = new ModuleNet.Ink(0, HEAD_RUNNER.get().defaultBlockState(), ModuleIssue.CLEAR, 0, 0, 0,
                ModuleNet.Ink.layout(new MachinePorts(PortStencil.RUNNER,NORTH,0).with(POWER_OUT,DOWN)));
        t.assertValueEqual(runner.outlets(CLOCKWISE_90), 1 << DOWN.ordinal(), "Show power, not tailwater");
        var valve = new ModuleNet.Ink(0, SHUTTLE_VALVE.get().defaultBlockState(), ModuleIssue.CLEAR, 0, 0, 0,
                ModuleNet.Ink.layout(new MachinePorts(PortStencil.VALVE,NORTH,0)));
        t.assertValueEqual(valve.outlets(NONE), 0, "Do not invent a one-way arrow on a two-way valve");
        var assembly = new MachinePorts(PortStencil.ASSEMBLER,NORTH,0);
        var common = new ModuleNet.Ink(0,ARCANE_ASSEMBLER.get().defaultBlockState(),
                ModuleIssue.CLEAR,0,0,0,ModuleNet.Ink.layout(assembly));
        t.assertValueEqual(common.rolesOn(EAST,CLOCKWISE_180),(1<<MEDIUM.ordinal()) | (1<<POWER.ordinal()),
                "Multiple jobs on a shared side remain visible");
        var id = draft.ticket();
        var saved = browse(session,player,ModuleShelf.Command.KEEP,3,0,id);
        t.assertValueEqual(saved.result(), ModuleShelf.Result.KEPT, "File survey, not inventory");
        var entry = saved.at(3);
        t.assertTrue(entry != null && entry.name().equals("三号母线") && entry.cells()==4 && entry.width()==1
                && entry.depth()==4 && entry.rows().equals(List.of(1,1,1,1)) && entry.layout().gap()==7
                && entry.layout().repeat()==SOUTH && entry.layout().anchor()==32, "Thumbnail, gap, rotation and press anchor");
        long version = saved.revision();
        var stranger = worker(t, src.south(2).east(3));
        var hidden = browse(new ModuleSession(),stranger,ModuleShelf.Command.BROWSE,3,0,0);
        t.assertTrue(hidden.cards().isEmpty() && hidden.revision()==0, "No other player's drawings");
        var stale = browse(session,player,ModuleShelf.Command.ERASE,3,0,0);
        t.assertTrue(stale.result()==ModuleShelf.Result.CHANGED && stale.at(3)!=null, "Old index cannot erase");
        t.assertValueEqual(browse(session,player,ModuleShelf.Command.KEEP,5,0,id).result(),
                ModuleShelf.Result.CHANGED,"Old index cannot replace");
        t.assertValueEqual(browse(session,player,ModuleShelf.Command.KEEP,5,version,id+1).result(),
                ModuleShelf.Result.EXPIRED,"Must have the exact cut");
        var archive = ModuleArchive.shelf(player);
        var encoded = ModuleArchive.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,archive).getOrThrow();
        var loaded = ModuleArchive.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,encoded).getOrThrow();
        var reopened = loaded.get(3);
        t.assertTrue(reopened!=null && loaded.cards().equals(saved.cards())
                && reopened.drawing().parts.equals(group.parts) && reopened.drawing().bill.equals(group.bill),
                "Reload by block and role names, re-price with today's rules");
        var legacy = (net.minecraft.nbt.CompoundTag) encoded.copy();
        var pattern = legacy.getListOrEmpty("drawings").getCompoundOrEmpty(0).getCompoundOrEmpty("pattern");
        pattern.remove("anchor");
        var oldCard = ModuleArchive.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,legacy).getOrThrow().get(3);
        t.assertTrue(oldCard != null && oldCard.layout().anchor()==-1 && oldCard.drawing().parts.equals(group.parts),
                "Older files follow the first selection corner");
        var sparse = new ModuleDrawing(new ModuleSpan(4,0,0),group.parts);
        t.assertTrue(!loaded.replace(3,new ModuleArchive.Page("Outside",new ModuleShelf.Binding(1,7,SOUTH,1),group))
                && !loaded.replace(3,new ModuleArchive.Page("Air",new ModuleShelf.Binding(1,7,SOUTH,128),sparse))
                && loaded.get(3)==reopened && loaded.revision()==version,
                "An invalid anchor, even one inside the measured bounds, cannot replace a saved design");
        t.assertTrue(loaded.replace(3,new ModuleArchive.Page("NW",new ModuleShelf.Binding(1,7,SOUTH,0),sparse))
                && loaded.get(3).layout().anchor()==0,"Cell zero is a valid machine anchor");
        supply(player,group);
        var offer = command(session,player,2,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(offer.issue(),ModuleIssue.CLEAR,"First price");
        t.assertTrue(offer.cells().stream().allMatch(c -> c.layout()==0),"Repricing adds no socket data");
        var fetch = browse(session,player,ModuleShelf.Command.TAKE,3,version,0);
        var cut = fetch.plan();
        t.assertTrue(cut != null && cut.cells().contains(drawing), "Saved layouts keep port roles");
        t.assertTrue(fetch.result()==ModuleShelf.Result.TAKEN && cut != null && cut.ticket()!=id
                && cut.turns()==1 && cut.cells().size()==4 && cut.missing()==0, "New survey");
        var fresh = cut.ticket();
        t.assertValueEqual(serve(session,player,fresh,ModuleService.Job.RECOVER,0).result(),
                ModuleService.Result.REDRAW,"A filed stencil does not address another worksite");
        var blocked = command(session,player,3,ModuleNet.Action.BUILD,fresh,2,1,dst,dst);
        t.assertTrue(blocked.issue()==ModuleIssue.CHANGED && level.isEmptyBlock(dst)
                && new ModuleStock(player,group.bill).missing==0,"An old quote is not a purchase order");
        var quote = command(session,player,4,ModuleNet.Action.REVIEW,fresh,0,1,dst,dst);
        t.assertValueEqual(quote.issue(),ModuleIssue.CLEAR,"New price");
        var paid = command(session,player,5,ModuleNet.Action.BUILD,fresh,4,1,dst,dst);
        var ports = MachinePorts.resolve(level,dst.south(),level.getBlockState(dst.south()));
        var newSorter = (TransportBlockEntity)level.getBlockEntity(dst.south(2));
        var newBin = (Container)level.getBlockEntity(dst.south(3));
        t.assertTrue(paid.issue()==ModuleIssue.CLEAR && player.getInventory().isEmpty()
                && ports.side(FEED)==UP && ports.side(PRODUCT)==WEST && newSorter!=null
                && marker.equals(newSorter.filterKey()) && newSorter.parcelSize()==12
                && bin.getItem(0).getCount()==17 && newBin!=null && newBin.isEmpty(),"Only the filed layout is paid for");
        var read = reading(session,player,fresh,0).stations().getFirst();
        t.assertTrue(read.initial().stop()==ModuleBench.Stop.DRAWING && read.origin().stop()==ModuleBench.Stop.DRAWING,
                "Archived receipts cannot reveal a real source");
        var removed = browse(session,player,ModuleShelf.Command.ERASE,3,version,0);
        t.assertTrue(removed.result()==ModuleShelf.Result.ERASED && removed.cards().isEmpty()
                && !level.isEmptyBlock(dst) && !level.isEmptyBlock(src),"Deleting a file does not touch the world");
        System.out.println("MODULE/SHELF private=true rotated=1x4 receipt=paid old_quote=blocked source_ore=17 new_ore=0");
        t.succeed();
    }

    /// An arm outside the cut stays behind. Before the quote only the
    /// selected steel touches; afterwards the destination supplies the rest.
    /// Fold a working pair of sidings through 90 degrees. Only the
    /// calibration survives. A wagon and a load are not building stock.
    private static void yard(GameTestHelper t) {
        var l = t.getLevel();
        var here = new BlockPos(2,2,3);
        var there = new BlockPos(7,2,4);
        var a = t.absolutePos(here);
        var b = t.absolutePos(there);
        var p = worker(t,a.east(2).south(2));
        for (int k = -1; k <= 1; k++) {
            t.setBlock(here.east(k).below(), Blocks.STONE);
            t.setBlock(there.south(k).below(), Blocks.STONE);
        }
        t.setBlock(here, Blocks.DETECTOR_RAIL);
        t.setBlock(here.east(), Blocks.POWERED_RAIL);
        t.setBlock(here.west(), Blocks.RAIL);
        for (var side : List.of(NORTH,SOUTH)) {
            var stop = here.relative(side);
            var face = side.getOpposite();
            t.setBlock(stop, SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,face));
            t.setBlock(stop.above(), WAYSIDE_LOADER.get().defaultBlockState()
                    .setValue(WaysideLoaderBlock.FACING,face).setValue(WaysideLoaderBlock.RESERVE,side == NORTH ? 1 : 3));
            t.setBlock(stop.above(2), LOADING_YOKE.get().defaultBlockState().setValue(WaysideLoaderBlock.FACING,face));
            var terminal = (ShuttleDockEntity)l.getBlockEntity(a.relative(side));
            terminal.set(l,true,new ItemStack(side == NORTH ? Items.COPPER_NUGGET : Items.IRON_INGOT));
            if (side == SOUTH) for (int i=0; i<6; i++) terminal.set(l,false,ItemStack.EMPTY);
        }
        var session = new ModuleSession();
        var pin = a.north().west();
        var corner = a.south().east().above(2);
        var half = command(session,p,1,ModuleNet.Action.CAPTURE,0,0,0,pin,corner.north());
        t.assertValueEqual(half.issue(),ModuleIssue.SPLIT,"A single half of the coupled beam cannot be saved");
        var plan = ModuleDrawing.capture(p,pin,corner);
        t.assertTrue(plan.drawWatts == 1000 && plan.bill.size() == 6 && plan.parts.size() == 9,
                "Two 500 W terminals, two heads, two beams, ordinary/powered/detector rails");
        supply(p,plan);
        var capture = command(session,p,2,ModuleNet.Action.CAPTURE,0,0,0,pin,corner);
        t.assertValueEqual(capture.issue(),ModuleIssue.CLEAR,"Pay for physical track, not cargo");
        var dst = b.east().north();
        var id = capture.ticket();
        t.setBlock(there.above(2), Blocks.STONE);
        var low = command(session,p,3,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(low.issue(),ModuleIssue.RAIL_ROOM,"Crossbar clearance");
        t.setBlock(there.above(2), Blocks.AIR);
        var free = command(session,p,4,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(free.issue(),ModuleIssue.CLEAR,"Clear bay");
        t.setBlock(there.below(),Blocks.AIR);
        var noBed = command(session,p,5,ModuleNet.Action.BUILD,id,4,1,dst,dst);
        t.assertTrue(noBed.issue() != ModuleIssue.CLEAR && l.isEmptyBlock(b)
                && p.getInventory().countItem(Items.DETECTOR_RAIL)==1,"A vanished sleeper must veto the entire purchase");
        t.setBlock(there.below(),Blocks.STONE);
        p.setPos(Vec3.atBottomCenterOf(b.west(2).south(2)));
        var review = command(session,p,6,ModuleNet.Action.REVIEW,id,0,1,dst,dst);
        t.assertValueEqual(review.issue(),ModuleIssue.CLEAR,"Repaired bed");
        var made = command(session,p,7,ModuleNet.Action.BUILD,id,6,1,dst,dst);
        t.assertTrue(made.issue() == ModuleIssue.CLEAR && p.getInventory().isEmpty(),"Pay exactly once: "+made.issue());
        t.assertTrue(LoadingYokeBlock.coupled(l,b.east(),WEST)
                && l.getBlockState(b).getValue(net.minecraft.world.level.block.DetectorRailBlock.SHAPE)
                    == net.minecraft.world.level.block.state.properties.RailShape.NORTH_SOUTH
                && !l.getBlockState(b).getValue(net.minecraft.world.level.block.DetectorRailBlock.POWERED),
                "Straight, quiescent detector in the turned gauge");
        var ne = (ShuttleDockEntity)l.getBlockEntity(b.east());
        var sw = (ShuttleDockEntity)l.getBlockEntity(b.west());
        t.assertTrue(ne.ticket() == Items.COPPER_NUGGET && ne.limit() == 16 && sw.ticket() == Items.IRON_INGOT
                && sw.limit() == 0 && WaysideLoaderBlock.reserve(l.getBlockState(b.east().above())) == 8
                && WaysideLoaderBlock.reserve(l.getBlockState(b.west().above())) == 32
                && sw.badge().isEmpty() && sw.stowed() && ne.stowed(),"Calibrations without an outstanding visit");
        var built = command(session,p,8,ModuleNet.Action.CAPTURE,0,0,0,dst,b.west().south().above(2));
        t.assertValueEqual(built.issue(),ModuleIssue.CLEAR,"Turned yard can itself be surveyed");
        var train = new net.minecraft.world.entity.vehicle.minecart.MinecartChest(
                net.minecraft.world.entity.EntityTypes.CHEST_MINECART,l);
        train.setPos(Vec3.atBottomCenterOf(b).add(0,.08,0));
        t.assertTrue(l.addFreshEntity(train),"New train");
        var job = ModuleService.Job.RECOVER;
        t.assertValueEqual(serve(session,p,built.ticket(),job,0).result(),ModuleService.Result.BUSY,
                "Occupied track must not be pulled up under a wagon");
        train.discard();
        var take = serve(session,p,built.ticket(),job,0);
        t.assertValueEqual(take.result(),ModuleService.Result.READY,"Clear berth");
        var done = serve(session,p,built.ticket(),job,take.serial());
        t.assertTrue(done.result()==ModuleService.Result.DONE && done.count()==9
                && p.getInventory().countItem(Items.DETECTOR_RAIL)==1
                && p.getInventory().countItem(LOADING_YOKE_ITEM.get())==2
                && p.getInventory().countItem(Items.COPPER_NUGGET)==0,"No copied goods, no dropped rails");
        t.succeed();
    }

    private static void points(GameTestHelper t) {
        var l = t.getLevel();
        var here = new BlockPos(2,2,4);
        var there = new BlockPos(7,2,4);
        var a = t.absolutePos(here);
        var b = t.absolutePos(there);
        var p = worker(t,a.east(2).south(2));
        for (var tile : List.of(here, there))
            for (int z = -1; z <= 1; z++) for (int x=-1;x<=1;x++)
                t.setBlock(tile.offset(x,-1,z), Blocks.STONE);
        var rail = Blocks.RAIL.defaultBlockState();
        t.setBlock(here.south(),POINT_STAND.get().defaultBlockState().setValue(PointStandBlock.FACING,NORTH));
        t.setBlock(here.north(),rail);
        t.setBlock(here,rail);
        t.setBlock(here.west(),rail);
        t.setBlock(here.east(),rail);
        // Vanilla's isolated fourth rail can keep its default north/south
        // shape until a train line extends it. Set both short arms explicitly.
        var arms = rail.setValue(net.minecraft.world.level.block.RailBlock.SHAPE,
                net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST);
        t.setBlock(here.east(),arms);
        t.setBlock(here.west(),arms);
        var stand = (PointStandEntity)l.getBlockEntity(a.south());
        stand.set(l,true,new ItemStack(Items.COAL, 12));
        stand.set(l,false,ItemStack.EMPTY);
        var origin = a.west().north();
        var end = a.east().south();
        var plan = ModuleDrawing.capture(p,origin,end);
        supply(p,plan);
        var id = new ModuleSession();
        var cut = command(id,p,1,ModuleNet.Action.CAPTURE,0,0,0,origin,end);
        t.assertValueEqual(cut.issue(), ModuleIssue.CLEAR, "Point and arms in the drawing");
        p.setPos(Vec3.atBottomCenterOf(b.west(2).south(2)));
        var dst = b.west().south();
        var review = command(id,p,2,ModuleNet.Action.REVIEW,cut.ticket(),0,3,dst,dst);
        t.assertValueEqual(review.issue(),ModuleIssue.CLEAR,"A turned flat T");
        var made = command(id,p,3,ModuleNet.Action.BUILD,cut.ticket(),2,3,dst,dst);
        t.assertTrue(made.issue()==ModuleIssue.CLEAR && p.getInventory().isEmpty(),"One selector and four tracks");
        var copy = (PointStandEntity)l.getBlockEntity(b.east());
        t.assertTrue(copy.control()==1 && copy.ticket()==Items.COAL && copy.stowed()
                && l.getBlockState(b.east()).getValue(PointStandBlock.FACING)==WEST,
                "Alternation and optional filter; no approaching train");
        copy.advance(l);
        t.assertFalse(l.getBlockState(b.east()).getValue(PointStandBlock.ALARM),"Converted switch fits the rotated T");
        t.succeed();
    }

    private static void excursion(GameTestHelper t) {
        var l = t.getLevel();
        var here = new BlockPos(2,2,3);
        var there = new BlockPos(7,2,3);
        var a = t.absolutePos(here);
        var b = t.absolutePos(there);
        var p = worker(t,a.east(2).south(2));
        t.setBlock(here.below(),Blocks.STONE);
        t.setBlock(here.east(),Blocks.STONE);
        t.setBlock(here.west().below(),Blocks.STONE);
        t.setBlock(here.east().south(),Blocks.STONE);
        t.setBlock(here.west(),Blocks.RAIL);
        t.setBlock(here,Blocks.POWERED_RAIL);
        t.setBlock(here.east().above(),Blocks.RAIL);
        t.setBlock(here.east().south().above(),Blocks.RAIL);
        var src = a.west();
        var corner = a.east().above().south();
        var plan = ModuleDrawing.capture(p,src,corner);
        supply(p,plan);
        var id = new ModuleSession();
        var cut = command(id,p,1,ModuleNet.Action.CAPTURE,0,0,0,src,corner);
        t.assertTrue(cut.issue()==ModuleIssue.CLEAR && plan.parts.size()==4,"Do not buy terrain");
        var pin = b.north();
        t.setBlock(there.below(), Blocks.STONE);
        t.setBlock(there.south(), Blocks.STONE);
        t.setBlock(there.north().below(), Blocks.STONE);
        t.setBlock(there.south().west(), Blocks.STONE);
        p.setPos(Vec3.atBottomCenterOf(b.east().south(2)));
        var preview = command(id,p,2,ModuleNet.Action.REVIEW,cut.ticket(),0,1,pin,pin);
        t.assertValueEqual(preview.issue(),ModuleIssue.CLEAR,"Adjacent sleepers under high turn");
        var made = command(id,p,3,ModuleNet.Action.BUILD,cut.ticket(),2,1,pin,pin);
        t.assertTrue(made.issue()==ModuleIssue.CLEAR && p.getInventory().isEmpty(),"Turned incline paid");
        var shape = net.minecraft.world.level.block.state.properties.RailShape.ASCENDING_SOUTH;
        t.assertValueEqual(l.getBlockState(b).getValue(net.minecraft.world.level.block.PoweredRailBlock.SHAPE),
                shape,"Straight powered incline rotates with the upper bend");
        for(var cell:preview.cells()){
            var actual=l.getBlockState(pin.offset(cell.offset(preview.span(),CLOCKWISE_90)));
            t.assertTrue(RailModules.track(actual) && new RailModules().shell(actual)==cell.shape(),
                    "Track deviated from preview at "+cell.key()+" -> "+actual+" expected "+cell.shape());
        }
        t.succeed();
    }

    private static void girder(GameTestHelper t) {
        var origin = new BlockPos(2,2,2);
        var pin = new BlockPos(7,2,4);
        var src = t.absolutePos(origin);
        var dst = t.absolutePos(pin);
        var worker = worker(t,src.east(2));
        var joist = GALLERY_TRUSS.get().defaultBlockState()
                .setValue(GalleryTrussBlock.AXIS, net.minecraft.core.Direction.Axis.X);
        t.setBlock(origin, PIER_COLUMN.get());
        t.setBlock(origin.above(), PIER_COLUMN.get());
        t.setBlock(origin.above().east(), joist);
        t.setBlock(origin.above().west(), joist); // outside the source
        for (int i=0; i<3; i++) t.setBlock(origin.south().east(i), GUARD_RAIL.get());
        var end = src.east().south().above();
        supply(worker,ModuleDrawing.capture(worker,src,end));
        var session = new ModuleSession();
        var cut = command(session,worker,1,ModuleNet.Action.CAPTURE,0,0,0,src,end);
        t.assertTrue(cut.issue() == ModuleIssue.CLEAR && cut.cells().size() == 5, "Two posts, a joist and two rails");
        var east = net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST;
        var west = net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST;
        var joint = cut.cells().stream().filter(i -> i.key() == cut.span().pack(0,1,0)).findFirst().orElseThrow();
        var endRail = cut.cells().stream().filter(i -> i.key() == cut.span().pack(1,0,1)).findFirst().orElseThrow();
        t.assertTrue(joint.shape().getValue(east) && !joint.shape().getValue(west)
                && !endRail.shape().getValue(east) && endRail.shape().getValue(west), "No outside sleeve on a cut");
        var first = command(session,worker,2,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        t.assertValueEqual(first.issue(),ModuleIssue.CLEAR,"Empty bay");
        for (var cell : first.cells()) {
            var raw = cut.cells().stream().filter(i -> i.key() == cell.key()).findFirst().orElseThrow();
            t.assertTrue(cell.shape() == raw.shape().rotate(CLOCKWISE_90),"The first quote must not move a bracket");
        }
        t.setBlock(pin.north().above(),joist.rotate(CLOCKWISE_90));
        t.setBlock(pin.north().west(),GUARD_RAIL.get());
        var quote = command(session,worker,3,ModuleNet.Action.REVIEW,cut.ticket(),0,1,dst,dst);
        int changed = 0;
        for (var cell : quote.cells()) {
            var before = first.cells().stream().filter(i -> i.key() == cell.key()).findFirst().orElseThrow();
            if (cell.shape() != before.shape()) changed++;
            t.assertTrue(t.getLevel().isEmptyBlock(dst.offset(cell.offset(quote.span(),CLOCKWISE_90))),"Preview wrote a block");
        }
        t.assertTrue(changed == 2 && quote.parts().equals(first.parts()),"Join only the existing beam and rail for free");
        var build = command(session,worker,4,ModuleNet.Action.BUILD,cut.ticket(),3,1,dst,dst);
        t.assertTrue(build.issue() == ModuleIssue.CLEAR && worker.getInventory().isEmpty(),"Pay once for five pieces");
        for (var cell : quote.cells())
            t.assertTrue(cell.shape() == t.getLevel().getBlockState(dst.offset(cell.offset(quote.span(),CLOCKWISE_90))),
                    "The stacked post and both brace joints must match the preview after placement");
        t.succeed();
    }

    private static void turn(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var to = new BlockPos(7, 2, 2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t, src.south(2).east(2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST).setValue(TransportBlock.UPGRADED, true);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST)
                .setValue(MechanicalPressBlock.UPGRADED, true).setValue(MechanicalPressBlock.PROGRESS, 5);
        var split = SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(from, belt);
        t.setBlock(from.east(), press);
        t.setBlock(from.east(2), split);
        t.setBlock(from.east(3), Blocks.BARREL);
        t.setBlock(from.east().above(2), CRANE_RAIL.get());
        t.setBlock(to.south().above(2), CRANE_RAIL.get());
        var marker = BuiltInRegistries.ITEM.getKey(Items.COPPER_INGOT);
        var old = (TransportBlockEntity)level.getBlockEntity(src.east(2));
        t.assertTrue(old != null && old.restoreFilter(marker, 12), "Source parcel label");
        var bin = (Container)level.getBlockEntity(src.east(3));
        bin.setItem(0, new ItemStack(Items.COPPER_INGOT, 17));
        var wiring = MachinePorts.resolve(level, src.east(), press).with(FEED, UP).with(PRODUCT, SOUTH);
        t.assertTrue(wiring.write(level, src.east(), press), "Explicit two-face press");
        var group = ModuleDrawing.capture(player, src, src.east(3));
        t.assertValueEqual(group.parts.size(), 4, "The occupied deck, not the rail above");
        t.assertValueEqual(group.bill.size(), 6, "Four shells, one piece of moon steel and one belt drive");
        t.assertTrue(group.bill.stream().noneMatch(c -> c.item() == Items.COPPER_INGOT), "No fake purchase of stock");
        var check = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(check.issue, ModuleIssue.STOCK, "Missing shell or upgrade must hold the whole build");
        t.assertValueEqual(check.stock.missing, 6, "Short parts including paid upgrades");
        t.assertTrue(level.getBlockState(dst).isAir(), "A quote never writes");
        supply(player, group);
        var first = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(first.issue, ModuleIssue.CLEAR, "Open site");
        t.setBlock(to.south(3), Blocks.BRICKS);
        boolean refused = false;
        try { first.build(); } catch (ModuleDrawing.Refused denied) { refused = true; }
        t.assertTrue(refused && level.getBlockState(dst.south(3)).is(Blocks.BRICKS), "Do not overwrite a late obstruction");
        for (int i = 0; i < 3; i++) t.assertTrue(level.isEmptyBlock(dst.south(i))
                && level.getBlockEntity(dst.south(i)) == null, "No unpaid shell, entity or cargo left behind");
        t.assertValueEqual(new ModuleStock(player, group.bill).missing, 0, "No partial withdrawal");
        t.setBlock(to.south(3), Blocks.AIR);
        var plan = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        plan.build();
        t.assertTrue(player.getInventory().isEmpty(), "Paid exactly once");
        t.assertValueEqual(level.getBlockState(dst), belt.setValue(TransportBlock.FACING, SOUTH), "Southbound fast belt");
        var moved = level.getBlockState(dst.south());
        t.assertTrue(moved.is(MECHANICAL_PRESS.get()) && moved.getValue(MechanicalPressBlock.FACING) == SOUTH
                && moved.getValue(MechanicalPressBlock.UPGRADED)
                && moved.getValue(MechanicalPressBlock.PROGRESS) == 0, "Copy the upgrade, not a half-made plate");
        var newPorts = MachinePorts.resolve(level, dst.south(), moved);
        t.assertTrue(newPorts.side(FEED) == UP && newPorts.side(PRODUCT) == WEST, "Custom ports turn with the machine");
        var fresh = (TransportBlockEntity)level.getBlockEntity(dst.south(2));
        t.assertTrue(fresh != null && marker.equals(fresh.filterKey()) && fresh.parcelSize() == 12
                && fresh.cargo().isEmpty(), "Exact bundle filter without cargo");
        var copy = (Container)level.getBlockEntity(dst.south(3));
        t.assertTrue(copy != null && copy.isEmpty() && bin.getItem(0).getCount() == 17, "No stock in the replica");
        t.assertTrue(level.getBlockState(src.east()) == press && level.getBlockState(dst.south().above(2)).is(CRANE_RAIL.get()),
                "Source and overhead left intact");
        var motor = ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, NORTH);
        t.setBlock(from.south(4), motor);
        var drive = ModuleDrawing.capture(player, src.south(4), src.south(4));
        var rear = to.south(4).west();
        t.setBlock(rear, motor.setValue(ElectricMotorBlock.FACING, WEST));
        var facing = new ModulePlacement(player, drive, dst.south(4), CLOCKWISE_90).marks.getFirst();
        t.assertTrue(facing.pending() == ModuleRule.bit(WEST) && facing.joined() == 0,
                "Touching motor inputs are not a power connection");
        t.setBlock(rear, POWER_CABLE.get());
        var wired = new ModulePlacement(player, drive, dst.south(4), CLOCKWISE_90).marks.getFirst();
        t.assertTrue(wired.pending() == 0 && wired.joined() == ModuleRule.bit(WEST),
                "The fixed motor inlet meets the wire after a quarter turn");
        t.setBlock(rear, FLYWHEEL_STARTER.get().defaultBlockState().setValue(FlywheelStarterBlock.FACING, EAST));
        var axle = new ModulePlacement(player, drive, dst.south(4), CLOCKWISE_90).marks.getFirst();
        t.assertTrue(axle.joined() == ModuleRule.bit(WEST), "The starter's nose also supplies the motor");

        var store = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,NORTH);
        t.setBlock(from.south(4), store);
        var battery = ModuleDrawing.capture(player, src.south(4), src.south(4));
        var generator = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);
        var nose = to.south(4).east();
        t.setBlock(rear, motor.setValue(ElectricMotorBlock.FACING, WEST));
        t.setBlock(nose, generator.setValue(SteamGeneratorBlock.FACING, WEST));
        var swapped = new ModulePlacement(player, battery, dst.south(4), CLOCKWISE_90).marks.getFirst();
        t.assertTrue(swapped.joined() == 0 && swapped.pending() == (ModuleRule.bit(EAST) | ModuleRule.bit(WEST)),
                "An input facing another input and a source facing another source both stay open");
        t.setBlock(rear, generator);
        t.setBlock(nose, motor.setValue(ElectricMotorBlock.FACING, EAST));
        var useful = new ModulePlacement(player, battery, dst.south(4), CLOCKWISE_90).marks.getFirst();
        t.assertTrue(useful.pending() == 0 && useful.joined() == (ModuleRule.bit(EAST) | ModuleRule.bit(WEST)),
                "Rotated battery receives on the west and supplies to the east");
        t.setBlock(rear, store.setValue(PowerAccumulatorBlock.FACING, EAST));
        t.setBlock(nose, store.setValue(PowerAccumulatorBlock.FACING, EAST));
        t.assertTrue(new ModulePlacement(player, battery, dst.south(4), CLOCKWISE_90).marks.getFirst().joined() == 0,
                "Storage cannot charge another storage unit directly");
        var yoke = SUPPLY_YOKE.get().defaultBlockState();
        t.setBlock(rear, yoke.setValue(SupplyYokeBlock.FACING, EAST));
        t.setBlock(nose, yoke.setValue(SupplyYokeBlock.FACING, NORTH));
        t.assertTrue(new ModulePlacement(player, battery, dst.south(4), CLOCKWISE_90).marks.getFirst().pending() == 0,
                "Yoke nose feeds the inlet, shoulder takes the output");
        t.setBlock(rear, yoke.setValue(SupplyYokeBlock.FACING,NORTH));
        t.setBlock(nose, yoke.setValue(SupplyYokeBlock.FACING,WEST));
        t.assertTrue(new ModulePlacement(player, battery, dst.south(4), CLOCKWISE_90).marks.getFirst().joined() == 0,
                "Yokes do not accept reverse flow");

        // An unquoted sketch has two wires and a motor. The third wire sits
        // outside the cut; it is a future connection, not a connected sleeve.
        var origin = from.south(4).east();
        for (int x = 0; x < 3; x++) t.setBlock(origin.east(x), POWER_CABLE.get());
        t.setBlock(origin.south(), motor.setValue(ElectricMotorBlock.FACING, SOUTH));
        var start = t.absolutePos(origin);
        var drawing = command(new ModuleSession(), player, 1, ModuleNet.Action.CAPTURE, 0, 0, 0,
                start, start.east().south());
        t.assertTrue(drawing.issue() == ModuleIssue.CLEAR && drawing.cells().size() == 3, "Cable sketch");
        var elbow = drawing.cells().stream().filter(cell -> cell.key() == 0).findFirst().orElseThrow();
        var cut = drawing.cells().stream().filter(cell -> cell.pending() == ModuleRule.bit(EAST)).findFirst().orElseThrow();
        var turned = elbow.shape().rotate(CLOCKWISE_90);
        t.assertTrue(PowerCableBlock.joined(turned, SOUTH) && PowerCableBlock.joined(turned, WEST)
                && !PowerCableBlock.joined(turned, NORTH) && !PowerCableBlock.joined(turned, EAST)
                && PowerCableBlock.joined(cut.shape(), WEST) && !PowerCableBlock.joined(cut.shape(), EAST)
                && cut.joined() == 0, "Rotate the two internal sleeves but never claim an unquoted outside connection");
        System.out.println("MODULE/TURN shells=4 charged=6 source_ore=17 new_ore=0 rail=kept parcel=12");
        t.succeed();
    }

    private static void floor(GameTestHelper t) {
        var level = t.getLevel();
        var feet = new BlockPos(1, 2, 1);
        var start = t.absolutePos(feet);
        var to = new BlockPos(7, 2, 7);
        var dst = t.absolutePos(to);
        var actor = worker(t, start);
        var state = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(feet.east(), state);
        var drawing = ModuleDrawing.capture(actor, start.east(), start.east());
        supply(actor, drawing);
        t.assertFalse(MachinePorts.permitted(actor, level, dst), "Normal reach is shorter than the workshop");
        t.assertValueEqual(new ModulePlacement(actor, drawing, dst, NONE).issue, ModuleIssue.RANGE, "No remote build tool");

        // Three hairpins. The end tile is exactly 24 steps from the worker;
        // its visually closer western neighbour is 25 steps away.
        for (int z = 1; z <= 7; z += 2) {
            for (int x = 1; x <= 7; x++) t.setBlock(new BlockPos(x, 1, z), MILL_FLOOR.get());
        }
        t.setBlock(new BlockPos(7, 1, 2), INSET_LAMP.get());
        var gap = new BlockPos(1, 1, 4);
        t.setBlock(gap, BAY_PANEL.get());
        t.setBlock(new BlockPos(7, 1, 6), SERVICE_DECK.get());
        var datum = new ModuleDatum(actor);
        t.assertTrue(datum.reaches(dst) && datum.reaches(dst.above(5)), "Six levels above connected flooring");
        t.assertFalse(datum.reaches(dst.west()) || datum.reaches(dst.above(6)), "No shortcuts or vertical spill");
        t.assertFalse(MachinePorts.permitted(actor, level, dst), "Building must not extend machine access");
        t.setBlock(to.below(), POWER_CABLE.get());
        t.assertTrue(new ModuleDatum(actor).reaches(dst), "Cable well borders a structural tile");
        t.setBlock(to.below(), MILL_FLOOR.get());
        var clear = new ModulePlacement(actor, drawing, dst, CLOCKWISE_90);
        t.assertValueEqual(clear.issue, ModuleIssue.CLEAR, "Connected workshop");
        t.setBlock(gap, POWER_CABLE.get());
        t.assertFalse(new ModuleDatum(actor).reaches(dst), "A cable cannot bridge the two wings");
        boolean interrupted = false;
        try {
            clear.build();
        } catch (ModuleDrawing.Refused expected) {
            interrupted = true;
        }
        t.assertTrue(interrupted && level.isEmptyBlock(dst) && actor.getInventory().getItem(9).getCount() == 1,
                "Removing a bridge before payment invalidates the estimate");
        t.setBlock(gap, SERVICE_DECK.get());
        new ModulePlacement(actor, drawing, dst, CLOCKWISE_90).build();
        t.assertTrue(level.getBlockState(dst).getValue(TransportBlock.FACING) == SOUTH
                && actor.getInventory().getItem(9).isEmpty(), "Reconnect and pay once");
        System.out.println("MODULE/FLOOR steps=24 height=6 rejected=25 cable=no-bridge broken_link=unpaid");
        t.succeed();
    }

    /// Start at the high / far corner. A failed slice leaves the full plan
    /// usable. A successful one must reevaluate both sites, not delete rows.
    private static void section(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var src = t.absolutePos(from);
        var dest = src.south(3);
        var roof = src.east(2).above(2);
        var actor = worker(t,src.east().south());
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        for (int i=0;i<3;i++) t.setBlock(from.east(i),belt);
        t.setBlock(from.east().above(2),CRANE_RAIL.get());
        t.setBlock(from.south(3).east().above(2),CRANE_RAIL.get());
        var session = new ModuleSession();
        var cut = ModuleNet.Action.CAPTURE;
        var review = ModuleNet.Action.REVIEW;
        var book = command(session,actor,1,cut,0,0,0,roof,src);
        var id = book.ticket();
        t.assertTrue(book.issue() == ModuleIssue.CLEAR && book.cells().size() == 4 && book.span().y() == -2,
                "Measure tracks and floor from negative offsets");
        var middle = command(session,actor,2,cut,id,0,0,roof.below(),src.above());
        t.assertValueEqual(middle.issue(),ModuleIssue.EMPTY,"The intermediate floor contains no devices");
        var shifted = command(session,actor,3,cut,id,0,0,roof.below(2).east(),src);
        t.assertValueEqual(shifted.issue(),ModuleIssue.SIZE,"A height edit may not move a corner horizontally");
        var reversed = command(session,actor,4,cut,id,0,0,roof.below(2),src.above(2));
        t.assertValueEqual(reversed.issue(),ModuleIssue.SIZE,"A height edit may not invert the pivot");
        var stale = command(session,actor,5,cut,id+1,0,0,roof.below(2),src);
        t.assertValueEqual(stale.issue(),ModuleIssue.EXPIRED,"Do not edit a different survey");
        var full = command(session,actor,6,review,id,0,2,dest.above(2),dest.above(2));
        t.assertTrue(full.cells().size() == 4 && full.cells().stream().anyMatch(c -> c.issue() == ModuleIssue.OBSTRUCTED),
                "Old drawing intact; its track hits an occupied cell");
        // This change came after the first measurement.
        t.setBlock(from.east(2), belt.setValue(TransportBlock.FACING,NORTH));
        var floor = command(session,actor,7,cut,id,0,0,roof.below(2),src);
        t.assertTrue(floor.issue() == ModuleIssue.CLEAR && floor.ticket()!=id && floor.span().height()==1
                && floor.cells().size()==3 && floor.parts().size()==1 && floor.parts().getFirst().count()==3,
                "Ground-only survey has a fresh ticket and a shorter bill");
        t.assertValueEqual(command(session,actor,8,review,id,0,2,dest,dest).issue(), ModuleIssue.EXPIRED,
                "A successful change replaces the old ticket");
        actor.getInventory().setItem(9,new ItemStack(BELT_ITEM.get(),3));
        var proof = command(session,actor,9,review,floor.ticket(),0,2,dest,dest);
        t.assertValueEqual(proof.issue(),ModuleIssue.CLEAR,"Only the ground unit fits");
        var build = command(session,actor,10,ModuleNet.Action.BUILD,floor.ticket(),9,2,dest,dest);
        t.assertTrue(build.issue()==ModuleIssue.CLEAR && actor.getInventory().getItem(9).isEmpty()
                && level.getBlockState(dest).getValue(TransportBlock.FACING)==SOUTH
                && level.getBlockState(dest.east().above(2)).is(CRANE_RAIL.get())
                && level.getBlockState(src.east().above(2)).is(CRANE_RAIL.get()),
                "New facing reflects current equipment, both overhead rails remain");
        t.assertValueEqual(command(session,actor,11,cut,floor.ticket(),0,0,roof.below(2),src).issue(),
                ModuleIssue.REFUSED,"Never detach a paid run from its original bill");
        System.out.println("MODULE/SECTION downward=4 empty=kept shifted=kept reread=3 rejected=old paid=3 rails=2");
        t.succeed();
    }

    private static void edge(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var to = new BlockPos(6, 2, 2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t, src.east(2).south(2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(from, belt);
        var lab = ELECTROLYSIS_CELL.get().defaultBlockState().setValue(ElectricWorkshopBlock.FACING, EAST)
                .setValue(ElectricWorkshopBlock.RECIPE, 3);
        t.setBlock(from.east(), lab);
        var group = ModuleDrawing.capture(player, src, src.east());
        supply(player, group);
        t.setBlock(to.east(), belt.setValue(TransportBlock.FACING, WEST));
        var clash = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(clash.issue, ModuleIssue.CROSSED, "An unsurveyed side feed cannot merge silently");
        t.assertTrue((clash.marks.getFirst().conflict() & ModuleRule.bit(EAST)) != 0, "Flag the exact side");
        t.setBlock(to.east(), Blocks.AIR);
        t.setBlock(to.north(), belt.setValue(TransportBlock.FACING, SOUTH));
        var clear = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(clear.issue, ModuleIssue.CLEAR, "Existing supply reaches the real inlet");
        t.assertTrue((clear.marks.getFirst().joined() & ModuleRule.bit(NORTH)) != 0, "Show the join, not a warning");
        clear.build();
        var state = level.getBlockState(dst.south());
        t.assertTrue(state.is(ELECTROLYSIS_CELL.get()) && state.getValue(ElectricWorkshopBlock.RECIPE) == 3
                && state.getValue(ElectricWorkshopBlock.FACING) == SOUTH, "Keep recipe settings");
        t.assertValueEqual(ProcessBuffer.water(level, dst.south()), 0, "No borrowed process water");
        t.assertTrue(!group.rated.isEmpty() && group.drawWatts > 0, "Nameplate estimate independent of real transfers");
        System.out.println("MODULE/SEAM rejected_side=E accepted_inlet=N recipe=3 nameplate=" + group.drawWatts);
        t.succeed();
    }
}
