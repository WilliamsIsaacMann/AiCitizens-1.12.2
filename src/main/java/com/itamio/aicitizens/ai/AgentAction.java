package com.itamio.aicitizens.ai;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * One parsed agent turn: either a command line to run on the citizen or a
 * done/summary finish. Pure Java, unit-testable.
 */
public final class AgentAction {
    public final String command;
    public final String summary;
    public final boolean done;

    private AgentAction(String command, String summary, boolean done) {
        this.command = command;
        this.summary = summary == null ? "" : summary;
        this.done = done;
    }

    /** Returns null when the reply is not a usable action object. */
    public static AgentAction parse(String content) {
        String json = AiClient.extractJsonObject(content);
        if (json == null) {
            return null;
        }
        try {
            JsonElement element = new JsonParser().parse(json);
            if (!element.isJsonObject()) {
                return null;
            }
            JsonObject object = element.getAsJsonObject();
            String command = null;
            boolean done = false;
            String summary = "";
            if (object.has("command") && !object.get("command").isJsonNull()) {
                String value = object.get("command").getAsString().trim();
                if (!value.isEmpty()) {
                    command = value;
                }
            }
            if (command == null && (object.has("commands") || object.has("script"))) {
                String key = object.has("commands") ? "commands" : "script";
                JsonElement list = object.get(key);
                if (list != null && list.isJsonArray()) {
                    StringBuilder joined = new StringBuilder();
                    for (JsonElement step : list.getAsJsonArray()) {
                        if (step == null || step.isJsonNull()) {
                            continue;
                        }
                        String value = step.getAsString().trim();
                        if (value.isEmpty()) {
                            continue;
                        }
                        if (joined.length() > 0) {
                            joined.append("; ");
                        }
                        joined.append(value);
                    }
                    if (joined.length() > 0) {
                        command = "script " + joined;
                    }
                }
            }
            if (object.has("done") && !object.get("done").isJsonNull()) {
                try {
                    done = object.get("done").getAsBoolean();
                } catch (Throwable ignored) {
                    done = false;
                }
            }
            if (object.has("summary") && !object.get("summary").isJsonNull()) {
                try {
                    summary = object.get("summary").getAsString();
                } catch (Throwable ignored) {
                    summary = "";
                }
            }
            if (command == null) {
                if (done || object.has("summary")) {
                    return new AgentAction(null, summary, true);
                }
                return null;
            }
            return new AgentAction(command, summary, done);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
