package com.playstation.runsackboyrun;

public class PlayerNameTest {
    static void check(String typed, String want) {
        String got = PlayerName.clean(typed);
        if (!got.equals(want)) throw new AssertionError("'" + typed + "' gave '" + got + "', not '" + want + "'");
    }

    public static void main(String[] args) {
        check("Player One", "Player One");
        check("  Zażółć  gęślą ", "Zażółć gęślą");
        check("%s%n", "sn");
        check("", "Me");
        check("%%% ", "Me");
        check("a\nb\uD83D\uDE00c", "abc");
        check("ABCDEFGHIJKLMNOPQRST", "ABCDEFGHIJKLMNOP");
        check("\u3042\u0416x", "x");
        if (PlayerName.clean("\u017C".repeat(40)).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 63)
            throw new AssertionError("too many bytes for the game's 64-byte buffer");
        System.out.println("name ok");
    }
}
