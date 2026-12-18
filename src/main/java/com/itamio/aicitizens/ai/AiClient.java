package com.itamio.aicitizens.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Minimal OpenAI-compatible chat client (works with OpenCode, OpenAI, DeepSeek,
 * LM Studio, Ollama's OpenAI endpoint...). Reply extraction also understands the
 * Anthropic Messages and Gemini shapes so saved transcripts stay portable.
 * No Minecraft classes: unit-testable.
 */
public final class AiClient {
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutMillis;
    private final String sessionId = UUID.randomUUID().toString();

    public AiClient(String baseUrl, String apiKey, String model, int timeoutMillis) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
        this.timeoutMillis = Math.max(3000, timeoutMillis);
    }

    public String chat(String system, String user) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray messages = new JsonArray();
        if (system != null && !system.isEmpty()) {
            JsonObject sys = new JsonObject();
            sys.addProperty("role", "system");
            sys.addProperty("content", system);
            messages.add(sys);
        }
        JsonObject usr = new JsonObject();
        usr.addProperty("role", "user");
        usr.addProperty("content", user);
        messages.add(usr);
        body.add("messages", messages);
        body.addProperty("temperature", 0.2D);
        body.addProperty("stream", false);

        String url = joinUrl("chat/completions");
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(Math.min(15000, timeoutMillis));
        connection.setReadTimeout(timeoutMillis);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "opencode/2.1.4");
        connection.setRequestProperty("x-opencode-client", "cli");
        if (url.contains("/inference/go/")) {
            connection.setRequestProperty("x-opencode-session", sessionId);
        }
        String key = apiKey;
        if (key.isEmpty() && url.contains("opencode.ai")) {
            key = "public";
        }
        if (!key.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + key);
        }

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(payload);
        }

        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        StringBuilder raw = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    raw.append(line).append('\n');
                }
            }
        }
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("AI endpoint HTTP " + code + ": " + sanitize(shorten(raw.toString(), 500), apiKey));
        }
        JsonElement parsed = new JsonParser().parse(raw.toString());
        if (!parsed.isJsonObject()) {
            throw new IllegalStateException("AI endpoint returned non-object reply");
        }
        String text = extractText(parsed.getAsJsonObject());
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalStateException("AI endpoint returned an empty reply");
        }
        return text;
    }

    /** Reads OpenAI, Anthropic or Gemini reply shapes. */
    public static String extractText(JsonObject reply) {
        if (reply == null) {
            return "";
        }
        try {
            if (reply.has("choices") && reply.get("choices").isJsonArray()) {
                JsonArray choices = reply.getAsJsonArray("choices");
                if (choices.size() > 0) {
                    JsonObject first = choices.get(0).getAsJsonObject();
                    if (first.has("message") && first.get("message").isJsonObject()) {
                        JsonObject message = first.getAsJsonObject("message");
                        if (message.has("content") && !message.get("content").isJsonNull()) {
                            return message.get("content").getAsString();
                        }
                    }
                    if (first.has("text") && !first.get("text").isJsonNull()) {
                        return first.get("text").getAsString();
                    }
                }
            }
            if (reply.has("content") && reply.get("content").isJsonArray()) {
                StringBuilder text = new StringBuilder();
                for (JsonElement element : reply.getAsJsonArray("content")) {
                    if (element.isJsonObject()) {
                        JsonObject part = element.getAsJsonObject();
                        if (part.has("text") && !part.get("text").isJsonNull()) {
                            if (text.length() > 0) {
                                text.append('\n');
                            }
                            text.append(part.get("text").getAsString());
                        }
                    }
                }
                return text.toString();
            }
            if (reply.has("candidates") && reply.get("candidates").isJsonArray()) {
                JsonArray candidates = reply.getAsJsonArray("candidates");
                if (candidates.size() > 0) {
                    JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                    if (content != null && content.has("parts")) {
                        StringBuilder text = new StringBuilder();
                        for (JsonElement element : content.getAsJsonArray("parts")) {
                            if (element.isJsonObject() && element.getAsJsonObject().has("text")) {
                                if (text.length() > 0) {
                                    text.append('\n');
                                }
                                text.append(element.getAsJsonObject().get("text").getAsString());
                            }
                        }
                        return text.toString();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** Extracts the first balanced JSON object from a model reply (tolerates code fences and prose). */
    public static String extractJsonObject(String reply) {
        if (reply == null) {
            return null;
        }
        int start = reply.indexOf('{');
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < reply.length(); i++) {
            char c = reply.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return reply.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    public static String sanitize(String message, String apiKey) {
        if (message == null) {
            return "";
        }
        String clean = message;
        if (apiKey != null && !apiKey.isEmpty()) {
            clean = clean.replace(apiKey, "<redacted>");
        }
        return clean.replaceAll("(?i)(key|token|authorization)=([^&\\s]+)", "$1=<redacted>");
    }

    private String joinUrl(String suffix) {
        String base = baseUrl;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/" + suffix;
    }

    private static String shorten(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
