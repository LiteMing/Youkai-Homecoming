package dev.xkmc.youkaishomecoming.content.spell.item;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.Ticker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;

@SerialClass
public class ItemSpell {

	@SerialClass.SerialField
	private final ArrayList<Ticker<?>> tickers = new ArrayList<>();
	@SerialClass.SerialField
	private UUID targetId;
	@SerialClass.SerialField
	public Vec3 dir = new Vec3(1, 0, 0), targetPos;

	List<SimplifiedProjectile> cache = new LinkedList<>();

	private LivingEntity targetCache;
	protected CardHolder holder;

	public void start(Player player, @Nullable LivingEntity target) {
		this.dir = GrazeHelper.getAimDirection(player);
		if (target != null) {
			targetId = target.getUUID();
			targetCache = target;
		}
		updateTargetPosition(player, target);
	}

	@Nullable
	LivingEntity getTarget(ServerLevel sl) {
		if (targetCache != null) {
			if (targetCache.isAlive() && GrazeHelper.canReceiveDanmaku(targetCache)) {
				return targetCache;
			} else {
				targetId = null;
			}
		}
		if (targetId == null) return null;
		var e = sl.getEntity(targetId);
		if (e instanceof LivingEntity le && le.isAlive() && GrazeHelper.canReceiveDanmaku(le)) {
			targetCache = le;
			return le;
		} else {
			targetId = null;
			return null;
		}
	}

	public boolean tick(Player player) {
		if (!(player instanceof ServerPlayer sp)) return true;
		var target = getTarget(sp.serverLevel());
		var locked = ClassicControlService.getSpellAimTarget(sp);
		if (locked != null) target = locked;
		updateTargetPosition(player, target);
		holder = new PlayerHolder(player, dir, this, target);
		tickers.removeIf(e -> e.tick(holder, Wrappers.cast(this)));
		cache.removeIf(e -> !e.isValid());
		return tickers.isEmpty();
	}

	protected void updateTargetPosition(Player player, @Nullable LivingEntity target) {
		if (target != null) {
			targetPos = target.position().add(0, target.getBbHeight() / 2, 0);
		} else {
			targetPos = player.position().add(0, player.getBbHeight() / 2, 0)
					.add(dir.scale(GrazeHelper.SPELL_TARGET_RANGE));
		}
	}

	protected <T extends ItemSpell> void addTicker(Ticker<T> tick) {
		tickers.add(tick);
	}

}
