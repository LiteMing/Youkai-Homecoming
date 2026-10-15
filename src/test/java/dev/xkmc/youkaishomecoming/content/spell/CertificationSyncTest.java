package dev.xkmc.youkaishomecoming.content.spell;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationStartRequestToServer;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationStateToClient;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertifiedSpellSnapshotToClient;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;

/** Exercises the actual wire codec; a local cache cannot hide failed photo transfer. */
public final class CertificationSyncTest {
	private static int checks;

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(CertificationSyncTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		String hash = "a".repeat(64);
		for (int size : new int[]{0, 257, 84 * 128 * 4}) {
			byte[] photo = new byte[size];
			for (int i = 0; i < size; i++) photo[i] = (byte) (i * 31);
			var upload = roundTrip(new CertificationStartRequestToServer("quote", photo, true));
			check("upload preserves photo bytes " + size, Arrays.equals(photo, upload.snapshotPng));
			check("upload preserves quote and refresh flag", upload.quoteId.equals("quote") && upload.freshSnapshot);
			var download = roundTrip(new CertifiedSpellSnapshotToClient(hash, photo));
			check("download preserves photo bytes " + size, Arrays.equals(photo, download.pngBytes));
			check("download preserves bundle identity", download.hash.equals(hash));
		}
		var prepare = new CertificationStateToClient();
		prepare.state = "PREPARE";
		prepare.elapsedTicks = 20;
		prepare.targetTicks = 60;
		prepare.healthSegments = new int[]{200, 300};
		var received = roundTrip(prepare);
		check("prepare clock survives sync", received.state.equals("PREPARE")
				&& received.elapsedTicks == 20 && received.targetTicks == 60);
		check("spell health survives sync", Arrays.equals(received.healthSegments, prepare.healthSegments));
		ItemStack draft = new ItemStack(Items.PAPER);
		DynamicSpellItem.setCardFaceHash(draft, hash);
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buf.writeItem(draft);
			ItemStack tracked = buf.readItem();
			check("tracking card carries its requestable face", DynamicSpellItem.getCardFaceHash(tracked).equals(hash));
			check("a face cannot grant certification", !CertifiedSpellValidator.isCertified(tracked));
		} finally { buf.release(); }
		System.out.println("CertificationSyncTest: " + checks + " checks passed");
	}

	@SuppressWarnings("unchecked")
	private static <T extends SerialPacketBase> T roundTrip(T packet) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			packet.write(buf);
			return SerialPacketBase.serial((Class<T>) packet.getClass(), buf);
		} finally { buf.release(); }
	}

	private static void check(String name, boolean valid) {
		if (!valid) throw new AssertionError(name);
		checks++;
	}
}
