package net.season6.dragons.pet;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.sounds.SoundEvent;
import net.season6.dragons.Dragons;

/**
 * The young dragons' voices: {@code dragons:entity.<pet id>.ambient / hurt / death / roar / bite} for each kind
 * ({@code sounds.json}). Short and dry (no boss chamber), higher than the grown dragons.
 */
public final class PetSounds {
	private static final Map<PetKind, SoundEvent[]> SOUNDS = new EnumMap<>(PetKind.class);
	private static final int AMBIENT = 0, HURT = 1, DEATH = 2, ROAR = 3, BITE = 4;

	private PetSounds() {
	}

	static void init() {
		for (PetKind k : PetKind.values()) {
			String p = "entity." + k.id + ".";
			SOUNDS.put(k, new SoundEvent[] { Dragons.sound(p + "ambient"), Dragons.sound(p + "hurt"), Dragons.sound(p + "death"),
					Dragons.sound(p + "roar"), Dragons.sound(p + "bite") });
		}
	}

	public static SoundEvent ambient(PetKind k) {
		return SOUNDS.get(k)[AMBIENT];
	}

	public static SoundEvent hurt(PetKind k) {
		return SOUNDS.get(k)[HURT];
	}

	public static SoundEvent death(PetKind k) {
		return SOUNDS.get(k)[DEATH];
	}

	public static SoundEvent roar(PetKind k) {
		return SOUNDS.get(k)[ROAR];
	}

	public static SoundEvent bite(PetKind k) {
		return SOUNDS.get(k)[BITE];
	}
}
