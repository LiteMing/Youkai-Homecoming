package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHelper;
import net.minecraft.world.phys.Vec3;

/**
 * Rotation in a launch-time frame. Radius and axial displacement are absolute
 * offsets at each tick, with numeric motion added to the expression values.
 */
@SerialClass
public final class OrbitalMover extends TargetPosMover {

	@SerialClass.SerialField
	private Vec3 center = Vec3.ZERO;
	@SerialClass.SerialField
	private Vec3 axis = Vec3.ZERO;
	@SerialClass.SerialField
	private Vec3 normal = Vec3.ZERO;
	@SerialClass.SerialField
	private Vec3 side = Vec3.ZERO;
	@SerialClass.SerialField
	private double initialAngle;
	@SerialClass.SerialField
	private double angularSpeed; // radians per tick
	@SerialClass.SerialField
	private String radiusFormula = "1";
	@SerialClass.SerialField
	private String driftFormula = "0";
	@SerialClass.SerialField
	private Vec3 driftDir = Vec3.ZERO;

	@SerialClass.SerialField
	private double angularAccel;
	@SerialClass.SerialField
	private double radialSpeed;
	@SerialClass.SerialField
	private double radialAccel;
	@SerialClass.SerialField
	private double axialSpeed;

	@SerialClass.SerialField
	private Vec3 target = Vec3.ZERO;
	@SerialClass.SerialField
	private Vec3 caster = Vec3.ZERO;

	public OrbitalMover coordinates(Vec3 target, Vec3 caster) {
		this.target = target;
		this.caster = caster;
		return this;
	}

	private transient FormulaExpr.RichEvaluable radiusExpr;
	private transient FormulaExpr.RichEvaluable driftExpr;

	@Deprecated
	public OrbitalMover() {
	}

	/**
	 * @param center       orbit center (world coords, typically the on_expiry position)
	 * @param axis         orbit axis (unit vector, typically baseDirection)
	 * @param velocity     per-projectile initial velocity (used to compute initial angle)
	 * @param angularSpeed angular speed in degrees per tick
	 * @param radiusFormula formula expression for radius (can use 'tick')
	 * @param driftFormula  formula expression for drift distance along axis (can use 'tick', e.g. "3 * sin_rad(tick * 0.05)")
	 */
	public OrbitalMover(Vec3 center, Vec3 axis, Vec3 velocity, double angularSpeed,
						String radiusFormula, String driftFormula) {
		this(center, axis, velocity, angularSpeed, radiusFormula, driftFormula, "cross", 0, 0, 0, 0, 0);
	}

	public OrbitalMover(Vec3 center, Vec3 base, Vec3 velocity, double speed, String radius, String drift,
			String plane, double angle, double angularAccel, double radialSpeed, double radialAccel, double axialSpeed) {
		this.center = center;
		this.angularSpeed = Math.toRadians(speed);
		this.angularAccel = Math.toRadians(angularAccel);
		this.initialAngle = Math.toRadians(angle);
		this.radialSpeed = radialSpeed;
		this.radialAccel = radialAccel;
		this.axialSpeed = axialSpeed;
		this.radiusFormula = radius;
		this.driftFormula = drift;
		Vec3 forward = base.lengthSqr() > 1e-8 ? base.normalize() : new Vec3(0, 0, 1);
		var frame = DanmakuHelper.getOrientation(forward);
		if ("cross".equals(plane)) {
			axis = forward;
			normal = frame.normal();
			side = frame.side();
			// Ring shots share the same axis. Their launch azimuth sets each arm's phase.
			Vec3 dir = velocity.lengthSqr() > 1e-8 ? velocity.normalize() : forward;
			double right = dir.dot(side), along = dir.dot(axis);
			initialAngle += Math.atan2(right, Math.abs(right) + Math.abs(along) > 1e-8 ? along : dir.dot(normal));
		} else {
			axis = "horizontal".equals(plane) ? new Vec3(0, 1, 0) : frame.normal();
			Vec3 projected = velocity.subtract(axis.scale(velocity.dot(axis)));
			if (projected.lengthSqr() < 1e-8) projected = forward.subtract(axis.scale(forward.dot(axis)));
			normal = projected.lengthSqr() > 1e-8 ? projected.normalize() : new Vec3(0, 0, 1);
			side = normal.cross(axis).normalize();
		}
		driftDir = axis;
	}

	@Override
	public Vec3 pos(MoverInfo info) {
		return pos(info.tick());
	}

	public Vec3 pos(double tick) {
		ensureCompiled();
		double radius = radiusExpr.eval(tick, target.x, target.y, target.z, caster.x, caster.y, caster.z, center.x, center.y, center.z) + radialSpeed * tick + radialAccel * tick * tick * .5;
		double driftDist = driftExpr.eval(tick, target.x, target.y, target.z, caster.x, caster.y, caster.z, center.x, center.y, center.z) + axialSpeed * tick;
		double theta = initialAngle + angularSpeed * tick + angularAccel * tick * tick * .5;
		Vec3 driftedCenter = center.add(driftDir.scale(driftDist));
		return driftedCenter.add(normal.scale(radius * Math.cos(theta)))
				.add(side.scale(radius * Math.sin(theta)));
	}

	private void ensureCompiled() {
		if (radiusExpr == null) {
			radiusExpr = FormulaExpr.parseRich(radiusFormula);
			if (radiusExpr == null) radiusExpr = (t, tx, ty, tz, cx, cy, cz, ox, oy, oz) -> 0;
		}
		if (driftExpr == null) {
			driftExpr = FormulaExpr.parseRich(driftFormula);
			if (driftExpr == null) driftExpr = (t, tx, ty, tz, cx, cy, cz, ox, oy, oz) -> 0;
		}
	}
}
