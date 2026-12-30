package com.itamio.aicitizens.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Built-in AI provider presets. Endpoints, wire formats and default model ids
 * are distilled from the models.dev catalog (the same public catalog the
 * opencode CLI reads its provider list from) plus each provider's documented
 * API. Every entry is only a preset: the base URL and model can always be
 * edited in the configuration GUI, and "Custom" accepts any endpoint.
 */
public final class ProviderCatalog
{
    public static final String CUSTOM_ID = "custom";

    /** How a provider's HTTP API is spoken. */
    public enum WireFormat
    {
        OPENAI("openai"),
        ANTHROPIC("anthropic"),
        GEMINI("gemini");

        private final String id;

        WireFormat(String id)
        {
            this.id = id;
        }

        public String getId()
        {
            return this.id;
        }

        public static WireFormat fromId(String id)
        {
            if (id != null)
            {
                for (WireFormat format : values())
                {
                    if (format.id.equalsIgnoreCase(id.trim()))
                    {
                        return format;
                    }
                }
            }
            return OPENAI;
        }

        public WireFormat next()
        {
            WireFormat[] all = values();
            return all[(this.ordinal() + 1) % all.length];
        }
    }

    /** One provider preset. */
    public static final class Provider
    {
        public final String id;
        public final String name;
        public final String baseUrl;
        public final WireFormat wire;
        public final String defaultModel;
        public final String envVar;
        public final boolean needsKey;

        Provider(String id, String name, String baseUrl, WireFormat wire, String defaultModel, String envVar, boolean needsKey)
        {
            this.id = id;
            this.name = name;
            this.baseUrl = baseUrl;
            this.wire = wire;
            this.defaultModel = defaultModel;
            this.envVar = envVar;
            this.needsKey = needsKey;
        }

        public String getHint()
        {
            if (!this.needsKey)
            {
                return "no key needed";
            }
            return this.envVar == null || this.envVar.isEmpty() ? "" : "key: " + this.envVar;
        }
    }

    private static final List<Provider> PROVIDERS;

    static
    {
        List<Provider> list = new ArrayList<Provider>();
        // Endpoints verified against models.dev (api field) and each provider's docs.
        list.add(new Provider("opencode-go", "OpenCode Go", "https://opencode.ai/inference/go/openai/v1", WireFormat.OPENAI, "beam-contributor", "OPENCODE_API_KEY", true));
        list.add(new Provider("opencode", "OpenCode", "https://opencode.ai/inference/openai/v1", WireFormat.OPENAI, "beam-contributor", "OPENCODE_API_KEY", true));
        list.add(new Provider("zen", "OpenCode Zen", "https://opencode.ai/zen/v1", WireFormat.OPENAI, "big-pickle", "OPENCODE_ZEN_API_KEY", false));
        list.add(new Provider("openai", "OpenAI / ChatGPT", "https://api.openai.com/v1", WireFormat.OPENAI, "gpt-5.4", "OPENAI_API_KEY", true));
        list.add(new Provider("anthropic", "Anthropic / Claude", "https://api.anthropic.com", WireFormat.ANTHROPIC, "claude-sonnet-5-5", "ANTHROPIC_API_KEY", true));
        list.add(new Provider("google", "Google / Gemini", "https://generativelanguage.googleapis.com", WireFormat.GEMINI, "gemini-flash-latest", "GEMINI_API_KEY", true));
        list.add(new Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", WireFormat.OPENAI, "deepseek-v4-flash", "DEEPSEEK_API_KEY", true));
        list.add(new Provider("zai", "Z.AI / GLM", "https://api.z.ai/api/paas/v4", WireFormat.OPENAI, "glm-5.4", "ZHIPU_API_KEY", true));
        list.add(new Provider("zhipuai", "Zhipu / GLM (China)", "https://open.bigmodel.cn/api/paas/v4", WireFormat.OPENAI, "glm-5.4", "ZHIPU_API_KEY", true));
        list.add(new Provider("cline-pass", "Cline", "https://api.cline.bot/api/v1", WireFormat.OPENAI, "cline-pass/glm-5.3", "CLINE_API_KEY", true));
        list.add(new Provider("groq", "Groq", "https://api.groq.com/openai/v1", WireFormat.OPENAI, "llama-3.3-70b-versatile", "GROQ_API_KEY", true));
        list.add(new Provider("mistral", "Mistral", "https://api.mistral.ai/v1", WireFormat.OPENAI, "mistral-large-latest", "MISTRAL_API_KEY", true));
        list.add(new Provider("xai", "xAI / Grok", "https://api.x.ai/v1", WireFormat.OPENAI, "grok-4.5", "XAI_API_KEY", true));
        list.add(new Provider("moonshotai", "Moonshot / Kimi", "https://api.moonshot.ai/v1", WireFormat.OPENAI, "kimi-k3", "MOONSHOT_API_KEY", true));
        list.add(new Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", WireFormat.OPENAI, "openai/gpt-6.3-astra", "OPENROUTER_API_KEY", true));
        list.add(new Provider("ollama-cloud", "Ollama Cloud", "https://ollama.com/v1", WireFormat.OPENAI, "glm-5.4", "OLLAMA_API_KEY", true));
        list.add(new Provider("ollama-local", "Ollama (local)", "http://localhost:11434/v1", WireFormat.OPENAI, "llama3.2", "", false));
        list.add(new Provider("lmstudio", "LM Studio (local)", "http://127.0.0.1:1234/v1", WireFormat.OPENAI, "", "LMSTUDIO_API_KEY", false));
        list.add(new Provider(CUSTOM_ID, "Custom provider", "", WireFormat.OPENAI, "", "", false));
        PROVIDERS = Collections.unmodifiableList(list);
    }

    private ProviderCatalog()
    {
    }

    public static List<Provider> all()
    {
        return PROVIDERS;
    }

    public static Provider get(String id)
    {
        if (id != null)
        {
            for (Provider provider : PROVIDERS)
            {
                if (provider.id.equalsIgnoreCase(id.trim()))
                {
                    return provider;
                }
            }
        }
        return get(CUSTOM_ID);
    }

    public static boolean exists(String id)
    {
        if (id == null)
        {
            return false;
        }
        for (Provider provider : PROVIDERS)
        {
            if (provider.id.equalsIgnoreCase(id.trim()))
            {
                return true;
            }
        }
        return false;
    }

    /** The display name for an id, falling back to the id itself for unknown custom ids. */
    public static String displayName(String id)
    {
        if (exists(id))
        {
            return get(id).name;
        }
        return id == null || id.isEmpty() ? "Custom provider" : id;
    }
}
