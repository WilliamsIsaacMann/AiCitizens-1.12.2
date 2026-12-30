package com.itamio.aicitizens;

import com.itamio.aicitizens.ai.AgentAction;
import com.itamio.aicitizens.ai.CitizenPrompts;
import com.itamio.aicitizens.ai.ProviderCatalog;
import com.itamio.aicitizens.config.AiCitizensConfig;
import com.itamio.aicitizens.script.ScriptParser;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ScriptAndAiCoreTest {
    @Test
    public void openCodeGoDefaultModelIsBeamContributor() {
        assertEquals("beam-contributor", AiCitizensConfig.DEFAULT_MODEL);
        assertEquals("beam-contributor", ProviderCatalog.get("opencode-go").defaultModel);
        assertEquals("beam-contributor", ProviderCatalog.get("opencode").defaultModel);
        assertEquals("https://opencode.ai/inference/go/openai/v1", ProviderCatalog.get("opencode-go").baseUrl);
    }

    @Test
    public void parsesCommandAndDoneActions() {
        AgentAction command = AgentAction.parse("{\"command\":\"digfromto 1 64 2 3 64 4\"}");
        assertNotNull(command);
        assertFalse(command.done);
        assertEquals("digfromto 1 64 2 3 64 4", command.command);

        AgentAction done = AgentAction.parse("```json\n{\"done\":true,\"summary\":\"Dug the area\"}\n```");
        assertNotNull(done);
        assertTrue(done.done);
        assertNull(done.command);
        assertEquals("Dug the area", done.summary);

        AgentAction list = AgentAction.parse("{\"commands\":[\"walk 1 2 3\",\"say hi\"]}");
        assertNotNull(list);
        assertEquals("script walk 1 2 3; say hi", list.command);

        assertNull(AgentAction.parse("just some prose"));
        assertNull(AgentAction.parse("{\"unrelated\":1}"));
    }

    @Test
    public void promptTeachesEveryRequiredCommand() {
        String prompt = CitizenPrompts.system();
        for (String command : new String[] {"walk", "digfromto", "dig", "place", "collect", "inventory",
                "besttool", "say", "pos", "status", "wait", "stop", "script"}) {
            assertTrue("missing command " + command, prompt.contains(command));
        }
        assertTrue(CitizenPrompts.userTask("CITIZEN: name=Tom12", "dig from 1 2 3 to 4 5 6").contains("dig from 1 2 3 to 4 5 6"));
    }

    @Test
    public void scriptSplittingHandlesMultipleSteps() {
        assertEquals(3, ScriptParser.splitScript("say hi; walk 1 2 3; dig 1 2 3").size());
        assertEquals(0, ScriptParser.splitScript("  ; ; ").size());
    }
}
