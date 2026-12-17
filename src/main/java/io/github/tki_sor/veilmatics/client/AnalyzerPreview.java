package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.math.BigInteger;
import java.util.ArrayList;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// A cutaway of the first bench. A plain belt extracts directly from storage:
/// both the lab and its power source are usable before the first discovery.
final class AnalyzerPreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final int STEP = BeltTransfer.STANDARD_TICKS;
    private static final int ARRIVAL = (int) BeltTransfer.firstTicks(2, false);
    private static final int SCAN = ResearchView.SAMPLE_J * Electrical.TICKS_PER_SECOND / AnalyzerEntity.RATED_W;
    private static final float Y = -.23f;
    private final BlockState lab = INDUSTRIAL_ANALYZER.get().defaultBlockState().setValue(IndustrialAnalyzerBlock.FACING, NORTH);
    private final BlockState boiler = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST);
    private final BlockState cable = POWER_CABLE.get().defaultBlockState()
            .setValue(PROPERTY_BY_DIRECTION.get(WEST), true).setValue(PROPERTY_BY_DIRECTION.get(EAST), true);
    private final BlockState bin = WORKS_CRATE.get().defaultBlockState()
            .setValue(BarrelBlock.FACING, NORTH).setValue(BarrelBlock.OPEN, true);
    private final BlockState belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, WEST);
    private final Item[] samples;
    private final DeckIcons icons;

    AnalyzerPreview(DeckIcons icons) {
        this.icons = icons;
        var tech = TechTree.find("electrolysis");
        if (tech == null) tech = TechTree.all().getFirst();
        /// The starter experiment fits in a single fire. For a catalog with an
        /// enormous opening bill, show one representative of each material
        /// instead of narrowing the total or building a list of every sample.
        int capacity = Electrical.STEAM_BATCH_J / ResearchView.SAMPLE_J;
        boolean fullRun = tech.samples().compareTo(BigInteger.valueOf(capacity)) <= 0;
        var batch = new ArrayList<Item>(capacity);
        for (var cost : tech.costs()) {
            int count = fullRun ? cost.total().intValueExact() : 1;
            for (int i = 0; i < count; i++) batch.add(cost.item());
            if (batch.size() == capacity) break;
        }
        samples = batch.toArray(Item[]::new);
    }

    void draw(Canvas c, float tick) {
        var world = Minecraft.getInstance().level;
        float t = (tick + STEP * 1.5f) % (ARRIVAL + samples.length * SCAN);
        float work = t - ARRIVAL;
        var camera = ResearchScene.observer(c);
        var p = c.pose();
        c.block(bin, -2.5f, Y, 0, 1);
        c.belt(belt, WEST, EAST, -1.5, Y, 0);
        c.belt(belt, WEST, EAST, -.5, Y, 0);
        c.block(lab, .5, Y, 0, 1);
        c.block(cable, 1.5, Y, 0, 1);
        c.block(boiler, 2.5, Y, 0, 1);
        c.block(bin, 2.5, Y + 1, 0, 1);
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(0, Y, 0);
        if (work < 0) contents(c, Items.COAL, -2.5f, 1);
        int next = (int) ((t + STEP) / (2 * STEP));
        if (next < samples.length) contents(c, samples[next], 2.5f, 0);
        for (int i = 0; i < samples.length; i++) {
            float travel = t / STEP - (1 + 2 * i);
            if (travel < 0 || travel >= 2) continue;
            var item = icons.icon(samples[i], world);
            if (item == null) continue;
            p.pushPose();
            p.translate(2 - travel, ConveyorMotion.DECK - .495f, 0);
            p.rotateDegrees(Axis.YP, 90);
            CarriedPart.rest(item, p, c.out(), LIGHT, .52f, .16f);
            p.popPose();
        }

        var scope = new AnalyzerRenderer.State();
        scope.blockPos = BlockPos.ZERO;
        scope.lightCoords = LIGHT;
        scope.facing = NORTH;
        scope.lamp = (work < 0 ? RunLight.IDLE : RunLight.WORK).still();
        if (work >= 0) {
            scope.phase = work % SCAN / SCAN;
            scope.sample = icons.icon(samples[(int) work / SCAN], world);
        }
        p.translate(-1, -.5f, -.5f);
        AnalyzerRenderer.draw(scope, p, c.out(), camera);

        var steam = new VesselRenderer.State();
        steam.blockPos = BlockPos.ZERO;
        steam.lightCoords = LIGHT;
        steam.facing = EAST;
        steam.active = work >= 0;
        steam.pilot = scope.lamp;
        steam.level = steam.active ? 0 : (float) ProcessWater.BUCKET_MB / ProcessWater.CAPACITY_MB;
        steam.firing = steam.active ? .7f : 0;
        steam.flicker = WorkshopMotion.reduced() ? 0 : steam.firing;
        steam.time = tick;
        float spent = Math.max(0, work) * AnalyzerEntity.RATED_W
                / (Electrical.TICKS_PER_SECOND * (float) Electrical.STEAM_BATCH_J);
        steam.phase = steam.active ? 1 - spent : 0;
        steam.shaftAngle = SteamMotion.turns(spent) * (float) (2 * Math.PI);
        p.translate(-2, 0, 0);
        BoilerWorks.submit(steam, p, c.out(), camera);
        p.popPose();
    }

    private void contents(Canvas c, Item material, float x, float y) {
        var icon = icons.icon(material, Minecraft.getInstance().level);
        if (icon == null) return;
        var p = c.pose();
        p.pushPose();
        p.translate(x, y, -.404f);
        CarriedPart.hold(icon, p, c.out(), LIGHT, .58f, .14f, 90);
        p.popPose();
    }
}
