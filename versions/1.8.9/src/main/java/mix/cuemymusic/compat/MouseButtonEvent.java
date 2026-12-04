package mix.cuemymusic.compat;

/** A mouse button at a point on the screen, in GUI pixels. */
public record MouseButtonEvent(double x, double y, int button) {
    public boolean hasShiftDown() {
        return InputConstants.shift();
    }

    public boolean hasControlDownWithQuirk() {
        return InputConstants.control();
    }
}
