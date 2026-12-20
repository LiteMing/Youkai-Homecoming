package dev.xkmc.youkaishomecoming.content.spell.runtime;

import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions.*;
import dev.xkmc.youkaishomecoming.content.spell.mover.AttachedMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.OwnerOrbitMover;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHelper;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ProjectileHealthEntity;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Track-local numbers and vectors. A child emitter prepares its own shots with
 * its own RNG, but the root still owns damaging output and erasure. */
public final class TrackContext extends SpellContext {
	private final TrackFrame state;
	private final SpellContext root;

	TrackContext(SpellContext ctx, TrackFrame frame) {
		this(ctx, frame, ctx.holder());
	}

	private TrackContext(SpellContext ctx, TrackFrame frame, CardHolder source) {
		super(source, ctx.definition(), ctx.runtime(), ctx.difficulty());
		root = ctx;
		state = frame;
	}

	@Override public double getVariable(String key) {
		return switch (key) {
			case "track_tick" -> state.tick;
			case "cycles_left" -> state.cycles;
			case "emitter_tick" -> state.emitterTick;
			case "caster_health" -> root.self().getHealth();
			case "health_fraction" -> getVariable("caster_health") / root.self().getMaxHealth();
			case "mirror_radius" -> YHModConfig.COMMON.marisaMirrorOrbitRadius.get();
			case "mirror_speed" -> YHModConfig.COMMON.marisaMirrorOrbitSpeed.get();
			case "mirror_turn" -> YHModConfig.COMMON.marisaMirrorAimSpeed.get();
			default -> state.values.containsKey(key) ? state.values.get(key) : root.getVariable(key);
		};
	}

	@Override public java.util.Map<String, Double> variables() {
		var visible = new java.util.HashMap<>(root.variables());
		visible.putAll(state.values);
		for (String key : java.util.List.of("track_tick", "emitter_tick", "cycles_left"))
			visible.put(key, getVariable(key));
		return java.util.Map.copyOf(visible);
	}

	@Override public void setVariable(String key, double value) { state.values.put(key, value); }
	@Override public boolean shouldAbortActionList() { return state.finished || super.shouldAbortActionList(); }
	public void end() { state.finished = true; }

	public boolean hasVector(String key) {
		return dev.xkmc.youkaishomecoming.content.spell.action.TrackActions.readOnlyVector(key) || state.vectors.containsKey(key);
	}

	public Vec3 vector(String key) {
		return switch (key) {
			case "center" -> holder().center();
			case "forward" -> holder().forward();
			case "target" -> holder().target() == null ? holder().center() : holder().target();
			case "to_target" -> vector("target").subtract(holder().center()).normalize();
			case "facing" -> state.facing;
			case "zero" -> Vec3.ZERO;
			default -> state.vectors.getOrDefault(key, Vec3.ZERO);
		};
	}

	public void calculate(Vector node) {
		if (!TrackQueue.trusted(root) && node.operation() == Operation.GROUND) return;
		if (!hasVector(node.source()) || ((node.operation() == Operation.ADD || node.operation() == Operation.APPROACH)
				&& !hasVector(node.other()))) return;
		Vec3 a = vector(node.source());
		double x = node.x().get(this), y = node.y().get(this), z = node.z().get(this);
		double scale = node.scale().get(this);
		Vec3 value = switch (node.operation()) {
			case COPY -> a;
			case ADD -> a.add(vector(node.other()));
			case OFFSET -> a.add(x, y, z);
			case NORMALIZE -> a.normalize();
			case PLANE -> DanmakuHelper.getOrientation(a).asNormal().rotateDegrees(x);
			case ROTATE -> DanmakuHelper.getOrientation(a).rotateDegrees(x, y);
			case APPROACH -> {
				if (holder().target() == null && "to_target".equals(node.other())) yield a;
				var b = vector(node.other());
				double distance = a.distanceTo(b);
				yield distance == 0 || x <= 0 ? a : a.lerp(b, distance < x ? 1 : x / distance);
			}
			case GROUND -> {
				BlockPos air = BlockPos.containing(a);
				int h = self().level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, air).getY();
				if (h < air.getY() - x) yield a.add(0, -x, 0);
				yield h < air.getY() ? new Vec3(a.x, h + y, a.z) : a;
			}
		};
		Vec3 result = value.scale(scale);
		state.vectors.put(node.out(), Double.isFinite(result.lengthSqr()) ? result : Vec3.ZERO);
	}

	public void velocity(String direction, double speed) {
		if (!hasVector(direction) || !TrackQueue.trusted(root)) return;
		if (!holder().allowsSpellMovement()) return;
		holder().claimSpellMovement();
		if (Double.isFinite(speed)) self().setDeltaMovement(speed == 0 ? Vec3.ZERO : vector(direction).scale(speed));
	}

	private static final DyeColor[] COLORS = DyeColor.values();

	private DyeColor color(String palette, Selection mode, int index) {
		if ("*".equals(palette)) {
			var colors = COLORS;
			return colors[select(mode, index, colors.length)];
		}
		if (mode == Selection.INDEX && !palette.contains(","))
			return DyeColor.byName(palette.trim().toLowerCase(Locale.ROOT), DyeColor.WHITE);
		String[] names = palette.split(",");
		if (names.length == 0) return DyeColor.WHITE;
		var value = names[select(mode, index, names.length)].trim();
		return DyeColor.byName(value.toLowerCase(Locale.ROOT), DyeColor.WHITE);
	}

	private int select(Selection mode, int index, int size) {
		return switch (mode) {
			case INDEX -> Math.floorMod(index, size);
			case RANDOM -> holder().random().nextInt(size);
			case COIN -> holder().random().nextBoolean() ? 0 : Math.min(1, size - 1);
		};
	}

	/** Mirror shots use their own source and RNG, but the encounter owns their output. */
	public CardHolder outputHolder() {
		return root.holder();
	}

	public void laser(Laser node) {
		int life = (int) node.life().get(this);
		if (life <= 0 || !hasVector(node.position()) || !hasVector(node.direction())) return;
		var color = color(node.palette(), node.selection(), (int) node.index().get(this));
		var laser = holder().prepareLaser(life, vector(node.position()),
				vector(node.direction()), (float) node.length().get(this), YHDanmaku.Laser.LASER, color);
		if (runtime().hasPlayerPermissions()) laser.setSourceSpellId(definition().id);
		int warning = Math.max(0, (int) node.warning().get(this)), fadeIn = Math.max(0, (int) node.fadeIn().get(this));
		int active = Math.max(0, (int) node.active().get(this)), fadeOut = Math.max(0, (int) node.fadeOut().get(this));
		long total = (long) warning + fadeIn + active + fadeOut;
		if (total > Integer.MAX_VALUE) return;
		laser.setupTime(warning, fadeIn, total == 0 ? life : active, fadeOut);
		if (node.attachment() == Attachment.CASTER) laser.mover = new AttachedMover();
		if (node.attachment() == Attachment.ORBIT && state.emitter != null)
			laser.mover = new OwnerOrbitMover(state.radius, state.speed, state.phase + state.speed * state.emitter.tickCount, 0);
		holder().shoot(laser);
	}

	public void orbit(Orbit node) {
		if (!hasVector(node.direction()) || !TrackQueue.trusted(root) || holder() != root.holder() || state.orbitActive) return;
		var level = self().level();
		if (level instanceof ServerLevel server) state.level = server;
		else if (!(holder() instanceof PreviewCardHolder)) return;
		state.orbitActive = true;
		if (!state.attempted) {
			state.attempted = true;
			var data = new ShooterData(ShooterData.EMPTY.health(), 0, Math.max(1, (int) node.lifetime().get(this)),
					ShooterData.DEFAULT_CIRCLE, false);
			var entity = holder().prepareShooter(data, new SpellCard());
			var direction = vector(node.direction());
			state.phase = Math.atan2(-direction.z, -direction.x);
			state.speed = node.speed().get(this) * (!node.randomSign() || entity.random().nextBoolean() ? 1 : -1);
			state.radius = node.radius().get(this);
			var mover = new OwnerOrbitMover(state.radius, state.speed, state.phase, -entity.getBbHeight() / 2);
			Vec3 spawn = mover.at(holder().center(), 0);
			if (!ProjectileHealthEntity.canOccupyPosition(level, spawn)) return;
			entity.inheritDamageFrom(holder());
			entity.setInvulnerable(true);
			entity.setDanmakuDeathMode(DanmakuDeathMode.DRAIN);
			entity.setPos(spawn);
			entity.mover = mover;
			state.facing = direction.scale(-1).normalize();
			state.goal = randomDirection(entity);
			face(entity);
			holder().shoot(entity);
			state.emitter = entity;
			state.emitterId = entity.getUUID();
		}
		var entity = state.resolve();
		if (entity == null || entity.isRemoved()) return;
		if (state.emitterTick > node.delay().get(this)) {
			turn(entity, node.turn().get(this));
			face(entity);
		}
		new TrackContext(root, state, entity).executeList(node.body());
		state.emitterTick++;
	}

	private void turn(ShooterEntity entity, double limit) {
		Vec3 a = state.facing, b = state.goal;
		double dot = Math.max(-1, Math.min(1, a.dot(b)));
		if (Math.acos(dot) <= limit) {
			state.facing = b;
			state.goal = randomDirection(entity);
		} else {
			Vec3 tangent = b.subtract(a.scale(dot));
			if (tangent.lengthSqr() < 1.0e-12) {
				Vec3 axis = Math.abs(a.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
				tangent = a.cross(axis);
			}
			state.facing = a.scale(Math.cos(limit)).add(tangent.normalize().scale(Math.sin(limit))).normalize();
		}
	}

	private static Vec3 randomDirection(ShooterEntity entity) {
		double y = entity.random().nextDouble() * 2 - 1;
		double angle = entity.random().nextDouble() * Math.PI * 2;
		double horizontal = Math.sqrt(Math.max(0, 1 - y * y));
		return new Vec3(Math.cos(angle) * horizontal, y, Math.sin(angle) * horizontal);
	}

	private void face(ShooterEntity entity) {
		Vec3 dir = state.facing;
		float yaw = dir.horizontalDistanceSqr() < 1.0e-12 ? entity.getYRot()
				: (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance()));
		entity.setYRot(yaw);
		entity.setYHeadRot(yaw);
		entity.setYBodyRot(yaw);
		entity.setXRot(pitch);
	}
}
