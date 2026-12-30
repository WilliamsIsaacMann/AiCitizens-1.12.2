package com.itamio.aicitizens.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure parsing helpers for the citizen script command language. */
public final class ScriptParser {
    private ScriptParser() {
    }

    /** Splits a script (commands separated by `;` or newlines) into trimmed non-empty lines. */
    public static List<String> splitScript(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        String[] parts = text.split("[;\\r\\n]+");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    /** First whitespace-delimited token, lower-cased (e.g. "Walk" -> "walk"). */
    public static String commandName(String line) {
        if (line == null) {
            return "";
        }
        String trimmed = line.trim();
        int space = trimmed.indexOf(' ');
        String name = space < 0 ? trimmed : trimmed.substring(0, space);
        return name.toLowerCase(Locale.ROOT);
    }

    /** Everything after the command name, trimmed (spaces preserved). */
    public static String commandRest(String line) {
        if (line == null) {
            return "";
        }
        String trimmed = line.trim();
        int space = trimmed.indexOf(' ');
        return space < 0 ? "" : trimmed.substring(space + 1).trim();
    }

    /** Adds the minecraft: namespace when missing and lower-cases the id. */
    public static String normalizeBlockId(String id) {
        if (id == null) {
            return "";
        }
        String value = id.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return "";
        }
        if (value.indexOf(':') < 0) {
            value = "minecraft:" + value;
        }
        return value;
    }

    /**
     * Block filter matching: null/empty/all/* matches everything; a trailing *
     * matches a prefix; otherwise exact registry name. Ids without a namespace
     * default to minecraft.
     */
    public static boolean matchesBlockFilter(String registryName, String filter) {
        if (filter == null || filter.trim().isEmpty() || "all".equalsIgnoreCase(filter.trim()) || "*".equals(filter.trim())) {
            return true;
        }
        if (registryName == null) {
            return false;
        }
        String name = registryName.toLowerCase(Locale.ROOT);
        String wanted = normalizeBlockId(filter);
        if (wanted.isEmpty()) {
            return true;
        }
        if (wanted.endsWith("*")) {
            return name.startsWith(wanted.substring(0, wanted.length() - 1));
        }
        return name.equals(wanted);
    }
}
