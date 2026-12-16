package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import net.minecraft.core.Direction;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class VesselRenderer implements BlockEntityRenderer<ProcessBuffer, VesselRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PROCESS_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<ProcessBuffer, State>) context -> new VesselRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        static final int HIDDEN = 0, TANK = 1, BOILER = 2, CELL = 3, ASSEMBLER = 4, FORGE = 5;
        int kind;
        public float level, mark, phase, time, shaftAngle;
        public int mode, recipe, outlets;
        CellMotion.@Nullable Port intake;
        float arrival;
        int band;
        public boolean active, cooling, boosted, ejecting, quartet;
        public Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(ProcessBuffer entity, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.kind = State.HIDDEN;
        state.intake = null;
        state.arrival = 0;
        state.band = -1;
        state.level = state.mark = state.phase = 0;
        state.active = state.cooling = state.boosted = state.ejecting = state.quartet = false;
        if (entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        if (entity.getBlockState().getBlock() instanceof SurgeTankBlock) {
            state.kind = State.TANK;
            state.level = (float) entity.waterMb() / ProcessWater.RESERVE_MB;
            state.mark = entity.floorBuckets() / 16f;
            return;
        }
        var world = entity.getLevel();
        if (world == null) return;
        var block = entity.getBlockState();
        if (block.getBlock() instanceof AlloyFurnaceBlock) {
            state.kind = State.FORGE;
            state.facing = block.getValue(AlloyFurnaceBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            state.phase = block.getValue(AlloyFurnaceBlock.PROGRESS);
            state.mark = block.getValue(AlloyFurnaceBlock.HEAT);
            state.recipe = entity.recipe();
            state.mode = entity.mode();
            state.active = state.mode == ProcessBuffer.RUNNING;
            state.time = (world.getGameTime() - entity.sampleTick()) + partial;
            state.cooling = entity.accelerated() && state.active;
            return;
        }
        boolean boiler = block.getBlock() instanceof SteamGeneratorBlock;
        boolean assembly = block.is(ContentRegistry.ARCANE_ASSEMBLER.get());
        if (!boiler && !assembly && !block.is(ContentRegistry.ELECTROLYSIS_CELL.get())) return;
        state.kind = boiler ? State.BOILER : assembly ? State.ASSEMBLER : State.CELL;
        state.facing = block.getValue(boiler ? SteamGeneratorBlock.FACING : ElectricWorkshopBlock.FACING);
        state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
        state.mode = entity.mode();
        state.recipe = entity.recipe();
        state.outlets = entity.outlets();
        state.cooling = boiler && state.recipe == 1;
        state.boosted = entity.accelerated();
        state.active = state.mode == ProcessBuffer.RUNNING;
        state.time = (float) (world.getGameTime() % 24_000) + partial;
        long age = world.getGameTime() - entity.sampleTick();
        if (assembly) {
            state.quartet = entity.assemblyTicks() > 0;
            state.phase = AssemblyMotion.phase(state.active, state.boosted, entity.joules(),
                    entity.assemblyTicks(), age, partial);
            state.ejecting = AssemblyMotion.ejecting(state.active, entity.joules(), entity.assemblyTicks());
            return;
        }
        if (!boiler && state.blockPos.distToCenterSqr(camera) < 36 * 36) {
            var side = CellEnvelope.connectedPipe(world, state.blockPos, WorkshopCutaway.ceiling());
            if (side != null) {
                state.intake = CellEnvelope.port(state.facing, side);
                // Only a measured transfer out of this pipe and into this adjoining face
                // gets a splash. The bath can still run from its reserve after disconnection.
                if (state.level > 0 && state.blockPos.distToCenterSqr(camera) < 20 * 20) {
                    var pipe = state.blockPos.relative(side);
                    var outlet = side.getOpposite();
                    float delivered = SightGlass.delivery(world, pipe, outlet);
                    state.arrival = Math.max(0f, delivered - partial / 12f);
                    if (state.arrival > 0) state.band = SightGlass.deliveryBand(world, pipe, outlet);
                }
            }
        }
        state.ejecting = !boiler && state.active && entity.joules() == 0;
        if (boiler) {
            state.shaftAngle = SteamMotion.radians(entity.joules(), state.active ? entity.shaftJ() : 0,
                    age + partial);
        }
        state.phase = boiler ? Math.clamp((float) entity.joules() / Electrical.STEAM_BATCH_J, 0f, 1f)
                : CellMotion.phase(state.active, state.boosted, entity.joules(), age, partial);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (state.kind == State.FORGE) {
            AlloyWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.BOILER) {
            BoilerWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.CELL) {
            ElectrolysisWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.ASSEMBLER) {
            AssemblyWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind != State.TANK || state.level <= 0 && state.mark <= 0) return;
        int light = state.lightCoords;
        float fill = state.level, mark = state.mark;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            if (fill > 0) {
                float top = ReserveGlass.height(fill);
                LiquidMesh.volume(pose, sink, light, .134f,.127f,.134f,.866f,top,.866f,
                        0xFF4BDDFC,0xFF1480B9,0xFF10457A);
                LiquidMesh.volume(pose, sink, light, .131f,Math.max(.127f,top-.025f),.131f,.869f,top+.001f,.869f,
                        0xFF6CE8FC,0xFF39CBEB,0xFF188DCD);
            }
            if (mark > 0) {
                float y = ReserveGlass.height(mark);
                LiquidMesh.volume(pose, sink, light, .115f,y-.012f,.115f,.885f,y+.012f,.885f,
                        0xFFFFCE72,0xFFF69040,0xFFBB5028);
            }
        });
    }
}
