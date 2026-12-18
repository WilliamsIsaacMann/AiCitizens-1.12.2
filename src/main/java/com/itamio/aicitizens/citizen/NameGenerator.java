package com.itamio.aicitizens.citizen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Produces human-looking Minecraft user names ("Tom12", "Mia", "Lucas07") instead of
 * random-letter bot names. Pure Java so it is unit-testable without Minecraft.
 */
public final class NameGenerator {
    private static final String[] FIRST_NAMES = {
            "Tom", "Mia", "Lucas", "Emma", "Noah", "Olivia", "Liam", "Ava", "Ethan", "Sophie",
            "Mason", "Isabella", "James", "Amelia", "Ben", "Charlotte", "Jack", "Harper", "Leo", "Ella",
            "Henry", "Grace", "Owen", "Chloe", "Ryan", "Zoe", "Adam", "Nora", "Max", "Lily",
            "Sam", "Ruby", "Alex", "Hannah", "Daniel", "Maya", "Luke", "Alice", "Nathan", "Julia",
            "Caleb", "Eva", "Isaac", "Anna", "Dylan", "Sarah", "Miles", "Clara", "Jude", "Iris",
            "Finn", "Rose", "Cole", "Daisy", "Sean", "Fiona", "Dean", "Holly", "Kai", "Jade",
            "Ravi", "Aisha", "Kenji", "Yuna", "Diego", "Lucia", "Omar", "Layla", "Ivan", "Nadia",
            "Marco", "Sofia", "Andre", "Leila", "Felix", "Ingrid", "Hugo", "Tessa", "Arjun", "Priya"
    };

    /** Lower-case fragments that make a name look machine generated. */
    private static final List<String> FORBIDDEN_FRAGMENTS = Arrays.asList(
            "copy", "clone", "bot", "npc", "citizen", "fake", "test", "gpt", "llm", "ai_", "_ai", "player_"
    );

    private static final Pattern NATURAL = Pattern.compile("^[A-Z][a-z]{2,12}(?:_[A-Z][a-z]{2,12}|_[0-9]{1,2})?[0-9]{0,2}$");

    private NameGenerator() {
    }

    /** Returns a natural, unused name or null if the space is exhausted (practically never). */
    public static String next(Random random, Set<String> taken) {
        for (int attempt = 0; attempt < 500; attempt++) {
            String base = FIRST_NAMES[random.nextInt(FIRST_NAMES.length)];
            String candidate;
            int roll = random.nextInt(100);
            if (roll < 45) {
                candidate = base;
            } else if (roll < 90) {
                candidate = base + (random.nextInt(99) + 1);
            } else if (roll < 97) {
                candidate = base + String.format(Locale.ROOT, "%02d", random.nextInt(100));
            } else {
                String second = FIRST_NAMES[random.nextInt(FIRST_NAMES.length)];
                if (second.equals(base)) {
                    continue;
                }
                candidate = base + "_" + second;
            }
            if (candidate.length() <= 16 && isNatural(candidate) && (taken == null || !taken.contains(candidate))) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * True when a name looks like a person chose it. Rejects names with random letters,
     * lowercase machine prefixes, "copy_", 3+ digit noise and long consonant runs.
     */
    public static boolean isNatural(String name) {
        if (name == null || name.length() < 3 || name.length() > 16) {
            return false;
        }
        if (!NATURAL.matcher(name).matches()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String fragment : FORBIDDEN_FRAGMENTS) {
            if (lower.contains(fragment)) {
                return false;
            }
        }
        // No long unpronounceable consonant runs (e.g. "hxgkq").
        int run = 0;
        for (int i = 0; i < name.length(); i++) {
            char c = Character.toLowerCase(name.charAt(i));
            if (c >= 'a' && c <= 'z' && "aeiou".indexOf(c) < 0) {
                run++;
                if (run >= 5) {
                    return false;
                }
            } else {
                run = 0;
            }
        }
        return true;
    }

    /** Accepts an AI-suggested name only if it passes the same naturalness rules. */
    public static String sanitizeSuggested(String suggested, Set<String> taken) {
        if (suggested == null) {
            return null;
        }
        String trimmed = suggested.trim();
        if (!isNatural(trimmed)) {
            return null;
        }
        if (taken != null && taken.contains(trimmed)) {
            return null;
        }
        return trimmed;
    }

    /** Builds a pool of n natural names, all distinct and none in taken. */
    public static List<String> pool(Random random, Set<String> taken, int n) {
        List<String> out = new ArrayList<String>();
        Set<String> used = new java.util.HashSet<String>();
        if (taken != null) {
            used.addAll(taken);
        }
        for (int i = 0; i < n; i++) {
            String name = next(random, used);
            if (name == null) {
                break;
            }
            used.add(name);
            out.add(name);
        }
        return out;
    }
}
