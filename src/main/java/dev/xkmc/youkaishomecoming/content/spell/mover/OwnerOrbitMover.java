package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import net.minecraft.world.phys.Vec3;

/** Follow the live owner without rotating the independent aim. */
@SerialClass
public final class OwnerOrbitMover extends TargetPosMover {
	@SerialClass.SerialField private double radius, speed, phase, height;

	public OwnerOrbitMover() {}

	public OwnerOrbitMover(double radius, double speed, double phase, double height) {
		this.radius = radius;
		this.speed = speed;
		this.phase = phase;
		this.height = height;
	}

	public Vec3 at(Vec3 center, int tick) {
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
