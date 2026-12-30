package com.itamio.aicitizens.script;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The `$pos` chat shorthand: when the player types `$pos` and presses space,
 * `$pos ` becomes the player's current block coordinates ("x y z ").
 * Pure Java so unit tests (and the server-side fallback) share the same logic.
 */
public final class PosExpander {
    private static final Pattern POS_WITH_SPACE = Pattern.compile("(?i)\\$pos ");
    private static final Pattern POS_BARE = Pattern.compile("(?i)\\$pos");

    private PosExpander() {
    }

    public static String coordinates(int x, int y, int z) {
        return x + " " + y + " " + z;
    }

    /** Replaces `$pos ` (the state right after the player presses space) with coordinates plus a space. */
    public static String expandTrailingSpace(String text, int x, int y, int z) {
        if (text == null || text.indexOf('$') < 0) {
            return text == null ? "" : text;
        }
        return POS_WITH_SPACE.matcher(text).replaceAll(Matcher.quoteReplacement(coordinates(x, y, z) + " "));
    }

    /** Replaces every remaining `$pos` (bare or followed by space) with coordinates. */
    public static String expand(String text, int x, int y, int z) {
        if (text == null || text.indexOf('$') < 0) {
            return text == null ? "" : text;
        }
        return POS_BARE.matcher(text).replaceAll(Matcher.quoteReplacement(coordinates(x, y, z)));
    }

    public static boolean containsPos(String text) {
        return text != null && text.indexOf('$') >= 0 && POS_BARE.matcher(text).find();
    }
}
