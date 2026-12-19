package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.BeltFeed;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/// Bake the same curved steel and animation apertures once, in world orientation.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ConnectedBeltModel implements BlockStateModel {
    private final BlockStateModel source;
    private final Part inspection;
    private final Part millSeat;
    private final List<Part> variants = new ArrayList<>(8);
    private final List<Part> liftHeads = new ArrayList<>(8);

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        var states = ContentRegistry.BELT.get().getStateDefinition().getPossibleStates();
        // Read all original flat models before installing any replacements.
        var replacements = new java.util.IdentityHashMap<BlockState, BlockStateModel>();
        for (var state : states) {
            // The conveyor's pressure shoes now travel with its real load.
            // Never keep the old fixed pair of lamps lit on a stalled belt.
            if (state.getValue(TransportBlock.OCCUPIED)) continue;
            var flat = models.get(state.setValue(TransportBlock.SLOPE, Slope.FLAT));
            if (flat == null) continue;
            var line = new ConnectedBeltModel(event, state, flat);
            replacements.put(state, line);
            replacements.put(state.setValue(TransportBlock.OCCUPIED, true), line);
        }
        models.putAll(replacements);
    }

    private ConnectedBeltModel(ModelEvent.ModifyBakingResult event, BlockState state, BlockStateModel flat) {
        source = flat;
        var parts = new ArrayList<BlockStateModelPart>();
        flat.collectParts(RandomSource.create(0), parts);
        var quads = parts.stream().flatMap(part -> part.getQuads(null).stream()).toList();
        var facing = state.getValue(TransportBlock.FACING);
        Direction high = switch (state.getValue(TransportBlock.SLOPE)) {
            case UP -> facing;
            case DOWN -> facing.getOpposite();
            case FLAT -> null;
        };
        var atlas = event.getBlockAtlasPreparations();
        var top = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/belt_top"));
        var side = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/belt_side"));
        String track = state.getValue(TransportBlock.UPGRADED) ? "block/belt_run_" : "block/belt_move_";
        var drum = films(event, track, "drum");
        var rail = films(event, track, "idler");
        boolean raised = high == null && state.getValue(TransportBlock.UNDER);
        var shell = new Shell(flat, quads, high, facing.getClockWise(), top, side, rail.bed(), raised);
        var head = raised || state.getValue(TransportBlock.SLOPE) == Slope.DOWN ? null
                : new LiftCrown(atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/hoist_works")),
                        facing.getClockWise());
        inspection = shell.skin(films(event, track, "0"), rail, 0, -.5F, null);
        for (int mask = 0; mask < (high == null ? 8 : 1); mask++) {
            if (mask == 4) {
                variants.add(variants.getFirst());
                if (head != null) liftHeads.add(liftHeads.getFirst());
                continue;
            }
            var deck = films(event, track, mask == 0 ? "slat" : Integer.toString(mask));
            /// A two-sided feed receives a pair of rollers. At a bend, one bearing marks the turn.
            var rim = (mask & 3) == 3 ? drum : rail;
            float row = rim == drum || mask == 0 ? 0 : -.5F;
            variants.add(shell.skin(deck, rim, mask, row, null));
            if (head != null) liftHeads.add(shell.skin(deck, rim, mask, row, head));
        }
        // The transport block remains the real carrier. Beneath an aligned
        // four-high stand its two short belt tables terminate at the working
        // rolls: a solid 16x7x16 belt body would bury the lower roll pair.
        var millFaces = new ArrayList<BakedQuad>();
        if (high==null && !raised) for (var face:variants.getFirst().faces()) {
            millFaces.add(shortDeck(face,facing,0f));
            millFaces.add(shortDeck(face,facing,.80f));
        }
        millSeat = new Part(List.copyOf(millFaces),flat.particleMaterial(),flat.materialFlags(),
                BeltSkin.bake(List.of(),rail.tread(),rail.tread(),false,facing.getClockWise(),0));
    }

    /// Clip the belt texture to each deck's length instead of squeezing all
    /// sixteen texels into three. End faces retain their original face UVs.
    private static BakedQuad shortDeck(BakedQuad q,Direction travel,float start) {
        boolean x=travel.getAxis()==Direction.Axis.X;
        Vector3fc[] v=new Vector3fc[4]; long[] uv=new long[4];
        for(int i=0;i<4;i++){
            var a=q.position(i);float t=x?a.x():a.z(),at=start+.20f*t;
            v[i]=x?new Vector3f(at,a.y(),a.z()):new Vector3f(a.x(),a.y(),at);
            uv[i]=q.packedUV(i);
            for(int step:new int[]{1,3}){
                int j=(i+step)&3;var b=q.position(j);
                float dt=(x?b.x():b.z())-t;
                if(Math.abs(dt)<.99f)continue; // Short upgrade fittings keep their own UV island.
                float f=(at-t)/dt;
                long w=q.packedUV(j);float u=UVPair.unpackU(uv[i]), vv=UVPair.unpackV(uv[i]);
                uv[i]=UVPair.pack(u+(UVPair.unpackU(w)-u)*f,vv+(UVPair.unpackV(w)-vv)*f);
                break;
            }
        }
        return new BakedQuad(v[0],v[1],v[2],v[3],uv[0],uv[1],uv[2],uv[3],q.direction(),q.materialInfo());
    }

    /// Stationary metal is part of the chunk. Transparent animated faces are
    /// submitted only for moving, nearby loads. No chunk remesh at a stop.
    private record Films(TextureAtlasSprite bed, SpriteId tread) {}

    private static Films films(ModelEvent.ModifyBakingResult event, String track, String name) {
        var atlas = event.getBlockAtlasPreparations();
        var steel = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/belt_bed_" + name));
        return new Films(steel,
                new SpriteId(steel.atlasLocation(), Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + name)));
    }

    private record Shell(BlockStateModel flat, List<BakedQuad> quads, Direction high, Direction right,
                         TextureAtlasSprite top, TextureAtlasSprite side, TextureAtlasSprite end, boolean raised) {
        Part skin(Films deck, Films rail, int mask, float rowOffset, @org.jspecify.annotations.Nullable LiftCrown head) {
            /// A lift column sits on four posts. Keep all four corners of its upper frame.
            var bend = head == null && (mask == 1 || mask == 2)
                    ? new BeltElbow(mask == 1 ? right : right.getOpposite(), right.getClockWise()) : null;
            var faces = new ArrayList<BakedQuad>(quads.size() + 3);
            var films = new ArrayList<BakedQuad>(4);
            for (var q : quads) {
                var face = q.materialInfo().sprite();
                if (face != top && face != side) {
                    faces.add(high == null ? mount(q, mask) : shear(q, high));
                    continue;
                }
                boolean rim = face == side && q.direction().getAxis() == right.getAxis();
                var panel = face == top ? transform(q, high, deck.bed(), false, 0)
                        : rim ? transform(q, high, rail.bed(), q.direction() == right, rowOffset)
                        : transform(q, high, end, false, 0);
                int start = faces.size();
                if (head != null && panel.direction().getAxis().isVertical()) head.cut(panel, faces);
                else if (bend == null) faces.add(panel);
                else bend.append(panel, faces);
                if (face == top) {
                    films.addAll(faces.subList(start, faces.size()));
                    if (head != null) head.lip(panel, faces);
                }
                if (rim) films.add(faces.get(start));
                if (head != null && q.direction().getAxis().isHorizontal()) {
                    var inner = head.wall(q);
                    faces.add(high == null ? inner : shear(inner, high));
                }
            }
            if (raised) {
                // Curve cheeks and the animated idler film use the exact
                // same clipped sill. A stopped junction has no phantom wall.
                faces.replaceAll(ConnectedBeltModel::bridge);
                films.replaceAll(ConnectedBeltModel::bridge);
            }
            return new Part(List.copyOf(faces), flat.particleMaterial(), flat.materialFlags(),
                    BeltSkin.bake(films, deck.tread(), rail.tread(), head != null, right, mask));
        }

        /// Keep the upgrade shoe on a closed rail, never under entering stock.
        /// A four-way junction leaves just the four pixels of the rear cheek.
        private BakedQuad mount(BakedQuad q, int mask) {
            if (mask == 0 || mask == 1 || mask == 5) return q;
            var rail = right;
            var normal = q.direction();
            int turns = switch (mask) {
                case 2, 6 -> 2;
                case 3 -> 1;
                default -> 0;
            };
            for (int i = 0; i < turns; i++) {
                rail = rail.getClockWise();
                if (normal.getAxis().isHorizontal()) normal = normal.getClockWise();
            }
            return new BakedQuad(seat(q.position0(), rail, mask), seat(q.position1(), rail, mask),
                    seat(q.position2(), rail, mask), seat(q.position3(), rail, mask),
                    q.packedUV0(), q.packedUV1(), q.packedUV2(), q.packedUV3(), normal, q.materialInfo());
        }

        private Vector3fc seat(Vector3fc p, Direction rail, int mask) {
            float x = p.x() - .5F, z = p.z() - .5F;
            float edge = x * right.getStepX() + z * right.getStepZ();
            float along = z * right.getStepX() - x * right.getStepZ();
            if (mask == 7) along += 6F / 16F;
            return new Vector3f(.5F + edge * rail.getStepX() - along * rail.getStepZ(), p.y(),
                    .5F + edge * rail.getStepZ() + along * rail.getStepX());
        }
    }

    private static Vector3fc raise(Vector3fc point) {
        // Never move the seven-pixel transport plane or the fitted drive.
        if (point.y() >= 7F / 16F) return point;
        return new Vector3f(point.x(), 5F / 16F + (2F / 7F) * point.y(), point.z());
    }

    private static BakedQuad bridge(BakedQuad quad) {
        if (quad.direction() == Direction.UP && quad.position0().y() >= 7F / 16F) return quad;
        return new BakedQuad(raise(quad.position0()), raise(quad.position1()), raise(quad.position2()), raise(quad.position3()),
                quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(), quad.direction(), quad.materialInfo());
    }

    /// A shear leaves BOTH ends vertical. A rotated thick cuboid projects through its neighbour.
    private static Vector3fc lift(Vector3fc p, Direction high) {
        return new Vector3f(p).add(0, .5F + high.getStepX() * (p.x() - .5F)
                + high.getStepZ() * (p.z() - .5F), 0);
    }

    private static BakedQuad shear(BakedQuad q, Direction high) {
        return new BakedQuad(lift(q.position0(), high), lift(q.position1(), high),
                lift(q.position2(), high), lift(q.position3(), high),
                q.packedUV0(), q.packedUV1(), q.packedUV2(), q.packedUV3(), q.direction(), q.materialInfo());
    }

    private static BakedQuad transform(BakedQuad q, Direction high, TextureAtlasSprite sprite, boolean reverse, float rowOffset) {
        var m = q.materialInfo();
        if (sprite == null || sprite == m.sprite()) return high == null ? q : shear(q, high);
        var replacement = new BakedQuad.MaterialInfo(sprite, m.layer(), m.itemRenderType(), m.itemGlintRenderType(),
                m.itemGlintSpecialRenderType(), m.tintIndex(), m.shadeDirectionOverride(), m.lightEmission(), m.ambientOcclusion());
        var mapped = new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(),
                uv(q.packedUV0(), m.sprite(), sprite, reverse, rowOffset), uv(q.packedUV1(), m.sprite(), sprite, reverse, rowOffset),
                uv(q.packedUV2(), m.sprite(), sprite, reverse, rowOffset), uv(q.packedUV3(), m.sprite(), sprite, reverse, rowOffset),
                q.direction(), replacement);
        return high == null ? mapped : shear(mapped, high);
    }

    private static long uv(long packed, TextureAtlasSprite old, TextureAtlasSprite sprite, boolean reverse, float rowOffset) {
        float u = (UVPair.unpackU(packed) - old.getU0()) / (old.getU1() - old.getU0());
        float v = (UVPair.unpackV(packed) - old.getV0()) / (old.getV1() - old.getV0());
        return UVPair.pack(sprite.getU(reverse ? 1 - u : u), sprite.getV(v + rowOffset));
    }

    private static boolean feeds(BlockGetter world, BlockPos pos, Direction side, boolean rear) {
        var adjacent = pos.relative(side);
        var same = world.getBlockState(adjacent);
        if (same.is(ContentRegistry.JIG_TABLE.get()) || same.is(ContentRegistry.TWIN_OUTFEED.get()))
            return BeltFeed.pointsTo(world, adjacent, side.getOpposite());
        if (same.is(ContentRegistry.CELL_DOCK.get())) return true;
        if (same.is(ContentRegistry.STOCK_GATE.get()))
            return rear && same.getValue(StockGateBlock.SOURCE) != side.getOpposite();
        if (same.is(ContentRegistry.PAIRING_DRUM.get()) || same.is(ContentRegistry.LOT_GATE.get())
                || same.is(ContentRegistry.LANDING_HEAD.get()) || same.is(ContentRegistry.DEMAND_FEEDER.get())
                || same.is(ContentRegistry.FREIGHT_GATE.get()))
            return same.getValue(TransportBlock.FACING) == side.getOpposite();
        /// A cable tray only feeds a belt when mounted under the unloading station.
        if (same.is(ContentRegistry.ROPE_LOADER.get()))
            return same.getValue(TransportBlock.FACING) == side.getOpposite()
                    && world.getBlockState(adjacent.above()).is(ContentRegistry.ROPEWAY_STATION.get());
        if (same.getBlock() instanceof TransportBlock.Splitter) {
            return same.getValue(TransportBlock.FACING) != side;
        }
        if (same.getBlock() instanceof TransportBlock.Belt) {
            if (rear && same.getValue(TransportBlock.SLOPE) == Slope.FLAT
                    && same.getValue(TransportBlock.FACING).getAxis() != side.getAxis()
                    && SpurArmBlock.sideTo(world.getBlockState(adjacent.above()), side.getOpposite())) return true;
            return same.getValue(TransportBlock.FACING) == side.getOpposite()
                    && same.getValue(TransportBlock.SLOPE) != Slope.UP;
        }
        /// 平带只从正后方的箱桶取料，接纹不表示仓中有货。
        if (!same.isAir()) return rear && (WorksCrateBlock.dock(same) || same.is(Blocks.CHEST)
                || same.is(ContentRegistry.STACKER.get())
                || same.is(ContentRegistry.BANDER.get()));
        var below = world.getBlockState(adjacent.below());
        return below.getBlock() instanceof TransportBlock.Belt
                && below.getValue(TransportBlock.SLOPE) == Slope.UP
                && below.getValue(TransportBlock.FACING) == side.getOpposite();
    }

    @Override
    public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> output) {
        output.add(at(world, pos, state));
    }

    BeltSkin moving(BlockGetter world, BlockPos pos, BlockState state) {
        return at(world, pos, state).motion();
    }

    private Part at(BlockGetter world, BlockPos pos, BlockState state) {
        int mask = 0;
        if (variants.size() > 1 && world != null && pos != null) {
            Direction exit = state.getValue(TransportBlock.FACING);
            if(!millSeat.faces().isEmpty()){
                var tool=world.getBlockState(pos.above());
                if(tool.is(ContentRegistry.ROLL_STAND.get()) && tool.getValue(
                        io.github.tki_sor.veilmatics.server.RollStandBlock.FACING)==exit) return millSeat;
            }
            if (feeds(world, pos, exit.getCounterClockWise(), false)) mask |= 1;
            if (feeds(world, pos, exit.getClockWise(), false)) mask |= 2;
            if (mask != 0 && feeds(world, pos, exit.getOpposite(), true)) mask |= 4;
        }
        if (!liftHeads.isEmpty() && world != null && pos != null
                && world.getBlockState(pos.below()).getBlock() instanceof TransportBlock.Lift)
            return liftHeads.get(mask);
        if (mask == 0 && world != null && pos != null) {
            boolean x = state.getValue(TransportBlock.FACING).getAxis() == Direction.Axis.X;
            int along = x ? pos.getX() : pos.getZ();
            int lane = x ? pos.getZ() : pos.getX();
            if (ConveyorMotion.serviceBearing(along, lane)) return inspection;
        }
        return variants.get(mask);
    }

    public BlockStateModelPart rollingSeat(){return millSeat;}

    public BlockStateModelPart singleInlet(Direction exit, Direction inlet) {
        if (variants.size() > 1) {
            if (inlet == exit.getCounterClockWise()) return variants.get(1);
            if (inlet == exit.getClockWise()) return variants.get(2);
        }
        return variants.getFirst();
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        output.add(variants.getFirst());
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags(); }

    private record Part(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags, BeltSkin motion)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public List<BakedQuad> getQuads(Direction side) { return side == null ? faces : List.of(); }
    }
}
