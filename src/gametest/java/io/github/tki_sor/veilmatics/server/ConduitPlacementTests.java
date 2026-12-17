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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import net.neoforged.neoforge.event.level.BlockEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ConduitPlacementTests {
    private static final Identifier RUN = id("conduit_run_payment");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION,r -> r.register(RUN,ConduitPlacementTests::run));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(RUN);
        var test = new TestData<>(env,id("workshop_test"),120,0,true);
        event.registerTest(RUN,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,RUN),test));
    }

    private static FakePlayer denied;
    private static int refused;
    @SubscribeEvent public static void veto(BlockEvent.EntityPlaceEvent event) {
        if (denied != null && event.getEntity() == denied) {
            refused++;
            event.setCanceled(true);
        }
    }

    private static void run(GameTestHelper t) {
        var l = t.getLevel();
        var p = t.absolutePos(new BlockPos(2,3,4));
        var worker = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"splicer"));
        worker.setPos(Vec3.atBottomCenterOf(p.east(2).south(2).below()));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        var inv = worker.getInventory();
        inv.setItem(0,new ItemStack(POWER_CABLE_ITEM.get(),10));
        var path = new ArrayList<BlockPos>();
        for (int i=0; i<5; i++) path.add(p.east(i));
        t.assertFalse(worker.hasInfiniteMaterials(),"requires survival");
        refused=0;
        try {
            denied=worker;
            t.assertFalse(Conduits.lay(worker,path,Kind.CABLE,EAST,-1),"protections must veto the entire run");
        } finally { denied=null; }
        t.assertTrue(refused>0 && inv.countItem(POWER_CABLE_ITEM.get())==10,"veto before payment");
        for (var q:path) t.assertTrue(l.isEmptyBlock(q) && l.getBlockEntity(q)==null,"no shell on denial");
        t.assertTrue(Conduits.lay(worker,path,Kind.CABLE,EAST,-1),"install first run");
        var row=Conduits.at(l,p);
        t.assertTrue(row.size()==1 && row.getFirst().x()==8 && row.getFirst().y()==8 && row.getFirst().z()==8,
                "auto centres the first run");
        try {
            denied=worker;
            t.assertFalse(Conduits.lay(worker,path,Kind.CABLE,EAST,-1),"occupied frames require permission too");
        } finally { denied=null; }
        t.assertTrue(refused>=2 && inv.countItem(POWER_CABLE_ITEM.get())==5,"second objection still free");
        for (var q:path) t.assertTrue(row.equals(Conduits.at(l,q)),"do not hot-swap a paid line on veto");
        t.assertTrue(Conduits.lay(worker,path,Kind.CABLE,EAST,-1),"repeat automatic drag adds a parallel line");
        t.assertTrue(inv.countItem(POWER_CABLE_ITEM.get())==0,"pay ten wires, not ten shells");
        var parallel=Conduits.at(l,p);
        t.assertTrue(parallel.size()==2 && parallel.getFirst().equals(row.getFirst()),"preserve existing anchor");
        for (var q:path) t.assertTrue(parallel.equals(Conduits.at(l,q)),"fixed offset along whole drag");
        for (var cord:parallel) t.assertTrue(LoomLinks.mate(l,p,cord,EAST)==cord.id(),"separate links");
        inv.setItem(0,new ItemStack(FLUID_PIPE_ITEM.get(),4));
        t.assertFalse(Conduits.lay(worker,path,Kind.WATER,EAST,-1),"do not install an unpaid tail");
        for (var q:path) t.assertTrue(parallel.equals(Conduits.at(l,q)),"no dripping leftovers");
        inv.setItem(0,new ItemStack(FLUID_PIPE_ITEM.get(),5));
        t.assertTrue(Conduits.lay(worker,path,Kind.WATER,EAST,-1),"share five frames with a wet service");
        for (var q:path) t.assertTrue(Conduits.at(l,q).size()==3,"three channels on each site");
        t.assertTrue(inv.countItem(FLUID_PIPE_ITEM.get())==0,"pay third service");
        var legacy=p.north(3);
        l.setBlockAndUpdate(legacy,POWER_CABLE.get().defaultBlockState());
        var cord = new LoomPart(12,Kind.CABLE,3,13,3,LoomPart.bit(EAST)|LoomPart.bit(WEST),0,63,63,true);
        var fit = Conduits.form(List.of(cord),cord,face -> face==EAST ? Conduits.preview(l,legacy) : List.of());
        var end = fit.legs().stream().filter(leg -> leg.last() && leg.socket()==EAST).findFirst().orElseThrow();
        t.assertTrue(end.to().equals(new Vec3(16,8,8)),"new fitting must return to a conventional centre");
        var sideRack=legacy.west();
        var tail=new LoomPart(19,Kind.WATER,8,3,13,LoomPart.bit(EAST)|LoomPart.bit(WEST),0,63,63,true);
        t.assertTrue(Conduits.set(l,sideRack,List.of(cord,tail),false),"two services ahead of a legacy centre socket");
        var faceRow=Conduits.at(l,sideRack);
        var realFace=RackGauge.copy(l,sideRack,faceRow,EAST);
        t.assertTrue(realFace!=null && realFace.project(EAST).getFirst().y()==8
                && realFace.project(EAST).getFirst().z()==8,"copy the visible centre socket, not its high rail");
        t.assertTrue(realFace.project(EAST).get(1).y()==3 && realFace.project(EAST).get(1).z()==13,
                "second independent service must not move with the bent cable");
        var join=p.south(2);
        worker.setPos(Vec3.atBottomCenterOf(join.south()));
        inv.setItem(0,new ItemStack(FLUID_PIPE_ITEM.get(),3));
        for (var spot:List.of(join,join.east())) {
            t.assertTrue(Conduits.lay(worker,List.of(spot),Kind.WATER,NORTH,-1),"install north-south section");
        }
        var span=List.of(join,join.east());
        var splice=Conduits.route(l,span,Kind.WATER,EAST,4);
        t.assertTrue(splice.size()==2 && splice.stream().allMatch(v->v.id()>0)
                && !Conduits.at(l,join).contains(splice.getFirst()),"two existing fittings gain a lateral outlet");
        t.assertTrue(Conduits.lay(worker,span,Kind.WATER,EAST,4),"join the installed pipes at no material cost");
        t.assertTrue(inv.countItem(FLUID_PIPE_ITEM.get())==1 && Conduits.at(l,join).getFirst().open(EAST)
                && Conduits.at(l,join.east()).getFirst().open(WEST),"reused pipe and actual reciprocal connections");
        t.assertFalse(Conduits.lay(worker,span,Kind.WATER,EAST,4),"repeating the same refit does nothing");
        harness(t,worker);
        t.succeed();
    }

    private static void harness(GameTestHelper t, FakePlayer player) {
        var level = t.getLevel();
        var start = t.absolutePos(new BlockPos(1,2,7));
        var trench = new ArrayList<BlockPos>();
        for (int i=0; i<=9; i++) trench.add(start.east(i));
        for (int i=1; i<=5; i++) trench.add(start.east(9).north(i));
        for (int i=9; i>=1; i--) trench.add(start.east(i).north(5).above());
        for (var pos : trench) level.setBlockAndUpdate(pos.atY(start.getY()-1),MILL_FLOOR.get().defaultBlockState());
        level.setBlockAndUpdate(start.south().below(),MILL_FLOOR.get().defaultBlockState());
        player.setPos(Vec3.atBottomCenterOf(start.south()));
        int back = LoomPart.bit(WEST), forward = LoomPart.bit(EAST), axis = back | forward;
        var pattern = List.of(
                new LoomPart(27,Kind.WATER,8,3,3,axis,0,63^forward,63^back,true),
                new LoomPart(5,Kind.CABLE,8,3,8,axis,0,63,63,true),
                new LoomPart(6,Kind.STEAM,8,3,13,axis,0,63^back,63^forward,true),
                new LoomPart(18,Kind.CABLE,8,13,8,axis,0,63,63,true));
        t.assertTrue(Conduits.set(level,start,pattern,false),"start with a paid workshop cross-section");
        var plan = LoomHarness.quote(level,trench,Kind.CABLE);
        t.assertTrue(plan != null && plan.clash()<0,"need one viable rack quote, obstruction="
                +(plan == null ? "null" : plan.clash()));
        var inv = player.getInventory();
        int size = trench.size()-1;
        inv.setItem(0,new ItemStack(POWER_CABLE_ITEM.get(),2*size));
        inv.setItem(1,new ItemStack(FLUID_PIPE_ITEM.get(),size));
        inv.setItem(2,new ItemStack(STEAM_DUCT_ITEM.get(),size-1));
        inv.setItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND,new ItemStack(POWER_PROBE.get()));
        t.assertFalse(LoomRoute.pull(player,trench,Kind.CABLE,plan.stamp()),"short one return duct");
        inv.setItem(2,new ItemStack(STEAM_DUCT_ITEM.get(),size));
        t.assertFalse(LoomRoute.pull(player,trench,Kind.CABLE,plan.stamp()+1),"stale bundle");
        refused=0;
        try {
            denied=player;
            t.assertFalse(LoomRoute.pull(player,trench,Kind.CABLE,plan.stamp()),"denied bundle");
        } finally { denied=null; }
        t.assertTrue(refused==1,"reaches across real floor tiles");
        t.assertTrue(inv.countItem(POWER_CABLE_ITEM.get())==2*size && inv.countItem(FLUID_PIPE_ITEM.get())==size
                && inv.countItem(STEAM_DUCT_ITEM.get())==size,"no mixed partial payments");
        for (int i=1; i<trench.size(); ++i)
            t.assertTrue(level.isEmptyBlock(trench.get(i)),"no abandoned shells");
        t.assertTrue(LoomRoute.pull(player,trench,Kind.CABLE,plan.stamp()),"one pull through three turns");
        t.assertTrue(Conduits.at(level,start).equals(pattern),"do not recut source rack");
        t.assertTrue(inv.countItem(POWER_CABLE_ITEM.get())==0 && inv.countItem(FLUID_PIPE_ITEM.get())==0
                && inv.countItem(STEAM_DUCT_ITEM.get())==0 && LoomHarness.equipped(player),"92 items paid exactly");
        var receipt = LoomHarness.quote(level,trench,Kind.CABLE);
        t.assertTrue(receipt != null && receipt.clash()<0 && receipt.rows().stream()
                .flatMap(List::stream).noneMatch(p -> p.id()==0),"a matching length is reusable");
        var row = pattern;
        for (int i=1; i<trench.size(); ++i) {
            var step = i<=9 ? EAST : i<=14 ? NORTH : i==15 ? UP : WEST;
            var at = trench.get(i);
            var there = Conduits.at(level,at);
            t.assertTrue(there.size()==4,"paid four lanes at "+i);
            for (int j=0; j<4; ++j) {
                var a = row.get(j);
                var b = there.get(j);
                t.assertTrue(LoomLinks.mate(row,there,a,step)==b.id() && a.kind()==b.kind(),"lane continuity "+j);
                t.assertTrue(a.sends(step)==b.accepts(step.getOpposite()) && a.accepts(step)==b.sends(step.getOpposite()),
                        "retain dedicated supply and return directions");
            }
            row = there;
        }
        t.assertTrue(row.getFirst().sends(WEST) && !row.getFirst().accepts(WEST)
                && row.get(2).accepts(WEST) && !row.get(2).sends(WEST),"direction follows turns");

        t.assertTrue(RackGauge.imprint(player,start,pattern,5,EAST),"write cross-section on the probe");
        var saved = RackGauge.read(player.getOffhandItem().copy());
        t.assertTrue(saved != null && saved.marks().size()==4,"four cross-section marks");
        for (var face : net.minecraft.core.Direction.values())
            t.assertTrue(saved.equals(RackGauge.copy(saved.project(face),face)),"cannot turn a section towards "+face);
        var pick = start.east(5);
        for (int i=1; i<=4; i++) level.setBlockAndUpdate(pick.north(i).below(),MILL_FLOOR.get().defaultBlockState());
        var repeat = List.of(pick.north(2),pick.north(3),pick.north(4));
        var second = LoomHarness.quote(level,repeat,Kind.WATER,saved);
        t.assertTrue(second!=null && second.fromGauge() && second.clash()<0,"free-standing run from a saved pattern");
        inv.setItem(0,new ItemStack(FLUID_PIPE_ITEM.get(),3));
        inv.setItem(1,new ItemStack(POWER_CABLE_ITEM.get(),6));
        inv.setItem(2,new ItemStack(STEAM_DUCT_ITEM.get(),3));
        t.assertTrue(RackGauge.imprint(player,start,pattern,5,null),"clear probe");
        t.assertFalse(LoomRoute.pull(player,repeat,Kind.WATER,second.stamp()),"cleared quote cannot build");
        t.assertTrue(RackGauge.imprint(player,start,pattern,5,EAST),"mark again");
        t.assertTrue(LoomRoute.pull(player,repeat,Kind.WATER,second.stamp()),"pay the first site too");
        t.assertTrue(inv.countItem(POWER_CABLE_ITEM.get())==0 && inv.countItem(FLUID_PIPE_ITEM.get())==0
                && inv.countItem(STEAM_DUCT_ITEM.get())==0,"twelve real parts charged");
        for (var pos : repeat) {
            var replica = Conduits.at(level,pos);
            t.assertTrue(saved.equals(RackGauge.copy(replica,NORTH)),"all channels keep their orientation");
        }
    }
}
