package mix.cuemymusic.compat;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.SoundCategory;

/** One of the game's settings, read and set, as the newer game's options are. */
public final class OptionInstance<T> {
    private final Supplier<T> get;
    private final Consumer<T> set;

    private OptionInstance(Supplier<T> get, Consumer<T> set) {
        this.get = get;
        this.set = set;
    }

    /** The Music slider in the game's sound settings. */
    public static OptionInstance<Double> music() {
        Minecraft mc = Minecraft.getInstance();
        return new OptionInstance<>(() -> (double) mc.options.getSoundCategoryVolume(SoundCategory.MUSIC),
                v -> mc.options.setSoundCategoryVolume(SoundCategory.MUSIC, (float) (double) v));
    }

    public T get() {
        return get.get();
    }

    public void set(T value) {
        set.accept(value);
    }
}
