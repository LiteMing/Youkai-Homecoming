package dev.xkmc.youkaishomecoming.compat.ysm;

import net.minecraft.world.entity.LivingEntity;
import java.util.Map;
import java.util.WeakHashMap;

/** Isolated scene-preview inputs; all preset and animation resolution belongs to OYSM. */
public final class YsmClientPresentation {
    private static final Map<LivingEntity, Map<String, Float>> PREVIEWS = new WeakHashMap<>();
    private YsmClientPresentation() { }
    public static void preview(LivingEntity entity, Map<String, Float> parameters) { PREVIEWS.put(entity, Map.copyOf(parameters)); }
    public static boolean isPreview(LivingEntity entity) { return PREVIEWS.containsKey(entity); }
    public static Map<String, Float> previewParameters(LivingEntity entity) { return PREVIEWS.get(entity); }
    public static void forgetPreview(LivingEntity entity) { PREVIEWS.remove(entity); }
    public static void clear() { PREVIEWS.clear(); }
}
