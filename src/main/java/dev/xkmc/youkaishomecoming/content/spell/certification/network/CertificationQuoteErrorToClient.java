package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftDiagnostics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Structured, localized quote response, including failures hidden behind the open screen. */
@SerialClass
public class CertificationQuoteErrorToClient extends SerialPacketBase {
	@SerialClass.SerialField public String spellId = "";
	@SerialClass.SerialField public long requestId;
	@SerialClass.SerialField public CompoundTag details = new CompoundTag();
	public CertificationQuoteErrorToClient() { }
	public CertificationQuoteErrorToClient(String spellId, long requestId, SpellDraftDiagnostics.Report report) {
		this.spellId = spellId; this.requestId = requestId; this.details = encode(report);
	}

	public static CompoundTag encode(SpellDraftDiagnostics.Report report) {
		CompoundTag tag = new CompoundTag(); ListTag list = new ListTag();
		// Bound network/UI work, retaining blockers before warnings. The report itself is not truncated.
		report.findings().stream().sorted(Comparator.comparing(SpellDraftDiagnostics.Finding::blocking).reversed()).limit(128).forEach(f -> {
			CompoundTag item = new CompoundTag(); item.putBoolean("blocking", f.blocking()); item.putString("path", f.path());
			item.putString("message", Component.Serializer.toJson(f.message())); list.add(item);
		});
		tag.put("findings", list); tag.putInt("total", report.findings().size()); return tag;
	}

	public static List<Component> decode(CompoundTag tag) {
		List<Component> lines = new ArrayList<>(); ListTag list = tag.getList("findings", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag item = list.getCompound(i); Component message = Component.Serializer.fromJson(item.getString("message"));
			if (message == null) continue;
			lines.add(Component.translatable(SpellDraftDiagnostics.LANG + (item.getBoolean("blocking") ? "error_line" : "warning_line"), message).withStyle(item.getBoolean("blocking") ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.YELLOW));
			if (!item.getString("path").isEmpty()) lines.add(Component.literal(item.getString("path")).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		if (tag.getInt("total") > list.size()) lines.add(Component.translatable(SpellDraftDiagnostics.LANG + "more", tag.getInt("total") - list.size()));
		return List.copyOf(lines);
	}

	@Override public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> CertificationClientHandler.acceptQuoteError(this)); context.setPacketHandled(true);
	}
}
