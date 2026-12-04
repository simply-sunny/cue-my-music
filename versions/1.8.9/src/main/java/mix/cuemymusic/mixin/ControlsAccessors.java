package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.screen.menu.options.ControlsListWidget;
import net.minecraft.client.gui.screen.menu.options.ControlsOptionsScreen;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.options.KeyBinding;

/** The game's Controls screen, so the player's mode key opens it scrolled to that key. */
public final class ControlsAccessors {
    private ControlsAccessors() {
    }

    @Mixin(ControlsOptionsScreen.class)
    public interface Screen {
        @Accessor("controlsList")
        ControlsListWidget cuemymusic$controlsList();
    }

    @Mixin(ControlsListWidget.class)
    public interface List {
        @Accessor("entries")
        EntryListWidget.Entry[] cuemymusic$entries();
    }

    @Mixin(ControlsListWidget.KeyBindingEntry.class)
    public interface Entry {
        @Accessor("keyBinding")
        KeyBinding cuemymusic$keyBinding();
    }
}
