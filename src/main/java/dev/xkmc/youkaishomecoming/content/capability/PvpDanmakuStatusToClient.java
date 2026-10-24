package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraftforge.network.NetworkEvent;

@SerialClass
public class PvpDanmakuStatusToClient extends SerialPacketBase {

	@SerialClass.SerialField
	public int entityId;
	@SerialClass.SerialField
	public String name;
	@SerialClass.SerialField
	public int life;
	@SerialClass.SerialField
	public int bomb;
	@SerialClass.SerialField
	public boolean active;
	@SerialClass.SerialField
	public boolean allied;
	@SerialClass.SerialField
	public String teamId;
	@SerialClass.SerialField
	public String teamName;
	@SerialClass.SerialField
	public int teamColor;
	@SerialClass.SerialField
	public int spellHealth;
	@SerialClass.SerialField
	public int spellMaxHealth;
	@SerialClass.SerialField
	public int spellElapsedTicks;
	@SerialClass.SerialField
	public int spellDurationTicks;
	@SerialClass.SerialField
	public int spellCompletedHealth;
	@SerialClass.SerialField
	// l2serial 1.2.4 only allocates an incoming array when the field is null.
	public int[] spellHealthSegments;

	@Deprecated
	public PvpDanmakuStatusToClient() {
	}

	private PvpDanmakuStatusToClient(int entityId, String name, int life, int bomb,
									 boolean active, int spellHealth, int spellMaxHealth,
									 int spellElapsedTicks, int spellDurationTicks,
									 int spellCompletedHealth, int[] spellHealthSegments) {
		this.entityId = entityId;
		this.name = name;
		this.life = life;
		this.bomb = bomb;
		this.active = active;
		this.spellHealth = spellHealth;
		this.spellMaxHealth = spellMaxHealth;
		this.spellElapsedTicks = spellElapsedTicks;
		this.spellDurationTicks = spellDurationTicks;
		this.spellCompletedHealth = spellCompletedHealth;
		this.spellHealthSegments = spellHealthSegments == null ? new int[0] : spellHealthSegments.clone();
	}

	public static PvpDanmakuStatusToClient status(ServerPlayer subject, boolean allied) {
		var cap = GrazeCapability.HOLDER.get(subject);
		var spell = SpellContainer.activeSpellStatus(subject);
		var packet = new PvpDanmakuStatusToClient(subject.getId(), subject.getGameProfile().getName(),
				cap.getLife(), cap.getBomb(), true,
				spell.health(), spell.maxHealth(), spell.elapsedTicks(), spell.durationTicks(),
				spell.completedHealth(), spell.healthSegments());
		packet.allied = allied;
		var team = subject.getTeam();
		packet.teamId = team == null ? "" : team.getName();
		packet.teamName = team instanceof PlayerTeam playerTeam ? playerTeam.getDisplayName().getString() : packet.teamId;
		Integer color = team == null ? null : team.getColor().getColor();
		packet.teamColor = color == null ? 0xFFFFFF : color;
		return packet;
	}

	public static PvpDanmakuStatusToClient remove(int entityId) {
		return new PvpDanmakuStatusToClient(entityId, "", 0, 0, false,
				0, 0, 0, 0, 0, new int[0]);
	}

	public static PvpDanmakuStatusToClient clearAll() {
		return remove(-1);
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		PvpDanmakuStatusOverlay.update(this);
	}

}
