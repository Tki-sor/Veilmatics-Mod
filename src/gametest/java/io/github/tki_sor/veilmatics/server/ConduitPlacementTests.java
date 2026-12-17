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
        t.succeed();
    }
}
