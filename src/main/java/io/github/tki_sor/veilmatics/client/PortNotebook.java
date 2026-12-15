package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.Map;
import net.neoforged.fml.loading.FMLPaths;
import org.jspecify.annotations.Nullable;

/// Drawings contain no world positions. The server checks the chosen faces anew on every use.
public final class PortNotebook {
    private static final Path PATH = FMLPaths.CONFIGDIR.get().resolve("veilmatics-sockets.txt");
    private static final Map<PortStencil, PortPlan> designs = read();

    private PortNotebook() {}

    public static @Nullable PortPlan get(PortStencil machine) { return designs.get(machine); }

    public static boolean keep(PortPlan plan) {
        var next = new EnumMap<>(designs);
        next.put(plan.machine(),plan);
        StringBuilder out = new StringBuilder();
        next.forEach((type,entry) -> out.append(type.name()).append('=').append(entry.code()).append('\n'));
        try {
            var tmp = PATH.resolveSibling(PATH.getFileName()+".tmp");
            Files.writeString(tmp,out);
            Files.move(tmp,PATH,StandardCopyOption.REPLACE_EXISTING);
            designs.put(plan.machine(),plan);
            return true;
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Could not save Veilmatics drawing",ex);
            return false;
        }
    }

    private static Map<PortStencil, PortPlan> read() {
        var loaded = new EnumMap<PortStencil, PortPlan>(PortStencil.class);
        if (Files.notExists(PATH)) return loaded;
        try (var reader = Files.newBufferedReader(PATH)) {
            for (String line; (line=reader.readLine()) != null;) {
                int split = line.indexOf('=');
                if (split <= 0) continue;
                try {
                    var kind = PortStencil.valueOf(line.substring(0,split));
                    var code = Integer.parseInt(line.substring(split+1));
                    loaded.put(kind,new PortPlan(kind,code));
                } catch (IllegalArgumentException invalid) {
                    LogUtils.getLogger().warn("Skipped an incompatible machine drawing");
                }
            }
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Could not open Veilmatics drawings",ex);
        }
        return loaded;
    }
}
