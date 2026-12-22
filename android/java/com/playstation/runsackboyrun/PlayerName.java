package com.playstation.runsackboyrun;

/** The rules for a player name: what the game can draw, and nothing it would read as a printf format. */
final class PlayerName {
    static final String DEFAULT = "Me";
    static final int MAX = 16;

    static String clean(CharSequence typed) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < typed.length() && out.length() < MAX; i++) {
            char c = typed.charAt(i);
            boolean space = c == ' ' && out.length() > 0 && out.charAt(out.length() - 1) != ' ';
            if (space || c != ' ' && drawable(c)) out.append(c);
        }
        String name = out.toString().trim();
        return name.isEmpty() ? DEFAULT : name;
    }

    /** The game's fonts have no fallback for a missing letter; all of them have the Latin ones. */
    static boolean drawable(char c) {
        return c < 0x180 && Character.isLetterOrDigit(c) || " -_.'!".indexOf(c) >= 0;
    }

    private PlayerName() {
    }
}
