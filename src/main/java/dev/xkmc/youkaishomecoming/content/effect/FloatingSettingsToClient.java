package dev.xkmc.youkaishomecoming.content.effect;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraftforge.network.NetworkEvent;

@SerialClass
public final class FloatingSettingsToClient extends SerialPacketBase {

	@SerialClass.SerialField public double height;
	@SerialClass.SerialField public int maxAmplifier;
	@SerialClass.SerialField public double damping;
	@SerialClass.SerialField public double airControl;
	@SerialClass.SerialField public double jumpDrag;

	public FloatingSettingsToClient() { }

	public FloatingSettingsToClient(FloatingMovement.Settings settings) {
		height = settings.height();
		maxAmplifier = settings.maxAmplifier();
		damping = settings.damping();
		airControl = settings.airControl();
		jumpDrag = settings.jumpDrag();
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		FloatingMovement.receiveSettings(new FloatingMovement.Settings(height, maxAmplifier, damping, airControl, jumpDrag));
	}
}
