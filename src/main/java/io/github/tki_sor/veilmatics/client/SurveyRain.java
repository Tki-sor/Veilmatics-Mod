package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;

/// Keep the stock rain over the workshop, not inches from a raised lens.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SurveyRain {
    private SurveyRain() {}

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        var scene = event.getRenderState();
        var rain = scene.weatherRenderState;
        if (scene.customWeatherEffectRenderer != null || rain.rainColumns.isEmpty() || !CameraController.active()) return;
        var client = Minecraft.getInstance();
        if (event.getLevel() != client.level || event.getCamera() != client.gameRenderer.mainCamera()) return;
        var eye = event.getCamera().position();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        clearLens(rain, eye, eye.y - CameraController.focus(partial).y);
    }

    static void clearLens(WeatherRenderState weather, Vec3 eye, double height) {
        double lift = height - 2;
        if (lift <= 0) return;
        var rain = weather.rainColumns;
        int count = rain.size();
        if (count == 0) return;

        // The renderer shares one opacity across precipitation. Blend through biome edges.
        float mix = count / (float) (count + weather.snowColumns.size());
        float t = (float) Math.min(1, lift / 22);
        weather.intensity *= 1 - .42f * mix * t * (2 - t);

        // Trim only the camera end of nearby strips. The remaining drops keep their world
        // coordinates, light and phase, including the rain directly below a steep camera.
        double near = Math.min(Math.min(4.5, weather.radius * .45), lift * .4);
        for (int i = count - 1; i >= 0; --i) {
            var c = rain.get(i);
            double dx = c.x() + .5 - eye.x, dz = c.z() + .5 - eye.z;
            double depth = near * near - dx * dx - dz * dz;
            if (depth <= 0) continue;
            int top = (int) Math.floor(eye.y - Math.sqrt(depth));
            if (top <= c.bottomY()) rain.remove(i);
            else if (top < c.topY())
                rain.set(i, new ColumnInstance(c.x(), c.z(), c.bottomY(), top, c.uOffset(), c.vOffset(), c.lightCoords()));
        }
    }
}
