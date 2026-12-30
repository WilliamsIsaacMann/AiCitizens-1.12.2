package com.itamio.aicitizens.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.itamio.aicitizens.ai.ProviderCatalog.WireFormat;
import com.itamio.aicitizens.config.AiCitizensConfig;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Small HTTP client for every supported provider. One request builder and one
 * reply extractor per wire format:
 * - OPENAI: POST {base}/chat/completions, Authorization: Bearer, choices[0].message.content
 * - ANTHROPIC: POST {base}/v1/messages, x-api-key + anthropic-version, content[*].text
 * - GEMINI: POST {base}/v1beta/models/{model}:generateContent?key=, candidates[0].content.parts[*].text
 *
 * Defaults to OpenCode Go with the free beam-contributor model. No Minecraft
 * classes here, so this is unit-testable.
 */
public class AiClient {
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final String reasoningEffort;
    private final int timeoutMillis;
    private final WireFormat wire;
    private final String sessionId = UUID.randomUUID().toString();

    /** OpenAI-compatible client using explicit values (kept for existing callers). */
    public AiClient(String baseUrl, String apiKey, String model, int timeoutMillis) {
        this(baseUrl, apiKey, model, null, WireFormat.OPENAI, timeoutMillis);
    }

    public AiClient(String baseUrl, String apiKey, String model, String reasoningEffort, WireFormat wire, int timeoutMillis) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
        this.reasoningEffort = reasoningEffort == null ? "" : reasoningEffort.trim();
        this.wire = wire == null ? WireFormat.OPENAI : wire;
        this.timeoutMillis = Math.max(3000, timeoutMillis);
    }

    /** Client built from the current config (provider, model, key, key fallbacks and wire format). */
    public static AiClient fromConfig() {
        return new AiClient(
                AiCitizensConfig.resolveBaseUrl(),
                AiCitizensConfig.resolveApiKey(),
                AiCitizensConfig.resolveModel(),
                AiCitizensConfig.reasoningEffort,
                AiCitizensConfig.wireFormat(),
                Math.max(10, AiCitizensConfig.timeoutSeconds) * 1000);
    }

    /** Convenience single-turn chat returning the assistant text. */
    public String chat(String system, String user) throws Exception {
        JsonArray messages = new JsonArray();
        if (system != null && !system.isEmpty()) {
            messages.add(message("system", system));
        }
        messages.add(message("user", user == null ? "" : user));
        return extractText(this.chat(messages, null));
    }

    /** Full conversation request returning the raw provider reply object. */
    public JsonObject chat(JsonArray messages, JsonArray tools) throws Exception {
        switch (this.wire) {
            case ANTHROPIC:
                return this.chatAnthropic(messages);
            case GEMINI:
                return this.chatGemini(messages);
            default:
                return this.chatOpenAi(messages);
        }
    }

    /** Quick liveness/auth probe. */
    public String testKey() throws Exception {
        JsonArray messages = new JsonArray();
        messages.add(message("user", "Reply with the single word OK."));
        String reply = extractText(this.chat(messages, null));
        return reply == null || reply.trim().isEmpty() ? "Connected (empty reply)" : "Connected: " + shorten(reply, 60);
    }

    private static JsonObject message(String role, String content) {
        JsonObject msg = new JsonObject();
        msg.addProperty("role", role);
        msg.addProperty("content", content == null ? "" : content);
        return msg;
    }

    // ---------------- OpenAI-compatible ----------------

    private JsonObject chatOpenAi(JsonArray messages) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", this.model);
        body.add("messages", messages);
        body.addProperty("temperature", 0.2D);
        body.addProperty("stream", false);
        if (!this.reasoningEffort.isEmpty()) {
            body.addProperty("reasoning_effort", this.reasoningEffort);
        }
        String url = this.joinUrl("chat/completions");
        while (true) {
            try {
                return this.post(url, body, this::headersOpenAi);
            } catch (HttpStatusException e) {
                if (e.code != 400) {
                    throw e;
                }
                if (body.has("reasoning_effort")) {
                    body.remove("reasoning_effort");
                    continue;
                }
                if (body.has("temperature")) {
                    body.remove("temperature");
                    continue;
                }
                throw e;
            }
        }
    }

    private void headersOpenAi(HttpURLConnection connection) {
        String key = this.apiKey;
        boolean opencode = connection.getURL().toString().contains("opencode.ai");
        if ("public".equals(key) && !opencode) {
            key = null;
        }
        if (key == null || key.isEmpty()) {
            key = opencode ? "public" : null;
        }
        if (key != null) {
            connection.setRequestProperty("Authorization", "Bearer " + key);
        }
        connection.setRequestProperty("User-Agent", "opencode/2.1.4");
        connection.setRequestProperty("x-opencode-client", "cli");
        // opencode-go routes requests by session; without this header it answers 400 MissingSessionID.
        if (connection.getURL().toString().contains("/inference/go/")) {
            connection.setRequestProperty("x-opencode-session", this.sessionId);
        }
    }

    // ---------------- Anthropic Messages ----------------

    private JsonObject chatAnthropic(JsonArray messages) throws Exception {
        String system = "";
        JsonArray turns = new JsonArray();
        for (JsonElement element : messages) {
            JsonObject message = element.getAsJsonObject();
            String role = message.has("role") ? message.get("role").getAsString() : "user";
            String content = message.has("content") && !message.get("content").isJsonNull()
                    ? message.get("content").getAsString() : "";
            if ("system".equals(role)) {
                system = system.isEmpty() ? content : system + "\n\n" + content;
                continue;
            }
            appendAnthropicTurn(turns, "assistant".equals(role) ? "assistant" : "user", content);
        }
        JsonObject body = new JsonObject();
        body.addProperty("model", this.model);
        body.addProperty("max_tokens", 4096);
        if (!system.isEmpty()) {
            body.addProperty("system", system);
        }
        body.add("messages", turns);
        return this.post(this.joinUrl("v1/messages"), body, connection -> {
            connection.setRequestProperty("x-api-key", this.apiKey);
            connection.setRequestProperty("anthropic-version", ANTHROPIC_VERSION);
        });
    }

    private static void appendAnthropicTurn(JsonArray turns, String role, String content) {
        if (turns.size() > 0) {
            JsonObject last = turns.get(turns.size() - 1).getAsJsonObject();
            if (last.has("role") && role.equals(last.get("role").getAsString()) && last.has("content")) {
                last.addProperty("content", (last.get("content").getAsString() + "\n\n" + content).trim());
                return;
            }
        }
        JsonObject turn = new JsonObject();
        turn.addProperty("role", role);
        turn.addProperty("content", content);
        turns.add(turn);
    }

    // ---------------- Gemini generateContent ----------------

    private JsonObject chatGemini(JsonArray messages) throws Exception {
        String system = "";
        JsonArray contents = new JsonArray();
        for (JsonElement element : messages) {
            JsonObject message = element.getAsJsonObject();
            String role = message.has("role") ? message.get("role").getAsString() : "user";
            String content = message.has("content") && !message.get("content").isJsonNull()
                    ? message.get("content").getAsString() : "";
            if ("system".equals(role)) {
                system = system.isEmpty() ? content : system + "\n\n" + content;
                continue;
            }
            appendGeminiTurn(contents, "assistant".equals(role) ? "model" : "user", content);
        }
        JsonObject body = new JsonObject();
        body.add("contents", contents);
        if (!system.isEmpty()) {
            JsonObject systemInstruction = new JsonObject();
            JsonArray parts = new JsonArray();
            JsonObject part = new JsonObject();
            part.addProperty("text", system);
            parts.add(part);
            systemInstruction.add("parts", parts);
            body.add("systemInstruction", systemInstruction);
        }
        JsonObject generation = new JsonObject();
        generation.addProperty("temperature", 0.2D);
        body.add("generationConfig", generation);
        String url = this.joinUrl("v1beta/models/" + this.model + ":generateContent")
                + (this.apiKey.isEmpty() || "public".equals(this.apiKey) ? "" : "?key=" + urlEncode(this.apiKey));
        return this.post(url, body, connection -> {
        });
    }

    private static void appendGeminiTurn(JsonArray contents, String role, String content) {
        if (contents.size() > 0) {
            JsonObject last = contents.get(contents.size() - 1).getAsJsonObject();
            if (last.has("role") && role.equals(last.get("role").getAsString()) && last.has("parts")) {
                JsonObject part = new JsonObject();
                part.addProperty("text", content);
                last.getAsJsonArray("parts").add(part);
                return;
            }
        }
        JsonObject turn = new JsonObject();
        turn.addProperty("role", role);
        JsonArray parts = new JsonArray();
        JsonObject part = new JsonObject();
        part.addProperty("text", content);
        parts.add(part);
        turn.add("parts", parts);
        contents.add(turn);
    }

    // ---------------- shared plumbing ----------------

    private interface HeaderWriter {
        void write(HttpURLConnection connection);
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
                        if (message.has("reasoning_content") && !message.get("reasoning_content").isJsonNull()) {
                            return message.get("reasoning_content").getAsString();
                        }
                    }
                    if (first.has("text") && !first.get("text").isJsonNull()) {
                        return first.get("text").getAsString();
                    }
                }
            }
            if (reply.has("content")) {
                JsonElement content = reply.get("content");
                if (content.isJsonArray()) {
                    StringBuilder text = new StringBuilder();
                    for (JsonElement element : content.getAsJsonArray()) {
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
                return content.isJsonNull() ? "" : content.getAsString();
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

    /** Removes a known secret and common key/token patterns from a message before logging or chat. */
    public static String sanitize(String message, String apiKey) {
        if (message == null) {
            return "";
        }
        String clean = message;
        if (apiKey != null && !apiKey.isEmpty() && !"public".equals(apiKey)) {
            clean = clean.replace(apiKey, "<redacted>");
        }
        clean = clean.replaceAll("(?i)((?:api[-_]?key|key|token|authorization)=)[^&\\s\"']+", "$1<redacted>");
        clean = clean.replaceAll("(?i)(Bearer\\s+)[A-Za-z0-9._\\-]+", "$1<redacted>");
        return clean;
    }

    /** Removes generic key/token patterns (use when the key value is not at hand). */
    public static String sanitize(String message) {
        return sanitize(message, null);
    }

    private String joinUrl(String suffix) {
        String base = this.baseUrl == null ? "" : this.baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        int slash = suffix.indexOf('/');
        if (slash > 0) {
            String head = suffix.substring(0, slash);
            if (base.endsWith("/" + head)) {
                suffix = suffix.substring(slash + 1);
            }
        }
        return base + "/" + suffix;
    }

    private JsonObject post(String url, JsonObject body, HeaderWriter headers) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(Math.min(15000, this.timeoutMillis));
        connection.setReadTimeout(this.timeoutMillis);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "application/json");
        headers.write(connection);
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(payload);
        }
        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        StringBuilder text = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    text.append(line).append('\n');
                }
            }
        }
        if (code < 200 || code >= 300) {
            throw new HttpStatusException(code, sanitize(shorten(text.toString(), 500), this.apiKey));
        }
        JsonElement parsed = new JsonParser().parse(text.toString());
        if (!parsed.isJsonObject()) {
            throw new IllegalStateException("AI endpoint returned a non-object reply");
        }
        return parsed.getAsJsonObject();
    }

    private static String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return value == null ? "" : value;
        }
    }

    private static String shorten(String value, int max) {
        if (value == null) {
            return "";
        }
        String oneLine = value.replace('\n', ' ').trim();
        return oneLine.length() > max ? oneLine.substring(0, max) + "..." : oneLine;
    }

    public static class HttpStatusException extends Exception {
        public final int code;

        public HttpStatusException(int code, String body) {
            super("AI endpoint HTTP " + code + ": " + (body.length() > 500 ? body.substring(0, 500) : body));
            this.code = code;
        }
    }
}
