package dev.xkmc.youkaishomecoming.compat.ysm;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.xkmc.youkaishomecoming.compat.furniture.FurnitureSleepCompat;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiRenderer;
import dev.xkmc.youkaishomecoming.content.entity.reimu.ReimuRenderer;
import dev.xkmc.youkaishomecoming.content.entity.fairy.CirnoRenderer;
import dev.xkmc.youkaishomecoming.content.entity.rumia.RumiaRenderer;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterRenderer;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import java.util.List;
import rip.ysm.api.client.ExternalModelRenderAPI;
import rip.ysm.api.client.EntityPresentationClientAPI;
import rip.ysm.api.entity.EntityModelBindingAPI;

/** YH gameplay policy and host-renderer delegation over the public OYSM API. */
public final class YSMClientCompat {
    private static int delegatedRenderDepth;
    private static boolean registered;
    private static boolean guiContextResolved;
    private static java.lang.reflect.Method guiContextIsGui;
    private YSMClientCompat() { }
    public static boolean isLoaded() { return YsmOpenYsmSupport.available(); }
    public static boolean isDelegatingRender() { return delegatedRenderDepth > 0; }
    public static boolean isGuiRenderContext() {
        if (!isLoaded()) return false;
        if (!guiContextResolved) {
            guiContextResolved = true;
            try {
                Class<?> ctx = Class.forName("rip.ysm.api.client.PresentationRenderContext");
                guiContextIsGui = ctx.getMethod("isGui");
            } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ignored) {
                guiContextIsGui = null;
            }
        }
        if (guiContextIsGui == null) return false;
        try { return Boolean.TRUE.equals(guiContextIsGui.invoke(null)); }
        catch (ReflectiveOperationException | LinkageError ignored) { return false; }
    }
    public static void register() {
        if (registered || !isLoaded()) return;
        registered = true;
        EntityPresentationClientAPI.registerHostRenderer("youkaishomecoming",
                renderer -> renderer instanceof GeneralYoukaiRenderer<?> || renderer instanceof ReimuRenderer
                        || renderer instanceof CirnoRenderer || renderer instanceof RumiaRenderer
                        || renderer instanceof ShooterRenderer<?>);
        EntityPresentationClientAPI.registerSignalProvider("youkaishomecoming", (entity, model) -> {
            if (!(entity instanceof LivingEntity living)) {
                var preset = projectilePreset(entity, model);
                return preset == null ? null : new rip.ysm.api.PresentationSignalAPI.Snapshot(List.of(), List.of(),
                        preset.parameters(), rip.ysm.api.PresentationSignalAPI.Constraints.NONE);
            }
            var states = new java.util.ArrayList<rip.ysm.api.PresentationSignalAPI.State>();
            var events = new java.util.ArrayList<rip.ysm.api.PresentationSignalAPI.Occurrence>();
            boolean protectedBody = isBeatenProjection(living);
            float resting = protectedBody ? 1 : 0;
            if (entity instanceof YsmRenderOverrideTarget target && !isYoukaiSleeping(living)) {
                var signals = target.getYsmSignals();
                var phase = signals.state();
                long since = signals.stateAt();
                long now = target.getYsmPresentationTime();
                if (living instanceof YoukaiEntity youkai) {
                    if (youkai.isBeaten()) {
                        phase = switch (youkai.getBeatenPhase()) {
                            case YoukaiEntity.BEATEN_DEFEAT -> YsmPresentationSignals.Trigger.DEFEAT;
                            case YoukaiEntity.BEATEN_FALLING -> YsmPresentationSignals.Trigger.FALLING;
                            default -> YsmPresentationSignals.Trigger.PRONE;
                        };
                        since = Math.max(0, now - youkai.getBeatenPhaseTicks());
                    } else if (phase.beaten()) phase = YsmPresentationSignals.Trigger.IDLE;
                }
                protectedBody |= phase.beaten();
                if (phase.beaten()) {
                    float age = Math.max(0, now - since);
                    resting = switch (phase) {
                        case DEFEAT -> Math.min(0.5f, age / YoukaiEntity.DEFEAT_ANIMATION_TICKS * 0.5f);
                        case FALLING -> 0.5f + Math.min(0.5f, age / YoukaiEntity.FALL_ANIMATION_MIN_TICKS * 0.5f);
                        default -> 1;
                    };
                }
                states.add(new rip.ysm.api.PresentationSignalAPI.State(phase.id(), since));
                if (!protectedBody) {
                    if (signals.combatMode().trigger() != null) states.add(new rip.ysm.api.PresentationSignalAPI.State(
                            signals.combatMode().trigger().id(), signals.combatModeAt()));
                    signals.events().forEach((key, event) -> {
                        if ((key == YsmPresentationSignals.Trigger.ENTER_COMBAT || key == YsmPresentationSignals.Trigger.SPELL_SWITCH) && !signals.combat()) return;
                        events.add(new rip.ysm.api.PresentationSignalAPI.Occurrence(key.id(), event.at(), event.sequence()));
                    });
                }
            }
            var parameters = YsmClientPresentation.previewParameters(living);
            if (parameters == null) {
                var binding = YSMCompatConfig.defaultBinding(net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
                parameters = binding != null && YsmModelPaths.same(binding.modelId(), model) ? binding.parameters() : java.util.Map.of();
            }
            if (entity instanceof ShooterEntity shooter && shooter.hasYsmProjectile()) {
                var preset = projectilePreset(shooter, model);
                if (preset != null) {
                    var merged = new java.util.LinkedHashMap<>(parameters);
                    merged.putAll(preset.parameters());
                    parameters = merged;
                }
            }
            if (living instanceof net.minecraft.world.entity.player.Player player
                    && !isGuiRenderContext()
                    && dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.isVisualGlideActive(player)) {
                var merged = new java.util.LinkedHashMap<>(parameters);
                merged.put("v.yh_combat_glide", 1.0f);
                merged.put("v.yh_combat_boost", dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.isBoosting() ? 1.0f : 0.0f);
                merged.put("v.yh_combat_roll", dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.isRolling() ? 1.0f : 0.0f);
                merged.put("v.yh_combat_roll_angle", dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.getRollAngleDegrees());
                parameters = merged;
            }
            return new rip.ysm.api.PresentationSignalAPI.Snapshot(states, events, parameters,
                    new rip.ysm.api.PresentationSignalAPI.Constraints(protectedBody, resting));
        });
    }
    public static boolean delegateRender(LivingEntity entity, float yaw, float tick, PoseStack pose, MultiBufferSource buffer, int light) {
        if (!isLoaded() || delegatedRenderDepth > 0) return false;
        register();
        String model = entity instanceof YsmRenderOverrideTarget target ? target.getYsmModelOverride() : "";
        String texture = entity instanceof YsmRenderOverrideTarget target ? target.getYsmTextureOverride() : "";
        var binding = EntityModelBindingAPI.effective(entity);
        if (model.isBlank()) model = binding.getString("model");
        if (texture.isBlank()) texture = binding.getString("texture");
        if (model.isBlank()) return false;
        delegatedRenderDepth++;
        try {
            String clip = entity instanceof YsmRenderOverrideTarget target && !isYoukaiSleeping(entity)
                    ? target.getYsmAnimationOverride() : null;
            if (isYoukaiSleeping(entity) && Float.isFinite(FurnitureSleepCompat.sleepingYaw(entity))) clip = "sleep";
            if (entity instanceof ShooterEntity shooter && shooter.hasYsmProjectile()) clip = shooterClip(shooter);
            if (YsmClientPresentation.isPreview(entity) && entity instanceof YsmRenderOverrideTarget target)
                EntityPresentationClientAPI.previewSignals(entity, model, clip, target.getYsmPresentationTime());
            return ExternalModelRenderAPI.render(entity, model, texture, clip, yaw, entity.getXRot(), tick, pose, buffer, light);
        } finally { delegatedRenderDepth--; }
    }
    private static boolean isYoukaiSleeping(LivingEntity entity) {
        return entity instanceof YoukaiEntity && entity.isSleeping();
    }
    public static List<String> loadedModelIds() { return isLoaded() ? ExternalModelRenderAPI.getLoadedModelReferences() : List.of(); }
    public static List<String> loadedTextureNames(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelTextureNames(model) : List.of(); }
    public static List<String> loadedAnimationNames(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelAnimationNames(model) : List.of(); }
    public static List<String> loadedPresetIds(String model) {
        return isLoaded() ? rip.ysm.api.ExternalPresetAPI.presets(model).stream()
                .map(rip.ysm.api.ExternalPresetAPI.Preset::id).sorted().toList() : List.of();
    }
    /** Resolve the native OYSM catalog; explicit runtime requests and clips take precedence. */
    static String shooterClip(ShooterEntity shooter) {
        String override = shooter.getYsmAnimationOverride();
        if (!override.isBlank()) return override;
        if (!shooter.ysmProjectileClip().isBlank()) return shooter.ysmProjectileClip();
        var preset = rip.ysm.api.ExternalPresetAPI.find(shooter.ysmProjectileModel(), shooter.ysmProjectilePreset());
        return preset == null ? "" : preset.clip();
    }
    static rip.ysm.api.ExternalPresetAPI.Preset projectilePreset(net.minecraft.world.entity.Entity entity, String model) {
        String id = entity instanceof ShooterEntity shooter ? shooter.ysmProjectilePreset()
                : entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity bullet ? bullet.ysmProjectilePreset()
                : entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser ? laser.ysmProjectilePreset() : "";
        return id.isBlank() ? null : rip.ysm.api.ExternalPresetAPI.find(model, id);
    }
    static String projectileClip(net.minecraft.world.entity.Entity entity, String model) {
        if (entity instanceof ShooterEntity shooter) return shooterClip(shooter);
        String clip = entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity bullet ? bullet.ysmProjectileClip()
                : entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser ? laser.ysmProjectileClip() : "";
        var preset = projectilePreset(entity, model);
        return !clip.isBlank() || preset == null ? clip : preset.clip();
    }
    public static String defaultTextureName(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelDefaultTextureName(model) : "default"; }
    static boolean isBeatenProjection(LivingEntity entity) {
        return entity instanceof YoukaiEntity youkai && youkai.isBeaten() || entity.hasEffect(YHEffects.BEATEN.get());
    }
}
