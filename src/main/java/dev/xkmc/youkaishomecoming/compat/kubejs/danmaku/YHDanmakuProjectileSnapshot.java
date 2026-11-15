package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.item.danmaku.LaserItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** Immutable visual snapshot of a client danmaku projectile. */
public final class YHDanmakuProjectileSnapshot {

	private final int id;
	private final int age;
	private final String entityType;
	private final double x, y, z;
	private final double previousX, previousY, previousZ;
	private final double velocityX, velocityY, velocityZ;
	private final ItemStack itemStack;
	private final float scale;
	private final int tint;
	private final String itemId, sourceSpellId, text;
	private final float pitch, yaw;
	private final double beamLength;

	YHDanmakuProjectileSnapshot(SimplifiedProjectile projectile) {
		this(projectile, true);
	}

	YHDanmakuProjectileSnapshot(SimplifiedProjectile projectile, boolean includeItemStack) {
		id = projectile.getId();
		age = projectile.tickCount;
		entityType = BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType()).toString();
		x = projectile.getX();
		y = projectile.getY();
		z = projectile.getZ();
		previousX = projectile.xOld;
		previousY = projectile.yOld;
		previousZ = projectile.zOld;
		var velocity = projectile.getDeltaMovement();
		velocityX = velocity.x;
		velocityY = velocity.y;
		velocityZ = velocity.z;
		pitch = projectile.getXRot();
		yaw = projectile.getYRot();
		sourceSpellId = projectile instanceof IYHDanmaku danmaku ? danmaku.sourceSpellId() : "";
		text = projectile instanceof TextDanmakuEntity danmaku ? danmaku.text : "";
		beamLength = projectile instanceof YHBaseLaserEntity laser ? laser.getLength() : 0;
		ItemStack visualStack;
		if (projectile instanceof ItemDanmakuEntity danmaku) {
			visualStack = danmaku.getItem();
			scale = danmaku.scale();
			tint = danmaku.getRenderTint(0);
		} else if (projectile instanceof ItemLaserEntity laser) {
			visualStack = laser.getItem();
			scale = laser.scale();
			tint = visualStack.getItem() instanceof LaserItem item
					? item.getDanmakuColor(visualStack, 0) | 0xff000000 : 0xffffffff;
		} else if (projectile instanceof TextDanmakuEntity danmaku) {
			visualStack = ItemStack.EMPTY;
			scale = danmaku.size / TextDanmakuEntity.DEFAULT_SIZE;
			tint = danmaku.textColor;
		} else {
			visualStack = ItemStack.EMPTY;
			scale = 1;
			tint = 0xffffffff;
		}
		itemId = visualStack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(visualStack.getItem()).toString();
		itemStack = includeItemStack ? visualStack.copy() : ItemStack.EMPTY;
	}

	public int getId() { return id; }
	public int getAge() { return age; }
	public String getEntityType() { return entityType; }
	public double getX() { return x; }
	public double getY() { return y; }
	public double getZ() { return z; }
	public double getPreviousX() { return previousX; }
	public double getPreviousY() { return previousY; }
	public double getPreviousZ() { return previousZ; }
	public double getVelocityX() { return velocityX; }
	public double getVelocityY() { return velocityY; }
	public double getVelocityZ() { return velocityZ; }
	public boolean hasItemStack() { return !itemStack.isEmpty(); }
	public ItemStack getItemStack() { return itemStack.copy(); }
	public float getScale() { return scale; }
	public int getTint() { return tint; }
	public String getItemId() { return itemId; }
	public String getSourceSpellId() { return sourceSpellId; }
	public String getText() { return text; }
	public float getPitch() { return pitch; }
	public float getYaw() { return yaw; }
	public double getBeamLength() { return beamLength; }
}
