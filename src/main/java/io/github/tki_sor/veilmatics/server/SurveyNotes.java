package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import org.jspecify.annotations.Nullable;

/// 记录随取样器走。翻页不刷新取样顺序，也不查询当前世界的矿况。
record SurveyNotes(List<Sample> samples, int page) {
    private static final String KEY = "veilmatics:survey_notes";
    private static final String MESSAGE = "message.veilmatics.geologic_sampler.";
    private static final int LIMIT = 6;
    private static final SurveyNotes EMPTY = new SurveyNotes(List.of(), 0);
    private static final String[] BEARINGS = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

    /// 同种子、同维度的复制存档共享地质底图；读数始终标记为历史样本。
    private record Sample(long geology, ResourceKey<Level> dimension, int x, int z,
                          DeepLodes.Material material, int grade, boolean spentAtSample) {
        private static final Codec<DeepLodes.Material> MATERIAL = Codec.stringResolver(DeepLodes.Material::id, id -> {
            for (var value : DeepLodes.Material.values()) if (value.id().equals(id)) return value;
            return null;
        });
        private static final Codec<Sample> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("geology").forGetter(Sample::geology),
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Sample::dimension),
                Codec.INT.fieldOf("x").forGetter(Sample::x),
                Codec.INT.fieldOf("z").forGetter(Sample::z),
                MATERIAL.fieldOf("material").forGetter(Sample::material),
                Codec.intRange(0, 3).fieldOf("grade").forGetter(Sample::grade),
                Codec.BOOL.optionalFieldOf("spent_at_sample", false).forGetter(Sample::spentAtSample)
        ).apply(i, Sample::new));

        boolean sameCell(Sample other) {
            return geology == other.geology && dimension == other.dimension && x == other.x && z == other.z;
        }

        GeologicSamplerItem.Sample point() {
            return new GeologicSamplerItem.Sample(x, z, material, grade, spentAtSample);
        }

        Component description() {
            if (material == DeepLodes.Material.NONE || grade == 0) return Component.translatable(MESSAGE + "quiet", x, z);
            var name = Component.translatable("deposit.veilmatics." + material.id());
            if (spentAtSample) return Component.translatable(MESSAGE + "spent", x, z, name);
            return Component.translatable(MESSAGE + "survey", x, z, name, quality());
        }

        Component quality() {
            return switch (grade) {
                case 1 -> Component.translatable(MESSAGE + "low").withStyle(ChatFormatting.GRAY);
                case 2 -> Component.translatable(MESSAGE + "medium").withStyle(ChatFormatting.AQUA);
                default -> Component.translatable(MESSAGE + "high").withStyle(ChatFormatting.GOLD);
            };
        }

        @Nullable Component toward(Level level, BlockPos observer) {
            double targetX = closest(x, observer.getX());
            double targetZ = closest(z, observer.getZ());
            if (!level.getWorldBorder().isWithinBounds(targetX + 0.5, targetZ + 0.5)) return null;
            return bearing(targetX - observer.getX(), targetZ - observer.getZ());
        }
    }

    private static final Codec<SurveyNotes> CODEC = RecordCodecBuilder.create(i -> i.group(
            Sample.CODEC.listOf(1, LIMIT).fieldOf("samples").forGetter(SurveyNotes::samples),
            Codec.intRange(0, LIMIT - 1).fieldOf("page").forGetter(SurveyNotes::page)
    ).apply(i, SurveyNotes::new));

    private static SurveyNotes read(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return data.copyTag().read(KEY, CODEC).orElse(EMPTY);
    }

    static @Nullable RearNote rearNote(ItemStack stack, ServerLevel level, BlockPos pos) {
        var notes = read(stack);
        int index = notes.oreIndex(BiomeManager.obfuscateSeed(level.getSeed()), level.dimension(),
                DeepLodes.cell(pos.getX()), DeepLodes.cell(pos.getZ()));
        return index < 0 ? null : new RearNote(notes, index, stack, stack.get(DataComponents.CUSTOM_DATA));
    }

    private int oreIndex(long geology, ResourceKey<Level> dimension, int x, int z) {
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            if (sample.geology != geology || sample.dimension != dimension
                    || sample.x != x || sample.z != z) continue;
            return sample.grade == 0 || sample.material == DeepLodes.Material.NONE ? -1 : i;
        }
        return -1;
    }

    private void save(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.store(KEY, CODEC, this));
    }

    /// 只在试接副井当次使用。旧样已尽与没勘探过是两种不同结果。
    record RearNote(SurveyNotes notes, int index, ItemStack tool, CustomData data) {
        DeepLodes.Material material() { return notes.samples.get(index).material; }
        boolean spent() { return notes.samples.get(index).spentAtSample; }

        boolean markSpent(ItemStack held, DeepLodeReserves.Observation observation) {
            if (held != tool || held.get(DataComponents.CUSTOM_DATA) != data || observation.remaining() != 0) return false;
            var note = notes.samples.get(index);
            var lode = observation.lode();
            if (note.x != lode.cellX() || note.z != lode.cellZ() || note.material != lode.material()) return false;
            var updated = new ArrayList<>(notes.samples);
            updated.set(index, new Sample(note.geology, note.dimension, note.x, note.z, note.material, note.grade, true));
            new SurveyNotes(updated, notes.page).save(held);
            return true;
        }
    }

    private static Sample measurement(ServerLevel level, DeepLodes lode, boolean spent) {
        return new Sample(BiomeManager.obfuscateSeed(level.getSeed()), level.dimension(),
                lode.cellX(), lode.cellZ(), lode.material(), lode.grade(), spent);
    }

    /// 补记只用空白页，既有样本和当前翻页位置都不动。
    static @Nullable Component recoverRear(ItemStack stack, ServerLevel level, DeepLodes lode) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var notes = tag.contains(KEY) ? tag.read(KEY, CODEC).orElse(null) : EMPTY;
        if (notes == null || notes.samples.size() >= LIMIT) return null;
        var sample = measurement(level, lode, false);
        if (notes.samples.stream().anyMatch(sample::sameCell)) return null;
        var updated = new ArrayList<>(notes.samples);
        updated.add(sample);
        new SurveyNotes(updated, notes.page).save(stack);
        return sample.description().copy().append(" · ").append(Component.translatable(MESSAGE + "recovered"));
    }

    /// 后轴只能补测岩基的地质，不能用静态样本覆盖旧页已确认的耗尽记录。
    static Component sampleFooting(ItemStack stack, ServerLevel level, BlockPos base) {
        var lode = DeepLodes.at(level.getSeed(), base.getX(), base.getZ());
        var sample = measurement(level, lode, false);
        var notes = read(stack);
        for (var old : notes.samples) {
            if (old.spentAtSample && old.sameCell(sample))
                return Component.translatable("status.veilmatics.powered_mine.rear_old_spent");
        }
        notes.recordFirst(stack, sample);
        if (!lode.present()) return sample.description();
        return sample.description().copy().append(" · ").append(Component.translatable(MESSAGE + "pillar"));
    }

    private SurveyNotes recordFirst(ItemStack stack, Sample sample) {
        var recent = new ArrayList<>(samples);
        recent.removeIf(sample::sameCell);
        recent.addFirst(sample);
        if (recent.size() > LIMIT) recent.removeLast();
        var notes = new SurveyNotes(recent, 0);
        notes.save(stack);
        return notes;
    }

    static Component remember(ItemStack stack, ServerLevel level, DeepLodes lode, boolean spent,
                              BlockPos observer, BlockPos sampledAt, boolean stake) {
        var sample = measurement(level, lode, spent);
        var notes = read(stack);
        if (stake && lode.present() && !spent)
            return sample.description().copy().append(" · ").append(notes.recordStake(stack, level, sampledAt, sample));
        notes = notes.recordFirst(stack, sample);
        if (lode.present() && !spent) return sample.description();
        Component hint = spent ? notes.nearestSite(level, observer, sample.material, sample.geology, false) : null;
        if (hint == null) hint = notes.unrecordedEdge(level, observer, sampledAt, sample);
        if (hint == null && spent) hint = Component.translatable(MESSAGE + "resurvey");
        return hint == null ? sample.description() : sample.description().copy().append(" · ").append(hint);
    }

    /// 主井留在样点这一格的边列。满册时优先选仍会留在册内的后井，只有唯一候选将被挤掉才不写新页。
    private Component recordStake(ItemStack stack, ServerLevel level, BlockPos sample, Sample here) {
        int evicted = samples.size() == LIMIT && samples.stream().noneMatch(here::sameCell) ? LIMIT - 1 : -1;
        int best = DeepLodes.CELL_SIZE;
        Component hint = null, lastPage = null;
        for (Direction rear : Direction.Plane.HORIZONTAL) {
            int index = oreIndex(here.geology, here.dimension, here.x + rear.getStepX(), here.z + rear.getStepZ());
            if (index < 0 || samples.get(index).spentAtSample) continue;
            var ore = samples.get(index).material;
            int coordinate = rear.getAxis() == Direction.Axis.X ? sample.getX() : sample.getZ();
            int offset = Math.floorMod(coordinate, DeepLodes.CELL_SIZE);
            int steps = rear.getAxisDirection() == Direction.AxisDirection.POSITIVE
                    ? DeepLodes.CELL_SIZE - 1 - offset : offset;
            if (steps >= best || (index == evicted && hint != null)) continue;
            BlockPos head = sample.relative(rear, steps);
            Direction front = rear.getOpposite();
            if (!level.getWorldBorder().isWithinBounds(head.relative(rear))
                    || !level.getWorldBorder().isWithinBounds(head.relative(front))) continue;
            var facing = Component.translatable("hud.veilmatics." + front.getSerializedName());
            var name = Component.translatable("deposit.veilmatics." + ore.id());
            var candidate = steps == 0 ? Component.translatable(MESSAGE + "stake_here", facing, name)
                    : Component.translatable(MESSAGE + "stake",
                            Component.translatable("hud.veilmatics." + rear.getSerializedName()), steps, facing, name);
            if (index == evicted) lastPage = candidate;
            else {
                best = steps;
                hint = candidate;
            }
        }
        if (hint == null && lastPage != null)
            return Component.translatable(MESSAGE + "stake_kept").append(" · ").append(lastPage);
        recordFirst(stack, here);
        return hint == null ? Component.translatable(MESSAGE + "stake_none") : hint;
    }

    /// 只算跨过四条格边要走多远，不读取邻格的矿况。隔格伸手采样时改从样点计步。
    private @Nullable Component unrecordedEdge(ServerLevel level, BlockPos observer, BlockPos sampledAt, Sample here) {
        boolean inside = DeepLodes.cell(observer.getX()) == here.x && DeepLodes.cell(observer.getZ()) == here.z;
        BlockPos origin = inside ? observer : sampledAt;
        double best = Double.POSITIVE_INFINITY;
        Component step = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int cellX = here.x + side.getStepX();
            int cellZ = here.z + side.getStepZ();
            if (samples.stream().anyMatch(note -> note.geology == here.geology && note.dimension == here.dimension
                    && note.x == cellX && note.z == cellZ)) continue;
            double x = closest(cellX, origin.getX());
            double z = closest(cellZ, origin.getZ());
            if (!level.getWorldBorder().isWithinBounds(x + 0.5, z + 0.5)) continue;
            double dx = x - origin.getX();
            double dz = z - origin.getZ();
            double distance = Math.abs(dx) + Math.abs(dz);
            if (distance >= best) continue;
            best = distance;
            step = bearing(dx, dz);
        }
        if (step == null) return null;
        return Component.translatable(MESSAGE + (inside ? "untried" : "untried_from_sample"), step);
    }

    static Component locate(ItemStack stack, ServerLevel level, BlockPos observer, DeepLodes.Material material) {
        var name = Component.translatable("deposit.veilmatics." + material.id());
        var site = read(stack).nearestSite(level, observer, material, BiomeManager.obfuscateSeed(level.getSeed()), true);
        return site == null ? Component.translatable(MESSAGE + "no_match", name) : name.append(" · ").append(site);
    }

    /// 只在持矿主动寻址时比较旧点的原生品位。历史读数不代表当前余量。
    private @Nullable Component nearestSite(ServerLevel level, BlockPos observer, DeepLodes.Material material,
                                            long geology, boolean compareGrade) {
        record Site(Sample sample, double dx, double dz, double distance) {
            Component direction() { return bearing(dx, dz); }
        }
        Site nearest = null, richest = null;
        for (var other : samples) {
            if (other.spentAtSample || other.grade == 0 || other.material != material
                    || other.geology != geology || other.dimension != level.dimension())
                continue;
            double x = closest(other.x, observer.getX());
            double z = closest(other.z, observer.getZ());
            if (!level.getWorldBorder().isWithinBounds(x + 0.5, z + 0.5)) continue;
            double dx = x - observer.getX(), dz = z - observer.getZ();
            var site = new Site(other, dx, dz, Math.hypot(dx, dz));
            if (nearest == null || site.distance < nearest.distance) nearest = site;
            if (compareGrade && (richest == null || other.grade > richest.sample.grade
                    || other.grade == richest.sample.grade && site.distance < richest.distance)) richest = site;
        }
        if (nearest == null) return null;
        var close = nearest.sample;
        if (richest != null && richest.sample.grade > close.grade) {
            return Component.translatable(MESSAGE + "grade_choice", close.x, close.z, close.quality(), nearest.direction(),
                    richest.sample.quality(), richest.direction());
        }
        return Component.translatable(MESSAGE + "replacement", close.x, close.z, nearest.direction());
    }

    static Component next(ItemStack stack, ServerLevel level, BlockPos observer) {
        var notes = read(stack);
        int size = notes.samples.size();
        if (size == 0) return Component.translatable(MESSAGE + "no_notes");
        int current = notes.page % size;
        if (size > 1) notes.turned(current).save(stack);
        var sample = notes.samples.get(current);
        boolean local = sample.dimension == level.dimension() && sample.geology == BiomeManager.obfuscateSeed(level.getSeed());
        return notes.history(current, local ? sample.toward(level, observer) : null);
    }

    private SurveyNotes turned(int current) {
        return samples.size() == 1 ? this : new SurveyNotes(samples, (current + 1) % samples.size());
    }

    private Component history(int current, @Nullable Component direction) {
        var history = Component.translatable(MESSAGE + "history", current + 1, samples.size(), samples.get(current).description());
        return direction == null ? history : history.append(" · ").append(direction);
    }

    static GeologicSamplerItem.@Nullable Trail preview(ItemStack stack, Level level, BlockPos observer) {
        var notes = read(stack);
        if (notes.samples.isEmpty()) return null;
        int current = notes.page % notes.samples.size();
        var sample = notes.samples.get(current);
        if (sample.dimension != level.dimension() || sample.spentAtSample || sample.grade == 0
                || sample.material == DeepLodes.Material.NONE) return null;
        var direction = sample.toward(level, observer);
        if (direction == null) return null;
        return new TrailPage(sample, notes.turned(current), notes.history(current, direction));
    }

    /// A new reading can contain the shaft or reserve as an appended hint.
    /// Match the leading result and the *same tool's* first page, never the
    /// extra hints. A receipt alone cannot reveal another cell or an older seed.
    static GeologicSamplerItem.@Nullable Trail reported(ItemStack stack, Level level, Component receipt) {
        var notes = read(stack);
        if (notes.samples.isEmpty() || notes.page != 0) return null;
        var sample = notes.samples.getFirst();
        if (sample.dimension != level.dimension()
                || !(receipt.getContents() instanceof TranslatableContents actual)
                || !(sample.description().getContents() instanceof TranslatableContents expected)
                || !actual.getKey().equals(expected.getKey()) || actual.getFallback() != null) return null;
        var got = actual.getArgs();
        var fields = expected.getArgs();
        if (got.length != fields.length) return null;
        for (int i = 0; i < fields.length; i++) {
            if (fields[i].equals(got[i])) continue;
            if (!(fields[i] instanceof Number) || !fields[i].toString().equals(got[i])) return null;
        }
        return new TrailPage(sample, notes, receipt);
    }

    private record TrailPage(Sample sample, SurveyNotes after, Component expected) implements GeologicSamplerItem.Trail {
        @Override
        public GeologicSamplerItem.Sample selected() {
            return sample.point();
        }

        @Override
        public List<GeologicSamplerItem.Sample> chart(Level level) {
            return after.samples.stream()
                    .filter(s -> s.dimension == level.dimension() && s.geology == sample.geology)
                    .map(Sample::point).toList();
        }

        @Override
        public boolean matches(ItemStack sampler) {
            return after.equals(read(sampler));
        }

        @Override
        public @Nullable Component guide(Level level, BlockPos observer) {
            var direction = sample.toward(level, observer);
            return direction == null ? null : Component.translatable(MESSAGE + "trail", direction);
        }
    }

    /// 指向最近的格内方块，不把矿格中心当作唯一井位。
    private static double closest(int cell, int coordinate) {
        double first = (double) cell * DeepLodes.CELL_SIZE;
        return Math.clamp((double) coordinate, first, first + DeepLodes.CELL_SIZE - 1);
    }

    static Component bearing(double dx, double dz) {
        if (dx == 0 && dz == 0) return Component.translatable(MESSAGE + "inside");
        int octant = (int) Math.round(Math.atan2(dx, -dz) / (Math.PI / 4));
        var direction = Component.translatable(MESSAGE + "bearing." + BEARINGS[Math.floorMod(octant, BEARINGS.length)]);
        return Component.translatable(MESSAGE + "bearing", direction, Math.round(Math.hypot(dx, dz)));
    }
}
