package com.itamio.aicitizens;

import com.itamio.aicitizens.citizen.NameGenerator;
import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class NameGeneratorTest {
    @Test
    public void acceptsNaturalNames() {
        assertTrue(NameGenerator.isNatural("Tom12"));
        assertTrue(NameGenerator.isNatural("Mia"));
        assertTrue(NameGenerator.isNatural("Lucas07"));
        assertTrue(NameGenerator.isNatural("Aisha_22"));
    }

    @Test
    public void rejectsMachineNames() {
        assertFalse(NameGenerator.isNatural("copy_Steve"));
        assertFalse(NameGenerator.isNatural("h128g102"));
        assertFalse(NameGenerator.isNatural("ai_bot_1"));
        assertFalse(NameGenerator.isNatural("npc_test"));
        assertFalse(NameGenerator.isNatural("XxX"));
        assertFalse(NameGenerator.isNatural(""));
        assertFalse(NameGenerator.isNatural(null));
    }

    @Test
    public void generatesUniqueNaturalNamesRespectingTaken() {
        Random random = new Random(42);
        Set<String> taken = new HashSet<String>();
        taken.add("Tom");
        List<String> pool = NameGenerator.pool(random, taken, 50);
        assertEquals(50, pool.size());
        Set<String> unique = new HashSet<String>(pool);
        assertEquals(pool.size(), unique.size());
        for (String name : pool) {
            assertTrue(name, NameGenerator.isNatural(name));
            assertFalse(taken.contains(name));
        }
    }

    @Test
    public void generationIsDeterministicForASeed() {
        String a = NameGenerator.next(new Random(7), new HashSet<String>());
        String b = NameGenerator.next(new Random(7), new HashSet<String>());
        assertNotNull(a);
        assertEquals(a, b);
    }

    @Test
    public void sanitizesAiSuggestions() {
        Set<String> taken = new HashSet<String>();
        taken.add("Mia");
        assertEquals("Tom12", NameGenerator.sanitizeSuggested(" Tom12 ", taken));
        assertEquals(null, NameGenerator.sanitizeSuggested("copy_Steve", taken));
        assertEquals(null, NameGenerator.sanitizeSuggested("Mia", taken));
        assertEquals(null, NameGenerator.sanitizeSuggested("h128g102", taken));
    }
}
