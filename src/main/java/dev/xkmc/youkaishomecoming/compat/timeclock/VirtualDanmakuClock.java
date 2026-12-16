package dev.xkmc.youkaishomecoming.compat.timeclock;

import com.mojang.logging.LogUtils;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Optional;

/** Optional TimeClock 4.8 bridge for projectiles outside the vanilla entity tick list. */
public final class VirtualDanmakuClock {
	public static final byte NORMAL = 0, FROZEN = 1, GLOBAL_SLOW = 2, ENTITY_SLOW = 3;
	private static final VirtualDanmakuClock NORMAL_CLOCK = new VirtualDanmakuClock(null, false, false, 1, true);
	private static final @Nullable Api API = loadApi();
	private final @Nullable Object data;
	private final boolean checkFreeze, globalPaused, globalAdvance;
	private final float globalScale;

	private VirtualDanmakuClock(@Nullable Object data, boolean checkFreeze, boolean globalPaused,
								float globalScale, boolean globalAdvance) {
		this.data = data;
		this.checkFreeze = checkFreeze;
		this.globalPaused = globalPaused;
		this.globalScale = globalScale;
		this.globalAdvance = globalAdvance;
	}

	public static VirtualDanmakuClock capture(Level level) {
		if (API == null) return NORMAL_CLOCK;
		try {
			Object data = ((Optional<?>) API.data.invokeExact(level)).orElse(null);
			if (data == null) return NORMAL_CLOCK;
			float scale = (float) API.globalScale.invokeExact(data);
			boolean globalPaused = (boolean) API.globalPaused.invokeExact(data);
			boolean checkFreeze = globalPaused
					|| (boolean) API.activeBox.invokeExact(level)
					// With no box, only reverse mode can freeze this position.
					|| (boolean) API.positionFrozen.invokeExact(data, Vec3.ZERO)
					|| !((Map<?, ?>) API.freezeList.invokeExact(data)).isEmpty();
			return new VirtualDanmakuClock(data, checkFreeze, globalPaused, scale,
					scale >= 1 || (boolean) API.globalAdvance.invokeExact(data));
		} catch (Throwable ex) {
			throw failure(ex);
		}
	}

	/** Called on the game thread before a projectile is handed to a worker. */
	public boolean advance(SimplifiedProjectile projectile) {
		byte oldMode = projectile.virtualClockMode();
		byte mode = NORMAL;
		boolean advance = true;
		if (data != null && API != null) {
			try {
				Entity entity = projectile;
				boolean globalSlow = globalScale < 1;
				boolean slowed = API.entityClock.isInstance(entity) && (float) API.entityScale.invokeExact(entity) < 1;
				if (slowed) API.advanceEntityAxis.invokeExact(entity);
				if (checkFreeze && (boolean) API.frozen.invokeExact(data, entity)) {
					mode = FROZEN;
					advance = false;
				} else if ((globalSlow || slowed) && (boolean) API.pausable.invokeExact(data, entity)) {
					mode = globalSlow ? GLOBAL_SLOW : ENTITY_SLOW;
					advance = globalSlow ? globalAdvance : (boolean) API.entityAdvance.invokeExact(entity);
				}
			} catch (Throwable ex) {
				throw failure(ex);
			}
		}
		projectile.setVirtualClockMode(mode);
		// A phase change without a tick must not replay the previous movement segment.
		if (!advance && mode != oldMode) projectile.snapVirtualInterpolation();
		return advance;
	}

	public boolean advancesGlobalTick() {
		return globalAdvance && !globalPaused;
	}

	/** The level render event is already time-scaled. Exempt projectiles use the raw frame instead. */
	public float normalPartialTick(float levelPartialTick, float rawPartialTick) {
		return globalPaused || globalScale < 1 ? rawPartialTick : levelPartialTick;
	}

	public float globalPartialTick(float rawPartialTick) {
		try {
			if (data == null || API == null || globalScale >= 1) return rawPartialTick;
			return renderFraction((float) API.globalPartial.invokeExact(data, 0f), globalScale, rawPartialTick);
		} catch (Throwable ex) {
			throw failure(ex);
		}
	}

	public static float entityPartialTick(Entity entity, float rawPartialTick) {
		try {
			if (API == null) return rawPartialTick;
			return renderFraction((float) API.entityPartial.invokeExact(entity, 0f),
					(float) API.entityScale.invokeExact(entity), rawPartialTick);
		} catch (Throwable ex) {
			throw failure(ex);
		}
	}

	static float renderFraction(double phase, double scale, float rawPartialTick) {
		// The virtual tick advances at a whole game tick. Spread the segment across
		// that interval so the fractional axis cannot wrap before physics advances.
		if (scale >= 1) return rawPartialTick;
		// The public partial-tick API returns a float, which can round a phase just below 1 to 1.
		if (phase >= 1) return 1;
		double elapsed = Math.floor(phase / scale);
		double duration = elapsed + Math.ceil((1 - phase) / scale);
		return (float) Math.min(1, (elapsed + rawPartialTick) / duration);
	}

	private static IllegalStateException failure(Throwable ex) {
		if (ex instanceof Error error) throw error;
		return new IllegalStateException("TimeClock virtual danmaku clock failed", ex);
	}

	private record Api(MethodHandle data, MethodHandle globalScale, MethodHandle globalPaused, MethodHandle activeBox,
					   MethodHandle positionFrozen,
					   MethodHandle freezeList, MethodHandle globalAdvance, MethodHandle globalPartial,
					   MethodHandle frozen, MethodHandle pausable, Class<?> entityClock, MethodHandle entityScale,
					   MethodHandle advanceEntityAxis, MethodHandle entityAdvance, MethodHandle entityPartial) {}

	private static @Nullable Api loadApi() {
		var mods = ModList.get();
		if (mods == null || !mods.isLoaded("timeclock")) return null;
		try {
			Class<?> data = Class.forName("io.github.suel_ki.timeclock.core.data.TimeData");
			Class<?> helper = Class.forName("io.github.suel_ki.timeclock.core.helper.TimeFreezeHelper");
			Class<?> entityClock = Class.forName("io.github.suel_ki.timeclock.core.access.IEntityTimeData");
			var lookup = MethodHandles.publicLookup();
			var levelToData = lookup.findStatic(data, "get", MethodType.methodType(Optional.class, Level.class));
			var activeBox = lookup.findStatic(helper, "hasActiveTimeBox", MethodType.methodType(boolean.class, Level.class));
			var frozen = lookup.findStatic(helper, "shouldFreezeEntity", MethodType.methodType(boolean.class, data, Entity.class))
					.asType(MethodType.methodType(boolean.class, Object.class, Entity.class));
			var positionFrozen = lookup.findStatic(helper, "isPositionFrozen", MethodType.methodType(boolean.class, data, Vec3.class))
					.asType(MethodType.methodType(boolean.class, Object.class, Vec3.class));
			return new Api(levelToData, virtual(data, Object.class, "getTimeScale", float.class),
					virtual(data, Object.class, "isTimePaused", boolean.class), activeBox, positionFrozen,
					virtual(data, Object.class, "getFreezeList", Map.class),
					virtual(data, Object.class, "shouldTriggerVirtualTick", boolean.class),
					virtual(data, Object.class, "getVirtualPartialTick", float.class, float.class),
					frozen, virtual(data, Object.class, "isPauseableEntity", boolean.class, Entity.class), entityClock,
					virtual(entityClock, Entity.class, "getEntityTimeScale", float.class),
					virtual(entityClock, Entity.class, "timeclock$updateEntityVirtualAxis", void.class),
					virtual(entityClock, Entity.class, "shouldTriggerEntityVirtualTick", boolean.class),
					virtual(entityClock, Entity.class, "getEntityVirtualPartialTick", float.class, float.class));
		} catch (ReflectiveOperationException | LinkageError ex) {
			LogUtils.getLogger().warn("TimeClock virtual danmaku clock is unavailable", ex);
			return null;
		}
	}

	private static MethodHandle virtual(Class<?> owner, Class<?> receiver, String name, Class<?> result,
										Class<?>... arguments) throws ReflectiveOperationException {
		var signature = MethodType.methodType(result, arguments);
		return MethodHandles.publicLookup().findVirtual(owner, name, signature)
				.asType(signature.insertParameterTypes(0, receiver));
	}
}
