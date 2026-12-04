package mix.cuemymusic.compat;

/** A character typed. */
public record CharacterEvent(char character) {
    public String codepointAsString() {
        return String.valueOf(character);
    }

    /** What the game lets into chat: printable, and not the section sign. */
    public boolean isAllowedChatCharacter() {
        return character != '§' && character >= ' ' && character != 127;
    }
}
