package dev.xkmc.youkaishomecoming.content.spell.shooter;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.lang.reflect.Field;

/** Exercises the production movement guard without starting a server or loading chunks. */
public final class ShooterChunkSafetyTest {

	private static int checks;

	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		TestLevel level = allocate(TestLevel.class);
		level.loaded = level.ticking = true;
		check("loaded ticking spawn is accepted", ProjectileHealthEntity.canOccupyPosition(level, new Vec3(4, 64, 4)));
		check("NaN spawn is rejected", !ProjectileHealthEntity.canOccupyPosition(level, new Vec3(Double.NaN, 64, 0)));
		check("infinite spawn is rejected", !ProjectileHealthEntity.canOccupyPosition(level, new Vec3(0, 64, Double.POSITIVE_INFINITY)));
		check("world boundary is rejected", !ProjectileHealthEntity.canOccupyPosition(level, new Vec3(30_000_000, 64, 0)));

		TestShooter valid = shooter(level, new Vec3(16, 0, 0));
		valid.projectileMove();
		check("valid movement updates position and velocity", valid.moves == 1 && !valid.discarded
				&& valid.position().equals(new Vec3(16, 64, 0)) && valid.velocity.equals(valid.output));
		check("destination availability uses destination chunk", level.lastChunkX == 1 && level.lastChunkZ == 0);

		level.loaded = false;
		TestShooter unloaded = shooter(level, new Vec3(10_000, 0, 0));
		unloaded.projectileMove();
		check("high speed cannot enter unloaded chunk", unloaded.discarded && unloaded.moves == 0);
		level.loaded = true;
		level.ticking = false;
		TestShooter sleeping = shooter(level, new Vec3(-16, 0, 0));
		sleeping.projectileMove();
		check("loaded non-ticking destination is rejected before setPos", sleeping.discarded && sleeping.moves == 0);
		check("non-ticking spawn is rejected", !ProjectileHealthEntity.canOccupyPosition(level, new Vec3(0, 64, 0)));
		TestShooter stranded = shooter(level, Vec3.ZERO);
		stranded.tick();
		check("unavailable current position discards before body tick", stranded.discarded && stranded.aiTicks == 0 && stranded.moves == 0);

		level.ticking = true;
		TestShooter overflow = shooter(level, new Vec3(Double.MAX_VALUE, 0, 0));
		overflow.projectileMove();
		check("extreme mover output is rejected before setPos", overflow.discarded && overflow.moves == 0);
		TestShooter invalid = shooter(level, new Vec3(Double.NaN, 0, 0));
		invalid.projectileMove();
		check("non-finite mover output is rejected before rotation and setPos", invalid.discarded
				&& invalid.moves == 0 && invalid.rotations == 0);
		var client = allocate(TestClientLevel.class);
		TestShooter correction = shooter(client, new Vec3(9, 0, 0));
		correction.setYRot(170);
		correction.lerpTo(4, 64, 0, -170, 20, 2, false);
		correction.projectileMove();
		check("client correction follows the shortest turn and does not add velocity", correction.position().equals(new Vec3(2, 64, 0))
				&& Math.abs(correction.getYRot() - 180) < 1e-5 && Math.abs(correction.getXRot() - 10) < 1e-5);
		correction.projectileMove();
		check("correction ends at the received position", correction.position().equals(new Vec3(4, 64, 0)) && correction.rotations == 0);
		correction.projectileMove();
		check("client prediction resumes after interpolation", correction.position().equals(new Vec3(13, 64, 0)) && correction.rotations == 1);
		System.out.println("ShooterChunkSafetyTest: " + checks + " checks passed");
	}

	private static TestShooter shooter(Level level, Vec3 output) throws Exception {
		TestShooter shooter = allocate(TestShooter.class);
		shooter.testLevel = level;
		shooter.setPos(0, 64, 0);
		shooter.moves = 0;
		shooter.velocity = Vec3.ZERO;
		shooter.output = output;
		return shooter;
	}

	private static final class TestLevel extends ServerLevel {
		boolean loaded, ticking;
		int lastChunkX, lastChunkZ;
		private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public boolean hasChunk(int x, int z) { lastChunkX = x; lastChunkZ = z; return loaded; }
		@Override public boolean isPositionEntityTicking(BlockPos pos) { return ticking; }
	}

	private static final class TestClientLevel extends net.minecraft.client.multiplayer.ClientLevel {
		private TestClientLevel() { super(null, null, null, null, 0, 0, null, null, false, 0L); }
		@Override public boolean isClientSide() { return true; }
	}

	private static final class TestShooter extends ProjectileHealthEntity {
		Level testLevel;
		Vec3 testPosition, velocity, output;
		boolean discarded;
		int moves, rotations, aiTicks;
		private TestShooter() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public int lifetime() { return 100; }
		@Override public Vec3 position() { return testPosition; }
		@Override public Vec3 getDeltaMovement() { return velocity; }
		@Override public void setDeltaMovement(Vec3 vec) { velocity = vec; }
		@Override public void setPos(double x, double y, double z) {
			moves++;
			testPosition = new Vec3(x, y, z);
			try {
				Field position = net.minecraft.world.entity.Entity.class.getDeclaredField("position");
				position.setAccessible(true);
				position.set(this, testPosition);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		}
		@Override public void remove(RemovalReason reason) { discarded = true; }
		@Override public void aiStep() { aiTicks++; }
		@Override protected void updateRotation(Vec3 rot) { rotations++; }
		@Override protected ProjectileMovement updateVelocity(Vec3 vec, Vec3 pos) {
			return new ProjectileMovement(output, Vec3.ZERO);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws Exception {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (T) ((Unsafe) field.get(null)).allocateInstance(type);
	}

	private static void check(String label, boolean condition) {
		if (!condition) throw new AssertionError(label);
		checks++;
	}
}
