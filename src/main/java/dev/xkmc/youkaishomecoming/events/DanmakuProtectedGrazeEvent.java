package dev.xkmc.youkaishomecoming.events;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;

/** A near miss within the ordinary graze range while danmaku protection is active. */
public class DanmakuProtectedGrazeEvent extends PlayerEvent {

	private final SimplifiedProjectile danmaku;

	public DanmakuProtectedGrazeEvent(Player player, SimplifiedProjectile danmaku) {
		super(player);
		this.danmaku = danmaku;
	}

	public SimplifiedProjectile getDanmaku() {
		return danmaku;
	}
}
