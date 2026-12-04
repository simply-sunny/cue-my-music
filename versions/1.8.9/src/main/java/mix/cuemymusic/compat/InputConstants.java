package mix.cuemymusic.compat;

import org.lwjgl.input.Keyboard;

/** Key and mouse button codes, under the newer game's names, as 1.8.9 (LWJGL 2) numbers them. */
public final class InputConstants {
    public static final int KEY_ESCAPE = Keyboard.KEY_ESCAPE;
    public static final int KEY_RETURN = Keyboard.KEY_RETURN;
    public static final int KEY_NUMPADENTER = Keyboard.KEY_NUMPADENTER;
    public static final int KEY_BACKSPACE = Keyboard.KEY_BACK;
    public static final int KEY_DELETE = Keyboard.KEY_DELETE;
    public static final int KEY_SPACE = Keyboard.KEY_SPACE;
    public static final int KEY_UP = Keyboard.KEY_UP;
    public static final int KEY_DOWN = Keyboard.KEY_DOWN;
    public static final int KEY_LEFT = Keyboard.KEY_LEFT;
    public static final int KEY_RIGHT = Keyboard.KEY_RIGHT;
    public static final int KEY_HOME = Keyboard.KEY_HOME;
    public static final int KEY_END = Keyboard.KEY_END;
    public static final int KEY_TAB = Keyboard.KEY_TAB;
    public static final int KEY_A = Keyboard.KEY_A;
    public static final int KEY_C = Keyboard.KEY_C;
    public static final int KEY_F = Keyboard.KEY_F;
    public static final int KEY_B = Keyboard.KEY_B;
    public static final int KEY_D = Keyboard.KEY_D;
    public static final int KEY_J = Keyboard.KEY_J;
    public static final int KEY_L = Keyboard.KEY_L;
    public static final int KEY_P = Keyboard.KEY_P;
    public static final int KEY_Q = Keyboard.KEY_Q;
    public static final int KEY_SLASH = Keyboard.KEY_SLASH;
    public static final int KEY_R = Keyboard.KEY_R;
    public static final int KEY_S = Keyboard.KEY_S;
    public static final int KEY_V = Keyboard.KEY_V;
    public static final int KEY_X = Keyboard.KEY_X;
    public static final int MOUSE_BUTTON_LEFT = 0;
    public static final int MOUSE_BUTTON_RIGHT = 1;
    public static final int MOUSE_BUTTON_MIDDLE = 2;
    /** No key. */
    public static final int UNKNOWN = Keyboard.KEY_NONE;

    private InputConstants() {
    }

    public static boolean shift() {
        return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    }

    /** Ctrl, or Cmd on a Mac, as the game's own shortcuts take it. */
    public static boolean control() {
        return net.minecraft.client.gui.screen.Screen.isControlDown();
    }

    public static boolean alt() {
        return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
    }
}
