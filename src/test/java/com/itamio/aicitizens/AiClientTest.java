package com.itamio.aicitizens;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.itamio.aicitizens.ai.AiClient;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiClientTest {
    @Test
    public void extractsOpenAiReply() {
        JsonObject reply = new JsonParser().parse(
                "{\"choices\":[{\"message\":{\"content\":\"hello from openai\"}}]}").getAsJsonObject();
        assertEquals("hello from openai", AiClient.extractText(reply));
    }

    @Test
    public void extractsAnthropicReply() {
        JsonObject reply = new JsonParser().parse(
                "{\"content\":[{\"type\":\"text\",\"text\":\"hello from claude\"}]}").getAsJsonObject();
        assertEquals("hello from claude", AiClient.extractText(reply));
    }

    @Test
    public void extractsGeminiReply() {
        JsonObject reply = new JsonParser().parse(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"hello from gemini\"}]}}]}").getAsJsonObject();
        assertEquals("hello from gemini", AiClient.extractText(reply));
    }

    @Test
    public void extractsFirstBalancedJsonObject() {
        String reply = "Sure! Here is the profile:\n```json\n{\"a\":{\"b\":\"brace } inside string\"},\"c\":[1,2]}\n```\nDone.";
        assertEquals("{\"a\":{\"b\":\"brace } inside string\"},\"c\":[1,2]}", AiClient.extractJsonObject(reply));
        assertNull(AiClient.extractJsonObject("no json here"));
        assertNull(AiClient.extractJsonObject("{\"unclosed\": true"));
    }

    @Test
    public void sanitizesSecrets() {
        String clean = AiClient.sanitize("GET https://x/v1?key=SECRET123 failed with SECRET123", "SECRET123");
        assertFalse(clean.contains("SECRET123"));
        assertTrue(clean.contains("redacted"));
    }
}
