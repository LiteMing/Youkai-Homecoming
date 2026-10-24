package dev.xkmc.youkaishomecoming.content.spell.shooter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;

import java.util.Locale;

/** Entity presentation only; emission aim and movement retain their own settings. */
public record ShooterFacing(Mode mode, NumberProvider yaw, NumberProvider pitch) {

    public enum Mode { MOVEMENT, TARGET, FIXED, CASTER }

    public static final ShooterFacing DEFAULT = new ShooterFacing(Mode.MOVEMENT, NumberProvider.constant(0), NumberProvider.constant(0));
    private static final Codec<Mode> MODE_CODEC = Codec.STRING.comapFlatMap(value -> {
        try {
            return com.mojang.serialization.DataResult.success(Mode.valueOf(value.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ignored) {
            return com.mojang.serialization.DataResult.error(() -> "Unknown shooter facing: " + value);
        }
    }, value -> value.name().toLowerCase(Locale.ROOT));

    public static final Codec<ShooterFacing> CODEC = RecordCodecBuilder.create(i -> i.group(
            MODE_CODEC.optionalFieldOf("mode", Mode.MOVEMENT).forGetter(ShooterFacing::mode),
            NumberProvider.CODEC.optionalFieldOf("yaw", NumberProvider.constant(0)).forGetter(ShooterFacing::yaw),
            NumberProvider.CODEC.optionalFieldOf("pitch", NumberProvider.constant(0)).forGetter(ShooterFacing::pitch)
    ).apply(i, ShooterFacing::new));

    public ShooterFacing withMode(Mode value) { return new ShooterFacing(value, yaw, pitch); }
    public ShooterFacing withYaw(NumberProvider value) { return new ShooterFacing(mode, value, pitch); }
    public ShooterFacing withPitch(NumberProvider value) { return new ShooterFacing(mode, yaw, value); }

}
