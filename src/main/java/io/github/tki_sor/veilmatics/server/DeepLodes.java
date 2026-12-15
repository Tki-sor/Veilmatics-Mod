package io.github.tki_sor.veilmatics.server;

/// 主世界的深矿底图。每格共用一份初始储量，单位是一份粗矿，与地表方块无关。
public record DeepLodes(int cellX, int cellZ, Material material, int grade, int initialUnits) {
    public static final int CELL_SIZE = 64;
    public static final int UNITS_PER_GRADE = 256;

    public enum Material {
        NONE("none"), IRON("iron"), COPPER("copper");

        private final String id;

        Material(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public boolean present() {
        return material != Material.NONE;
    }

    public static int cell(int blockCoordinate) {
        return Math.floorDiv(blockCoordinate, CELL_SIZE);
    }

    /// 输入方块坐标。分区和品位决定存档中的矿源，不能随配方平衡调整。
    public static DeepLodes at(long seed, int blockX, int blockZ) {
        int x = cell(blockX);
        int z = cell(blockZ);
        long sample = draw(seed ^ 0x644ce2175d42a36bL, x, z);
        Material material = materialAt(seed, x, z, sample);
        if (material == Material.NONE) return new DeepLodes(x, z, material, 0, 0);

        int grade = switch ((int) (sample >>> 3) & 7) {
            case 7 -> 3;
            case 4, 5, 6 -> 2;
            default -> 1;
        };
        int units = UNITS_PER_GRADE * grade + ((int) (sample >>> 6) & 255);
        return new DeepLodes(x, z, material, grade, units);
    }

    /// 每个 4×4 格矿区各留一处铁、铜，其余位置有 5/8 的机会是空格。
    private static Material materialAt(long seed, int x, int z, long sample) {
        long district = draw(seed ^ 0xa63f971b82c460deL, Math.floorDiv(x, 4), Math.floorDiv(z, 4));
        int slot = Math.floorMod(x, 4) + 4 * Math.floorMod(z, 4);
        int iron = (int) district & 15;
        int copper = (iron + 1 + (int) ((district >>> 4) % 15)) % 16;
        if (slot == iron) return Material.IRON;
        if (slot == copper) return Material.COPPER;
        return switch ((int) sample & 7) {
            case 0, 1 -> Material.IRON;
            case 2 -> Material.COPPER;
            default -> Material.NONE;
        };
    }

    private static long draw(long seed, int x, int z) {
        long position = ((long) x << 32) | Integer.toUnsignedLong(z);
        return mix(mix(seed) ^ position);
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
