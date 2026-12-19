package io.github.tki_sor.veilmatics.client.processscene;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry;
import io.github.tki_sor.veilmatics.client.MachineAssemblyView;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.ConnectedBeltModel;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry;
import io.github.tki_sor.veilmatics.client.MachineAssemblyView;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BenchRenderer extends PictureInPictureRenderer<BenchRenderer.View> {
    private static final RenderPipeline OPAQUE = pipeline("workbench_parts",false);
    private static final RenderPipeline CLEAR = pipeline("workbench_glass",true);
    private static final RenderType PARTS = RenderType.create("veilmatics_parts",
            RenderSetup.builder(stage -> OPAQUE).createRenderSetup());
    private static final RenderType GLASS = RenderType.create("veilmatics_glass",
            RenderSetup.builder(stage -> CLEAR).sortOnUpload().createRenderSetup());

    private static RenderPipeline pipeline(String name, boolean glass) {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,name))
                .withVertexShader("core/position_color")
                .withFragmentShader("core/position_color")
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withVertexBinding(0,DefaultVertexFormat.POSITION_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull(false)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,!glass))
                .withColorTargetState(glass ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT)
                .build();
    }

    @SubscribeEvent public static void registerRenderer(RegisterPictureInPictureRenderersEvent event) {
        event.register(View.class,BenchRenderer::new);
    }
    @SubscribeEvent public static void pipelines(RegisterRenderPipelinesEvent event) {
        event.registerStaticPipeline(OPAQUE,RenderPassLayouts.COLOR_DEPTH);
        event.registerStaticPipeline(CLEAR,RenderPassLayouts.COLOR_DEPTH);
    }

    public interface Subject {
        void submit(Canvas canvas);
    }

    public record View(ScreenRectangle frame, float yaw, float pitch, float size, Subject subject)
            implements PictureInPictureRenderState {
        @Override public int x0() { return frame.left(); }
        @Override public int x1() { return frame.right(); }
        @Override public int y0() { return frame.top(); }
        @Override public int y1() { return frame.bottom(); }
        @Override public float scale() { return 1; }
        @Override public ScreenRectangle scissorArea() { return frame; }
        @Override public ScreenRectangle bounds() { return frame; }
        BenchProjection lens() { return BenchProjection.at(frame,yaw,pitch,size); }
    }

    @Override public Class<View> getRenderStateClass() { return View.class; }
    @Override protected String getTextureLabel() { return "Veilmatics workshop lens"; }
    @Override protected float getTranslateY(int textureHeight,int guiScale) { return textureHeight/2F; }
    @Override protected void renderToTexture(View view,PoseStack pose,SubmitNodeCollector out) {
        pose.scale(view.size,-view.size,-view.size);
        pose.rotateDegrees(Axis.XP,view.pitch);
        pose.rotateDegrees(Axis.YP,view.yaw);
        view.subject.submit(new Canvas(pose,out,view.yaw,view.pitch));
    }

    /// Local to one exhibit. Models describe immutable states and belt inlets,
    /// not a pose or a block entity. A resource reload replaces the whole set.
    public static final class Models {
        private record Belt(BlockState state, Direction exit, Direction inlet) {}

        private final Object set = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        private final IdentityHashMap<BlockState, BlockModelRenderState> fixtures = new IdentityHashMap<>();
        private final HashMap<Belt, BlockModelRenderState> lines = new HashMap<>();

        public boolean current() { return set == Minecraft.getInstance().getModelManager().getBlockStateModelSet(); }

        public Canvas on(Canvas c) { return new Canvas(c.pose, c.out, c.yaw, c.pitch, this); }
    }

    public record Canvas(PoseStack pose, SubmitNodeCollector out, float yaw, float pitch, @Nullable Models models) {
        public Canvas(PoseStack pose, SubmitNodeCollector out, float yaw, float pitch) {
            this(pose, out, yaw, pitch, null);
        }

        void solid(Consumer<BenchMesh> parts) {
            out.submitCustomGeometry(pose,PARTS,(frame,vertices) -> parts.accept(new BenchMesh(frame,vertices,yaw,pitch)));
        }
        void glass(Consumer<BenchMesh> liquid) {
            out.order(1).submitCustomGeometry(pose,GLASS,(frame,vertices) -> liquid.accept(new BenchMesh(frame,vertices,yaw,pitch)));
        }
        public void assembly(AssemblyGeometry.Plan plan,AssemblyGeometry.Mode mode) {
            assembly(plan,mode,true,Double.POSITIVE_INFINITY);
        }
        public void assembly(AssemblyGeometry.Plan source,AssemblyGeometry.Mode mode,boolean detail,double ceiling) {
            var plan=source.below(ceiling);
            if (MachineAssemblyView.colored(plan,mode,false))
                out.submitCustomGeometry(pose,PARTS,
                        (frame,verts)->MachineAssemblyView.bench(plan,mode,detail,false,frame,verts));
            if (MachineAssemblyView.colored(plan,mode,true))
                out.order(1).submitCustomGeometry(pose,GLASS,
                        (frame,verts)->MachineAssemblyView.bench(plan,mode,detail,true,frame,verts));
            MachineAssemblyView.benchAtlas(pose,out,plan,mode,detail);
        }

        public void block(BlockState state, double x, double y, double z, double edge) {
            var model = models == null ? bake(state) : models.fixtures.computeIfAbsent(state, Canvas::bake);
            block(model, x, y, z, edge);
        }

        private static BlockModelRenderState bake(BlockState state) {
            var model = new BlockModelRenderState();
            Minecraft.getInstance().getBlockModelResolver().update(model, state, BlockDisplayContext.create());
            return model;
        }

        public void rollingBed(BlockState state,Direction exit,double x,double y,double z){
            belt(state,exit,null,x,y,z);
        }
        public void belt(BlockState state, Direction exit, @org.jspecify.annotations.Nullable Direction inlet, double x, double y, double z) {
            var model = models == null ? belt(state, exit, inlet)
                    : models.lines.computeIfAbsent(new Models.Belt(state, exit, inlet),
                    key -> belt(key.state(), key.exit(), key.inlet()));
            block(model, x, y, z, 1);
        }

        private static BlockModelRenderState belt(BlockState state, Direction exit, Direction inlet) {
            var baked = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
            if (!(baked instanceof ConnectedBeltModel line)) return bake(state);
            var model = new BlockModelRenderState();
            model.setupModel(new Matrix4f(), false).add(inlet==null?line.rollingSeat():line.singleInlet(exit, inlet));
            return model;
        }

        public void block(BlockModelRenderState model,double x,double y,double z,double edge) {
            pose.pushPose();
            pose.translate((float)x,(float)y,(float)z);
            pose.scale((float)edge,(float)edge,(float)edge);
            pose.rotateDegrees(Axis.YP,180);
            pose.translate(-.5F,-.5F,-.5F);
            model.submit(pose,out,LightCoordsUtil.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,0);
            pose.popPose();
        }
    }
}
