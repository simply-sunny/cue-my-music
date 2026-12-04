package mix.cuemymusic.compat;

/** A key pressed, with the modifiers held when it was. */
public record KeyEvent(int key, boolean shift, boolean control, boolean alt) {
    public static KeyEvent now(int key) {
        return new KeyEvent(key, InputConstants.shift(), InputConstants.control(), InputConstants.alt());
    }

    public boolean hasShiftDown() {
        return shift;
    }

    public boolean hasControlDownWithQuirk() {
        return control;
    }

    public boolean hasControlDown() {
        return control;
    }

    public boolean hasAltDown() {
        return alt;
    }

    public boolean isSelectAll() {
        return control && !shift && !alt && key == InputConstants.KEY_A;
    }

    public boolean isCopy() {
        return control && !shift && !alt && key == InputConstants.KEY_C;
    }

    public boolean isPaste() {
        return control && !shift && !alt && key == InputConstants.KEY_V;
    }

    public boolean isCut() {
        return control && !shift && !alt && key == InputConstants.KEY_X;
    }
}
