package dev.xkmc.youkaishomecoming.content.spell.runtime;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per invocation, including repeated starts of the same declaration on one tick. */
final class TrackFrame {
	final String name;
	final Map<String, Double> values = new HashMap<>();
	final Map<String, Vec3> vectors = new HashMap<>();
	int tick, cycles, emitterTick;
	boolean finished, orbitActive, attempted;
	ShooterEntity emitter;
	ServerLevel level;
	UUID emitterId;
	double radius, speed, phase;
	Vec3 facing = Vec3.ZERO, goal = Vec3.ZERO;

	TrackFrame(String name, int cycles, Vec3 aim) {
		this.name = name;
		this.cycles = cycles;
		vectors.put("aim", aim);
	}

	ShooterEntity resolve() {
		if (emitter == null && emitterId != null && level != null
				&& level.getEntity(emitterId) instanceof ShooterEntity found) emitter = found;
		return emitter;
	}

	void stop(DanmakuDeathMode mode) {
		var entity = resolve();
		if (entity != null && !entity.isRemoved()) {
			entity.setDanmakuDeathMode(mode);
			entity.discard();
		}
		emitter = null;
		emitterId = null;
	}

	private static CompoundTag vector(Vec3 v) {
		var tag = new CompoundTag();
		tag.putDouble("x", v.x);
		tag.putDouble("y", v.y);
		tag.putDouble("z", v.z);
		return tag;
	}

	private static Vec3 vector(CompoundTag tag) {
		return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
	}

	CompoundTag save() {
		var tag = new CompoundTag();
		tag.putString("Name", name);
		tag.putInt("Tick", tick);
		tag.putInt("Cycles", cycles);
		var numbers = new CompoundTag();
		values.forEach(numbers::putDouble);
		tag.put("Values", numbers);
		var directions = new CompoundTag();
		vectors.forEach((k,v) -> directions.put(k, vector(v)));
		tag.put("Vectors", directions);
		tag.putBoolean("Attempted", attempted);
		if (emitterId != null) {
			tag.putUUID("Emitter", emitterId);
			tag.putInt("EmitterTick", emitterTick);
			tag.putDouble("Radius", radius);
			tag.putDouble("Speed", speed);
			tag.putDouble("Phase", phase);
			tag.put("Facing", vector(facing));
			tag.put("Goal", vector(goal));
		}
		return tag;
	}

	static TrackFrame load(CompoundTag tag) {
		var f = new TrackFrame(tag.getString("Name"), Math.max(1, Math.min(1024, tag.getInt("Cycles"))), Vec3.ZERO);
		f.tick = Math.max(0, Math.min(35999, tag.getInt("Tick")));
		var values = tag.getCompound("Values");
		for (var key : values.getAllKeys()) f.values.put(key, values.getDouble(key));
		var vectors = tag.getCompound("Vectors");
		for (var key : vectors.getAllKeys()) f.vectors.put(key, vector(vectors.getCompound(key)));
		f.attempted = tag.getBoolean("Attempted");
		if (tag.hasUUID("Emitter")) {
			f.emitterId = tag.getUUID("Emitter");
			f.emitterTick = tag.getInt("EmitterTick");
			f.radius = tag.getDouble("Radius");
			f.speed = tag.getDouble("Speed");
			f.phase = tag.getDouble("Phase");
			f.facing = vector(tag.getCompound("Facing"));
			f.goal = vector(tag.getCompound("Goal"));
		}
		return f;
	}
}
