package dev.xkmc.youkaishomecoming.content.spell.game;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.spell.action.MarisaPatternAction;
import dev.xkmc.youkaishomecoming.content.spell.mover.AttachedMover;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.spell.mover.RectMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.TargetPosMover;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ProjectileHealthEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.ActualSpellCard;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.Ticker;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Mob;

import java.util.UUID;

@SerialClass
public class MarisaSpell extends ActualSpellCard {

	@SerialClass.SerialField
	private int cooldown;
	// 布尔变量：标记当前是否正在使用 EarthLight
	private boolean isEarthLightActive = false;
	private int debug = 0;
	@Override
	public void tick(CardHolder holder) {
		super.tick(holder); // 调用父类 tick 方法
		var target = holder.target();
		var vec = holder.targetVelocity();
		if (target == null) {
			cooldown = 0;
			return;
		}
		// 检查是否进入第三阶段
		if (holder.self() instanceof Mob mob) {

			boolean phase3 = mob.getHealth() / mob.getMaxHealth() <= 0.1;
			if (phase3 && !(debug ==1)) {
				 debug = 1;
				cooldown = 50; // 设置短暂冷却
				return;
			}
		}

		if (cooldown > 0) {
			cooldown--;
			return;
		}
		if (vec == null) return;

		var cen = holder.center();
		double dist = cen.distanceTo(target);
		boolean far = dist > 32;
		boolean close = dist < 12;
		boolean fast = vec.horizontalDistance() > 0.7;
		boolean r0 = holder.random().nextDouble() < 0.3;
		boolean r1 = holder.random().nextDouble() < 0.3;
		boolean r2 = holder.random().nextDouble() < 0.4;

		if (holder.self() instanceof Mob mob) {
			boolean phase1 = mob.getHealth() / mob.getMaxHealth() > 0.5;
			boolean phase2 = mob.getHealth() / mob.getMaxHealth() <= 0.5 && mob.getHealth() / mob.getMaxHealth() > 0.1;
			boolean phase3 = mob.getHealth() / mob.getMaxHealth() <= 0.1;
			// 新增条件：当玩家距离Boss超过56格时触发DashStarSpell
			if (dist > 56&&!phase3) {
				addTicker(new DashStarSpell(target.subtract(cen).normalize()));
					if (phase1) {
						cooldown = 140;
						return; // 避免同时触发其他符卡
					} else {
						cooldown = 200;
					}
				}
			if (phase1) {
				if(!r0 && (close || r1 || far && !fast)) {
					addTicker(new MasterSpark(target.subtract(cen).normalize()));
					cooldown = 100;
					isEarthLightActive = false;}
				else if (far && fast && !isEarthLightActive || r0 && !isEarthLightActive) {
					addTicker(new EarthLight());
					isEarthLightActive = true; // 标记 EarthLight 使用
					cooldown = 20;}
				else {
					addTicker(new BlackHole());
					cooldown = 150;
					isEarthLightActive = false;
				}}
			else if(phase2 && r2){
				addTicker(new EarthLight());
				cooldown = 20;
				addTicker(new MasterSpark(target.subtract(cen).normalize()));
				cooldown = 100;
			}else if(phase2)
			{addTicker(new DashStarSpell(target.subtract(cen).normalize()));
				addTicker(new BlackHole());
				cooldown = 150;
			}else if(phase3){
				addTicker(new BlackHole());
				addTicker(new MasterSpark(target.subtract(cen).normalize()));
				cooldown = 200;
			}
		}
	}
	/** The data-driven definition owns selection, while each cast retains its own ticker state. */
	public void enqueuePattern(CardHolder holder, MarisaPatternAction.Pattern pattern) {
		Vec3 target = holder.target();
		if (target == null) return;
		switch (pattern) {
			case BLACK_HOLE -> addTicker(new BlackHole());
			case DASH_STAR -> addTicker(new DashStarSpell(target.subtract(holder.center()).normalize()));
			case EARTH_LIGHT -> addTicker(new EarthLight());
			case MASTER_SPARK -> addTicker(new MasterSpark(target.subtract(holder.center()).normalize()));
			case ADVANCE -> throw new IllegalArgumentException("Advance is not an attack");
		}
	}

	public void advancePatterns(CardHolder holder) {
		super.tick(holder);
	}

	@Override
	public void reset() {
		for (var ticker : getTickers()) {
			if (ticker instanceof MasterSpark spark) spark.stopMirror(DanmakuDeathMode.CLEAR);
		}
		super.reset();
	}

	@SerialClass
	public static class DashStarSpell extends Ticker<MarisaSpell> {

		@SerialClass.SerialField
		private Vec3 target; // 冲刺目标方向
		@SerialClass.SerialField
		private int dashCount = 0; // 冲刺次数计数器
		@SerialClass.SerialField
		private int maxDashCount = 1; // 最大冲刺次数（1~3次）
		@SerialClass.SerialField
		private Vec3 dashDirection; // 当前冲刺方向

		public DashStarSpell() {
		}

		public DashStarSpell(Vec3 vec) {
			this.target = vec;
			this.maxDashCount = 1 + (int) (Math.random() * 2); // 随机1~3次
		}

		@Override
		public boolean tick(CardHolder holder, MarisaSpell card) {
			if (target == null) return true;

			var cen = holder.center();
			var tar = holder.target();

			if (tar == null) return true;
			if (maxDashCount < 1) maxDashCount = 1;
			if (dashDirection == null) {
				dashDirection = tar.subtract(cen).normalize();
			}

			// 如果当前冲刺次数未达到最大值，则继续冲刺
			if (dashCount < maxDashCount) {
				// 冲刺逻辑
				if (tick < 40) {
					// 在冲刺开始时记录玩家方向并加上随机偏移量
					if (tick == 0) {
						Vec3 playerDirection = tar.subtract(cen).normalize();
						double offsetX = (holder.random().nextDouble() - 0.5) * 0.1; // 随机偏移量
						double offsetY = (holder.random().nextDouble() - 0.5) * 0.1;
						this.dashDirection = playerDirection.add(offsetX, offsetY, 0).normalize();
					}

					// Boss向目标方向冲刺
					if (holder.allowsSpellMovement()) {
						holder.claimSpellMovement();
						holder.self().setDeltaMovement(dashDirection.scale(2.5));
					}
				} else if (tick == 40) {
					// 冲刺结束后停止移动
					if (holder.allowsSpellMovement()) {
						holder.claimSpellMovement();
						holder.self().setDeltaMovement(Vec3.ZERO);
					}
					dashCount++; // 增加冲刺次数
					tick = -1; // 重置tick，准备下一次冲刺
				}
			}

			// 在冲刺轨迹上释放星星弹幕
			if (tick < 40 && tick % 1 == 0) { // 每 tick释放一次弹幕
				var rand = holder.random();
				var o = DanmakuHelper.getOrientation(target);

				// 随机生成星星弹幕
				for (int i = 0; i < 5; i++) {
					double x = rand.nextDouble() * 60 - 30; // 更大的随机范围
					double y = rand.nextDouble() * 60 - 30;
					var vec = o.rotateDegrees(x, y);
					var v = rand.nextDouble() * 0.5 + 0.5; // 弹幕速度较慢

					// 随机颜色
					DyeColor color = DyeColor.values()[rand.nextInt(DyeColor.values().length)];

					var e = holder.prepareDanmaku(80, vec.scale(v),
							YHDanmaku.Bullet.STAR, color);
					e.setPos(cen.add(dashDirection.scale(i * 1.0 )));
					holder.shoot(e);
				}
			}

			super.tick(holder, card);
			return dashCount >= maxDashCount ; // 结束条件：冲刺次数达到最大值
		}
	}

	@SerialClass
	public static class BlackHole extends Ticker<MarisaSpell> {

		private static final DyeColor[] COLOR = {
				DyeColor.RED, DyeColor.YELLOW, DyeColor.GREEN, DyeColor.CYAN, DyeColor.BLUE
		};
		private static final double SPAWN_ROTATION = 7;
		private static final double EXPANSION = 0.2;
		private static final double VELOCITY_ROTATION = -4;
		private static final double ACCELERATION = 0.05;
		private static final double BASE_SPEED_SCALE = 0.8;

		@Override
		public boolean tick(CardHolder holder, MarisaSpell card) {
			double healthScale = holder.self().getHealth() <= holder.self().getMaxHealth() * 0.05 ? 0.5 : 1;
			var forward = holder.forward();
			var center = holder.center().add(forward.scale(-24));
			var plane = DanmakuHelper.getOrientation(forward).asNormal();

			double speedScale = tick < 40 ? 0.1 : 0.8;
			double accelerationScale = tick < 20 ? 0.5 : 0.9;
			Vec3 acc = forward.scale(ACCELERATION * accelerationScale * healthScale);

			for (int arm = 0; arm < COLOR.length; arm++) {
				for (int pair = 0; pair < 2; pair++) {
					double pairAngle = 24 * pair;
					Vec3 pos = center.add(plane.rotateDegrees(tick * SPAWN_ROTATION + 72 * arm + pairAngle)
							.scale(tick * EXPANSION));
					for (int index = 0; index < 2; index++) {
						double speed = 0.35 + pair * 0.2 + Math.sin(tick * 0.1 + arm) * 0.15;
						Vec3 dir = plane.rotateDegrees(tick * VELOCITY_ROTATION + 72 * index + pairAngle)
								.scale(speed * BASE_SPEED_SCALE * speedScale);

						var projectile = holder.prepareDanmaku(80, dir, YHDanmaku.Bullet.SPARK, COLOR[arm]);
						projectile.setPos(pos);
						projectile.mover = new RectMover(pos, dir, acc);
						holder.shoot(projectile);
					}
				}
			}
			super.tick(holder, card);
			return tick > 120;
		}
	}

	@SerialClass
	public static class EarthLight extends Ticker<MarisaSpell> {

		@Override
		public boolean tick(CardHolder holder, MarisaSpell card) {
			var tar = holder.target();
			if (tar == null) return true;
			var rand = holder.random();
			for (int i = 0; i < 2; i++) {
				double x = rand.nextGaussian() * 10;
				double z = rand.nextGaussian() * 10;
				var pos = tar.add(x, 0, z);
				BlockPos air = BlockPos.containing(pos);
				BlockPos ground = holder.self().level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, air);
				if (ground.getY() < air.getY() - 20) {
					pos = pos.add(0, -20, 0);
				} else if (ground.getY() < air.getY()) {
					pos = new Vec3(pos.x, ground.getY() - 1, pos.z);
				}
				Vec3 dir = new Vec3(rand.nextGaussian(), 5, rand.nextGaussian()).normalize();
				var color = rand.nextBoolean() ? DyeColor.RED : DyeColor.BLUE;
				var e = holder.prepareLaser(60, pos, dir, 80,
						YHDanmaku.Laser.LASER, color);
				holder.shoot(e);
			}
			super.tick(holder, card);
			return tick > 100;
		}
	}

	@SerialClass
	public static class MasterSpark extends Ticker<MarisaSpell> {

		@SerialClass.SerialField
		private Vec3 target;
		@SerialClass.SerialField private UUID mirrorId;
		@SerialClass.SerialField private boolean mirrorCreated;
		@SerialClass.SerialField private int mirrorTicks;
		@SerialClass.SerialField private Vec3 mirrorDirection, mirrorGoalDirection;
		private transient ShooterEntity mirror;
		private transient ServerLevel mirrorLevel;

		public MasterSpark() {

		}

		public MasterSpark(Vec3 vec) {
			this.target = vec;
		}

		@Override
		public boolean tick(CardHolder holder, MarisaSpell card) {
			if (target == null) {
				stopMirror(DanmakuDeathMode.CLEAR);
				return true;
			}
			// Charge and fire from a fixed position; ordinary flight resumes when this ticker ends.
			if (holder.allowsSpellMovement()) {
				holder.claimSpellMovement();
				holder.self().setDeltaMovement(Vec3.ZERO);
			}
			var cen = holder.center();
			boolean isPhase3 = holder.self().getHealth() <= holder.self().getMaxHealth() * 0.1;
			double speedMultiplier = isPhase3 ? 0.5 : 1.0; // 阶段3速度减半

			// 在tick == 0时发射激光
			if (tick == 0) {
				var e = holder.prepareLaser(1, cen, target, 80,
						YHDanmaku.Laser.LASER, DyeColor.YELLOW);
				e.setupTime(20, 1, 0, 2); // 23 ticks, warning only
				e.mover = new AttachedMover();
				holder.shoot(e);
			}

			// The main/ultimate spark retains its original target tracking and output.
			boolean isLowHealth = false;
			if (tick > 20) {
				var tar = holder.target();
				if (tar != null) {
					double maxMove = 0.02;
					var db = tar.subtract(cen).normalize();
					double dist = target.distanceTo(db);
					double perc = dist < maxMove ? 1 : maxMove / dist;
					target = target.lerp(db, perc);
				}
				isLowHealth = holder.self().getHealth() <= holder.self().getMaxHealth() / 10;
				emitSpark(holder, holder, target, isLowHealth, speedMultiplier);
			}

			boolean doubleSpark = holder.self().getHealth() <= holder.self().getMaxHealth() / 2
					&& holder.self().getHealth() > holder.self().getMaxHealth() / 10;
			if (doubleSpark) tickMirror(holder);
			else stopMirror(DanmakuDeathMode.DRAIN);

			super.tick(holder, card);
			boolean finished = tick > (isLowHealth ? 150 : 100);
			if (finished) stopMirror(DanmakuDeathMode.DRAIN);
			return finished;
		}

		private void tickMirror(CardHolder holder) {
			var level = holder.self().level();
			if (level instanceof ServerLevel server) {
				mirrorLevel = server;
			} else if (!(holder instanceof PreviewCardHolder)) {
				return;
			}
			if (!mirrorCreated) {
				mirrorCreated = true; // A destroyed/unavailable emitter must not respawn every tick.
				var config = YHModConfig.COMMON;
				var data = new ShooterData(ShooterData.EMPTY.health(), 0, Math.max(1, 101 - tick),
						ShooterData.DEFAULT_CIRCLE, false);
				var entity = holder.prepareShooter(data, new SpellCard());
				double phase = Math.atan2(-target.z, -target.x);
				double speed = config.marisaMirrorOrbitSpeed.get() * (entity.random().nextBoolean() ? 1 : -1);
				var orbit = new MirrorOrbitMover(config.marisaMirrorOrbitRadius.get(), speed, phase, -entity.getBbHeight() / 2);
				Vec3 spawn = orbit.at(holder.center(), 0);
				if (!ProjectileHealthEntity.canOccupyPosition(level, spawn)) return;
				entity.inheritDamageFrom(holder);
				entity.setInvulnerable(true);
				entity.setDanmakuDeathMode(DanmakuDeathMode.DRAIN);
				entity.setPos(spawn);
				entity.mover = orbit;
				Vec3 initialAim = target.scale(-1).normalize();
				mirrorDirection = initialAim;
				mirrorGoalDirection = randomDirection(entity);
				faceMirror(entity);
				holder.shoot(entity);
				mirror = entity;
				mirrorId = entity.getUUID();
				var warning = entity.prepareLaser(1, entity.center(), initialAim, 80, YHDanmaku.Laser.LASER, DyeColor.YELLOW);
				warning.setupTime(20, 1, 0, 2); // 23 ticks, warning only
				// A shooter's projectiles retain the root caster as owner. Reuse the orbit,
				// not AttachedMover, so the warning stays at the emitter rather than the boss.
				warning.mover = new MirrorOrbitMover(orbit.radius, orbit.speed, orbit.phase + orbit.speed * entity.tickCount, 0);
				entity.shoot(warning);
			}
			ShooterEntity entity = resolveMirror();
			if (entity == null || entity.isRemoved()) return;
			if (mirrorTicks > 20) {
				double maxTurn = YHModConfig.COMMON.marisaMirrorAimSpeed.get();
				double dot = Math.max(-1, Math.min(1, mirrorDirection.dot(mirrorGoalDirection)));
				if (Math.acos(dot) <= maxTurn) {
					mirrorDirection = mirrorGoalDirection;
					mirrorGoalDirection = randomDirection(entity);
				} else {
					Vec3 tangent = mirrorGoalDirection.subtract(mirrorDirection.scale(dot));
					if (tangent.lengthSqr() < 1.0e-12) {
						Vec3 axis = Math.abs(mirrorDirection.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
						tangent = mirrorDirection.cross(axis);
					}
					mirrorDirection = mirrorDirection.scale(Math.cos(maxTurn))
							.add(tangent.normalize().scale(Math.sin(maxTurn))).normalize();
				}
				// Keep harmful output in the root caster's virtual/erase/death pipeline.
				emitSpark(entity, holder, faceMirror(entity), false, 1.0);
			}
			mirrorTicks++;
		}

		private Vec3 randomDirection(ShooterEntity entity) {
			double y = entity.random().nextDouble() * 2 - 1;
			double angle = entity.random().nextDouble() * Math.PI * 2;
			double horizontal = Math.sqrt(Math.max(0, 1 - y * y));
			return new Vec3(Math.cos(angle) * horizontal, y, Math.sin(angle) * horizontal);
		}

		private Vec3 faceMirror(ShooterEntity entity) {
			float yaw = mirrorDirection.horizontalDistanceSqr() < 1.0e-12 ? entity.getYRot()
					: (float) Math.toDegrees(Math.atan2(-mirrorDirection.x, mirrorDirection.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(mirrorDirection.y, mirrorDirection.horizontalDistance()));
			entity.setYRot(yaw);
			entity.setYHeadRot(yaw);
			entity.setYBodyRot(yaw);
			entity.setXRot(pitch);
			return mirrorDirection;
		}

		private ShooterEntity resolveMirror() {
			if (mirror == null && mirrorId != null && mirrorLevel != null
					&& mirrorLevel.getEntity(mirrorId) instanceof ShooterEntity entity) mirror = entity;
			return mirror;
		}

		private void stopMirror(DanmakuDeathMode mode) {
			ShooterEntity entity = resolveMirror();
			if (entity != null && !entity.isRemoved()) {
				entity.setDanmakuDeathMode(mode);
				entity.discard();
			}
			mirror = null;
		}

		private static void emitSpark(CardHolder holder, CardHolder output, Vec3 direction, boolean ultimate, double speedMultiplier) {
			var cen = holder.center();
			var rand = holder.random();
			var o = DanmakuHelper.getOrientation(direction);
			for (int i = 0; i < 20; i++) {
				var pos = cen.add(direction.scale(i * 1.4 + 2));
				double x = rand.nextDouble() * 30 - 15;
				double y = rand.nextDouble() * 30 - 15;
				var vec = o.rotateDegrees(x, y);
				var vec2 = o.rotateDegrees(2 * x, 2 * y);
				var v = (rand.nextDouble() + 2) * speedMultiplier;
				var e = holder.prepareDanmaku(40, ultimate ? vec2.scale(0.5 * v) : vec.scale(v),
						YHDanmaku.Bullet.STAR, DyeColor.WHITE);
				e.setPos(pos);
				output.shoot(e);
			}
			for (int i = 0; i < 10; i++) {
				double x = rand.nextDouble() * 120 - 60;
				double y = rand.nextDouble() * 120 - 60;
				var vec = o.rotateDegrees(x, y);
				var v = (rand.nextDouble() * 0.3 + 0.6) * speedMultiplier;
				if (!ultimate) {
					var e = holder.prepareDanmaku(40, vec.scale(v), YHDanmaku.Bullet.SPARK, DyeColor.YELLOW);
					e.setPos(cen);
					output.shoot(e);
				}
			}
		}
	}

	/** The mirror orbits the live root caster; its independent aim is never replaced by travel facing. */
	@SerialClass
	public static class MirrorOrbitMover extends TargetPosMover {
		@SerialClass.SerialField private double radius, speed, phase, height;

		public MirrorOrbitMover() {}

		public MirrorOrbitMover(double radius, double speed, double phase, double height) {
			this.radius = radius;
			this.speed = speed;
			this.phase = phase;
			this.height = height;
		}

		private Vec3 at(Vec3 center, int tick) {
			double angle = phase + speed * tick;
			return center.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
		}

		@Override
		public Vec3 pos(MoverInfo info) {
			Vec3 center = info.ownerInfo() == null ? null : info.ownerInfo().ownerPos();
			return center == null ? info.prevPos() : at(center, info.tick());
		}

		@Override
		public ProjectileMovement move(MoverInfo info) {
			return new ProjectileMovement(pos(info).subtract(info.prevPos()), info.self().rot());
		}
	}
}
