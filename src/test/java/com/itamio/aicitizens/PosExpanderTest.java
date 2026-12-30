package com.itamio.aicitizens;

import com.itamio.aicitizens.script.PosExpander;
import com.itamio.aicitizens.script.ScriptParser;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PosExpanderTest {
    @Test
    public void expandsPosFollowedBySpace() {
        assertEquals("dig from 10 64 -5 to 20 65 6 ", PosExpander.expandTrailingSpace("dig from $pos to 20 65 6 ", 10, 64, -5));
        assertEquals("dig from 10 64 -5  to 20 65 6 ", PosExpander.expandTrailingSpace("dig from $pos  to 20 65 6 ", 10, 64, -5));
    }

    @Test
    public void expandsEveryPosWithTrailingSpace() {
        assertEquals("a 1 2 3  b 1 2 3  c", PosExpander.expandTrailingSpace("a $pos b $pos c", 1, 2, 3));
    }

    @Test
    public void onlyReplacesWhenSpacePresentForTrailingMode() {
        assertEquals("dig at $pos", PosExpander.expandTrailingSpace("dig at $pos", 1, 2, 3));
        assertEquals("dig at 1 2 3", PosExpander.expand("dig at $pos", 1, 2, 3));
    }

    @Test
    public void caseInsensitiveAndNegativeCoords() {
        assertEquals("go -12 70 -34 ", PosExpander.expandTrailingSpace("go $POS ", -12, 70, -34));
        assertEquals("() -> -12 70 -34", PosExpander.expand("() -> $Pos", -12, 70, -34));
        assertTrue(PosExpander.containsPos("take $pos"));
        assertFalse(PosExpander.containsPos("take position"));
    }

    @Test
    public void splitsScriptLinesAndNormalizesCommands() {
        List<String> lines = ScriptParser.splitScript("walk 1 2 3; say hi there\n dig 1 2 3 ;");
        assertEquals(3, lines.size());
        assertEquals("walk 1 2 3", lines.get(0));
        assertEquals("say hi there", lines.get(1));
        assertEquals("dig 1 2 3", lines.get(2));
        assertEquals("walk", ScriptParser.commandName("Walk 1 2 3"));
        assertEquals("1 2 3", ScriptParser.commandRest("walk 1 2 3"));
        assertEquals("minecraft:stone", ScriptParser.normalizeBlockId("stone"));
        assertEquals("mod:block", ScriptParser.normalizeBlockId("Mod:Block"));
    }

    @Test
    public void blockFilterMatchesExactPrefixAndAll() {
        assertTrue(ScriptParser.matchesBlockFilter("minecraft:stone", "stone"));
        assertTrue(ScriptParser.matchesBlockFilter("minecraft:stone", "minecraft:stone"));
        assertFalse(ScriptParser.matchesBlockFilter("minecraft:stone", "minecraft:dirt"));
        assertTrue(ScriptParser.matchesBlockFilter("minecraft:log", "minecraft:log*"));
        assertTrue(ScriptParser.matchesBlockFilter("minecraft:stone", "all"));
        assertTrue(ScriptParser.matchesBlockFilter("minecraft:stone", null));
    }
}
