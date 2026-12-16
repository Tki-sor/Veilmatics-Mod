package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.FlywheelStarterBlock;
import io.github.tki_sor.veilmatics.server.SupplyYokeBlock;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.MineHead;
import io.github.tki_sor.veilmatics.server.MoonArmature;
import io.github.tki_sor.veilmatics.server.MoonCellGeneratorBlock;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RidgeDrive;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.simulation.WheelMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Full mechanical strokes on the near bank, coarse radial silhouettes across the mill.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HydroKinetics implements BlockEntityRenderer<EnergyBuffer, HydroKinetics.State> {
    private static final Direction[] FACES = Direction.values();
    private final DeckIcons stock;

    private HydroKinetics(BlockEntityRendererProvider.Context context) {
        stock = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ENERGY_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<EnergyBuffer, State>) HydroKinetics::new);
    }

    public static final class State extends BlockEntityRenderState {
        boolean rolls, armature, mine, wheel, wind, starter, runner, weir, yoke, live, show, close, far, relay;
        boolean prioritiseSecond, reserveLocked, wide;
        float extension, filingAge;
        float rollBite, rollSurface;
        RunLight.Lens rollBearing = RunLight.OFF.still();
        RunLight.@Nullable Lens rollStop;
        float contactA, contactB;
        int gear;
        Port inlet = Port.REAR, outlet = Port.FRONT;
        Port brush = Port.FRONT;
        float yaw, pitch, turns, head, discharge;
        int lamp, releaseMb, ore;
        RunLight.Lens waterLens = RunLight.OFF.still();
        RunLight.Lens hoistLens = RunLight.OFF.still();
        MineHead.Brake brake = MineHead.Brake.RELEASED;
        boolean inletStop, runnerStop;
        SolidView eye = SolidView.RELATIVE;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(EnergyBuffer entity) {
        var cell = new AABB(entity.getBlockPos());
        if (entity instanceof RollStandBlock.Spindle) return cell.expandTowards(0, -.625, 0);
        return RidgeTurbineBlock.wide(entity.getBlockState()) ? cell.inflate(1) : cell;
    }

    @Override public boolean shouldRender(EnergyBuffer entity, Vec3 camera) {
        return (entity instanceof RollStandBlock.Spindle || entity instanceof MoonArmature || entity instanceof MineHead || entity instanceof HydraulicDrive || entity instanceof RidgeDrive
                || entity instanceof HeadRunnerBlock.Spindle || entity instanceof WeirBlock.Flume
                || entity instanceof FlywheelStarterBlock.Spindle || entity instanceof SupplyYokeBlock.ContactSet)
                && entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(EnergyBuffer entity, State state, float partial, Vec3 camera,
                                            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.show = false;
        var world = entity.getLevel();
        if (world == null) return;
        var pos = entity.getBlockPos();
        double distance = pos.distToCenterSqr(camera.x, camera.y, camera.z);
        state.close = distance < 24 * 24;
        state.far = distance > 45 * 45;
        state.yaw = state.pitch = 0;
        state.show = true;
        var block = entity.getBlockState();
        state.wheel = block.is(ContentRegistry.WATER_WHEEL.get());
        long now = world.getGameTime();
        state.wind = entity instanceof RidgeDrive;
        state.runner = entity instanceof HeadRunnerBlock.Spindle;
        state.weir = entity instanceof WeirBlock.Flume;
        state.starter = entity instanceof FlywheelStarterBlock.Spindle;
        state.yoke = entity instanceof SupplyYokeBlock.ContactSet;
        state.mine = entity instanceof MineHead;
        state.armature = entity instanceof MoonArmature;
        state.rolls = entity instanceof RollStandBlock.Spindle;
        if (entity instanceof RollStandBlock.Spindle drives) {
            state.yaw = yaw(block.getValue(RollStandBlock.FACING));
            state.gear = block.getValue(RollStandBlock.FINISH) ? 1 : 0;
            state.turns = drives.turns(now, partial);
            state.filingAge = distance < 12 * 12 && WorkDust.enabled() ? drives.contactAge(now, partial) : -1;
            state.live = drives.moving(now);
            var throat = drives.throat(now);
            state.rollBite = drives.bite(now, partial);
            if (state.rollBite > 0 || state.filingAge >= 0)
                state.rollSurface = RollWorks.surface(stock.icon(drives.stock(now), world));
            state.rollBearing = state.live ? RunLight.WORK.still() : switch (throat) {
                case STOCK, UNAVAILABLE -> RunLight.OFF.still();
                default -> RunLight.IDLE.still();
            };
            state.rollStop = !state.live && throat == RollStandBlock.Spindle.Throat.HELD
                    ? RunLight.BLOCKED.at(now, partial, pos) : null;
        } else if (entity instanceof MoonArmature rotor) {
            state.yaw = yaw(block.getValue(MoonCellGeneratorBlock.FACING));
            state.turns = rotor.turns(now, partial);
            state.gear = rotor.indicatedJ();
            state.live = rotor.live(now);
        } else if (entity instanceof WeirBlock.Flume weir) {
            Direction front = block.getValue(WeirBlock.FACING);
            state.yaw = yaw(front);
            int pins = weir.pins();
            state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
            state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            state.brush = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 6 & 7));
            state.lamp = weir.stage().ordinal();
            state.gear = block.getValue(WeirBlock.MARK);
            state.releaseMb = weir.main(now);
            state.ore = weir.spill(now);
            state.turns = weir.phase(now,partial);
            RunLight pilot = switch (weir.stage()) {
                case OFF -> RunLight.OFF;
                case OUTLET, FULL, RETURN, CROSS, RANGE -> RunLight.BLOCKED;
                default -> state.releaseMb > 0 || state.ore > 0 ? RunLight.WORK : RunLight.IDLE;
            };
            state.waterLens = pilot.at(now, partial, pos);
        } else if (entity instanceof HeadRunnerBlock.Spindle runner) {
            Direction front = block.getValue(HeadRunnerBlock.FACING);
            state.yaw = yaw(front);
            int pins = runner.pins();
            state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
            state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            state.brush = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 6 & 7));
            state.lamp = runner.stage().ordinal();
            state.gear = runner.notches();
            state.turns = runner.turns(now, partial);
            state.releaseMb = runner.lastMb(now);
            RunLight pilot = switch (runner.stage()) {
                case HOLD -> RunLight.OFF;
                case OUTLET, FULL, LOOP, RANGE -> RunLight.BLOCKED;
                default -> state.releaseMb > 0 ? RunLight.WORK : RunLight.IDLE;
            };
            state.runnerStop = pilot == RunLight.BLOCKED;
            state.waterLens = pilot.at(now, partial, pos);
        } else if (entity instanceof MineHead skip) {
            state.yaw = yaw(block.getValue(PoweredMineBlock.FACING));
            state.turns = skip.phase(now, partial);
            state.discharge = skip.release(now, partial);
            state.ore = skip.units(now);
            state.brake = skip.brake();
            RunLight hoist = switch (state.brake) {
                case RELEASED -> skip.current(now) ? RunLight.WORK : RunLight.IDLE;
                case OFF -> RunLight.OFF;
                case FRONT, TOP -> RunLight.BLOCKED;
            };
            state.hoistLens = hoist.at(now, partial, pos);
        } else if (entity instanceof SupplyYokeBlock.ContactSet contacts) {
            state.yaw = yaw(block.getValue(SupplyYokeBlock.FACING));
            state.lamp = block.getValue(SupplyYokeBlock.LIVE);
            state.prioritiseSecond = block.getValue(SupplyYokeBlock.SECOND);
            state.reserveLocked = block.getValue(SupplyYokeBlock.LOCK);
            state.contactA = contacts.angle(now, partial, state.lamp, false);
            state.contactB = contacts.angle(now, partial, state.lamp, true);
        } else if (entity instanceof FlywheelStarterBlock.Spindle spindle) {
            state.yaw = yaw(block.getValue(FlywheelStarterBlock.FACING));
            state.lamp = block.getValue(FlywheelStarterBlock.STAGE);
            state.turns = spindle.turns(now, partial, state.lamp);
            state.live = spindle.winding(now);
        }
        if (state.rolls || state.armature || state.mine || state.yoke || state.runner || state.weir || state.starter) {
            double angle = Math.toRadians(state.yaw);
            double dx = 16 * (camera.x - pos.getX() - .5), dz = 16 * (camera.z - pos.getZ() - .5);
            double sin = Math.sin(angle), cos = Math.cos(angle);
            state.eye = new SolidView(cos * dx - sin * dz, 16 * (camera.y - pos.getY() - .5), sin * dx + cos * dz);
            return;
        }
        if (entity instanceof RidgeDrive hub) {
            Direction front = block.getValue(RidgeTurbineBlock.FACING);
            state.yaw = yaw(front);
            state.wide = RidgeTurbineBlock.wide(block);
            if (state.wide) {
                var eye = SolidView.facing(camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                        camera.z - pos.getZ() - .5, front.getStepX(), front.getStepZ());
                state.eye = new SolidView(eye.x() - 8, eye.y() - 8, eye.z() - 8);
                state.extension = hub.rotor().extension(now, partial);
                if (state.extension > 0 && (pos.getY() >= WorkshopCutaway.ceiling()
                        || !RidgeTurbineBlock.airGap(world, pos, front))) state.extension = 0;
            }
            state.turns = hub.rotor().turns(now, partial);
            state.live = hub.rotor().loaded(now);
            return;
        }
        if (!(entity instanceof HydraulicDrive drive)) {
            state.show = false;
            return;
        }
        if (state.wheel) {
            Direction.Axis axis = block.getValue(RotatedPillarBlock.AXIS);
            if (axis == Direction.Axis.X) state.yaw = 90;
            if (axis == Direction.Axis.Y) state.pitch = -90;
            var rim = drive.rim();
            if (rim.needsContact(now)) rim.sample(now, torque(world, pos, axis));
            state.turns = rim.turns(now, partial);
        } else {
            Direction front = block.getValue(RiverPumpBlock.FACING);
            state.yaw = yaw(front);
            state.relay = block.is(ContentRegistry.RELAY_PUMP.get());
            if (state.relay) {
                var pins = drive.couplings();
                state.gear = block.getValue(RelayPumpBlock.GEAR);
                state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
                state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            }
            state.eye = SolidView.facing(camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                    camera.z - pos.getZ() - .5, front.getStepX(), front.getStepZ());
            state.lamp = drive.mode();
            if (!state.relay && !state.far && state.lamp == ProcessBuffer.JAMMED) {
                var side = CellEnvelope.connectedPipe(world, pos, WorkshopCutaway.ceiling());
                state.outlet = side == null ? Port.DOWN : CellEnvelope.port(front, side);
            }
            state.turns = drive.crank(now, partial);
            state.head = Math.clamp((float) drive.joules() / Electrical.PUMP_J, 0f, 1f);
            state.discharge = drive.discharge(now, partial);
            state.releaseMb = drive.deliveredMb(now);
            state.inletStop = state.relay && drive.relayPhase() == RelayPumpBlock.Phase.RANGE_IN.ordinal();
            RunLight pilot = switch (state.lamp) {
                case ProcessBuffer.UNPOWERED -> RunLight.OFF;
                case ProcessBuffer.JAMMED -> RunLight.BLOCKED;
                case ProcessBuffer.RUNNING -> !state.relay || state.releaseMb > 0 ? RunLight.WORK : RunLight.IDLE;
                default -> RunLight.IDLE;
            };
            state.waterLens = pilot.at(now, partial, pos);
        }
    }

    private static int yaw(Direction direction) {
        return switch (direction) {
            case EAST -> -90;
            case WEST -> 90;
            case SOUTH -> 180;
            default -> 0;
        };
    }

    /// Same contact test as MechanicalPressBlock.waterWheel. Do not cross an unloaded chunk border.
    private static int torque(Level level, BlockPos pos, Direction.Axis axis) {
        if (!axis.isHorizontal()) return 0;
        for (var side : FACES) {
            if (side.getAxis() == axis) continue;
            var point = pos.relative(side);
            if (!level.hasChunkAt(point)) continue;
            var flow = level.getFluidState(point);
            if (flow.getType() != Fluids.WATER || flow.isSource()) continue;
            // getFlow samples the adjacent horizontal cells. At the streamed edge
            // use the wet contact alone rather than ask for an unloaded neighbour.
            var velocity = level.hasChunkAt(point.north()) && level.hasChunkAt(point.south())
                    && level.hasChunkAt(point.east()) && level.hasChunkAt(point.west())
                    ? flow.getFlow(level, point) : Vec3.ZERO;
            return WheelMotion.impulse(axis == Direction.Axis.X, side.getStepX(), side.getStepY(), side.getStepZ(),
                    velocity.x, velocity.y, velocity.z);
        }
        return 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.show) return;
        poses.pushPose();
        poses.translate(.5f, .5f, .5f);
        if (state.yaw != 0) poses.last().rotateDegrees(Axis.YP, state.yaw);
        if (state.pitch != 0) poses.last().rotateDegrees(Axis.XP, state.pitch);
        poses.scale(1f/16, 1f/16, 1f/16);
        if (state.rolls) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RollWorks.draw(p, sink, state));
        } else if (state.armature) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> MoonWinding.draw(p, sink, state));
        } else if (state.weir) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> WeirWorks.draw(p, sink, state));
        } else if (state.runner) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RunnerWheel.draw(p, sink, state));
        } else if (state.mine) {
            poses.translate(0, MineWorks.AXLE_HEIGHT, MineWorks.AXLE_DEPTH);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(MineWorks.SHEET),
                    (p, sink) -> MineWorks.draw(p, sink, state));
        } else if (state.yoke) {
            poses.translate(0, ContactWorks.RISE, ContactWorks.AXLE);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(ContactWorks.SHEET),
                    (p, sink) -> ContactWorks.draw(p, sink, state));
        } else if (state.starter) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(FlywheelWorks.SHEET),
                    (p, sink) -> FlywheelWorks.draw(p, sink, state));
        } else if (state.wind && state.wide) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(SailRotor.SHEET),
                    (p, sink) -> SailRotor.draw(p, sink, state));
        } else if (state.wind) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RidgeRotor.draw(p, sink, state));
        } else if (state.wheel) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> wheel(p, sink, state));
        } else {
            poses.translate(-8, -8, -8);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> {
                        if (state.relay) RelayWorks.draw(p, sink, state);
                        else PumpJack.draw(p, sink, state);
                    });
        }
        poses.popPose();
    }

    private static void wheel(PoseStack.Pose pose, VertexConsumer sink, State s) {
        int light = s.lightCoords;
        var rotation = pose.copy();
        int count = s.far ? 6 : 12;
        for (int i = 0; i < count; i++) {
            // Twelve hardwood buckets carried by six spokes. The dark lip is on the trailing edge.
            if ((i & 1) == 0 || s.far) {
                LiquidMesh.volume(rotation, sink, light, -.82f, 2.15f, -1.1f, .82f, 7.1f, 1.1f,
                        0xffde9c5d, 0xffa26741, 0xff623a2b);
                if (s.close) {
                    LiquidMesh.volume(rotation, sink, light, -.55f, 2.6f, -1.4f, .55f, 4.6f, 1.4f,
                            0xffbdd4ce, 0xff708382, 0xff334657);
                    LiquidMesh.volume(rotation, sink, light, -.38f, 3.05f, -1.57f, .38f, 3.84f, 1.57f,
                            0xffffd48b, 0xffd48b4e, 0xff723c2b);
                }
            }
            float half = s.far ? 2.65f : 1.8f;
            LiquidMesh.volume(rotation, sink, light, -half, 6.37f, -2.8f, half, s.far ? 7.48f : 7.76f, 2.8f,
                    (i & 1) == 0 ? 0xffbc8458 : 0xffab6d45, 0xff82442d, 0xff482b22);
            if (!s.far) {
                // Keep one pale tally paddle: the rotation remains legible on a small screen.
                LiquidMesh.cap(rotation, sink, light, .96f, 7.79f, -2.8f, half, 2.8f,
                        i == 0 ? 0xffffde96 : 0xffd79e64);
            }
            if (s.close) {
                LiquidMesh.volume(rotation, sink, light, -1.72f, 6.67f, -3, -.72f, 7.78f, 3,
                        0xff5c9999, 0xff416e72, 0xff253f49);
                LiquidMesh.cap(rotation, sink, light, -1.72f, 7.81f, -3, -1.43f, 3, 0xff97c7bb);
                LiquidMesh.cap(rotation, sink, light, -1.46f, 7.84f, -2.45f, -.93f, -1.93f, 0xfff2ca87);
                LiquidMesh.cap(rotation, sink, light, -1.46f, 7.84f, 1.93f, -.93f, 2.45f, 0xfff2ca87);
                float grain = ((i * 5) % 7) * .12f - .47f;
                LiquidMesh.cap(rotation, sink, light, grain, 7.79f, -1.5f, grain+.37f, 1.91f, 0xff8c5838);
                LiquidMesh.volume(rotation, sink, light, -1.7f, 6.02f, -2.55f, 1.7f, 6.63f, 2.55f,
                        0xffcb824b, 0xff80452b, 0xff472919);
            }
            rotation.rotateDegrees(Axis.ZP, 360f / count);
        }
    }
}
