package com.chronicles.ai.config;

import com.chronicles.ai.AiProvider;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "chronicles.ai")
public class AiProperties {

    private int connectTimeoutMs = 5_000;
    private int readTimeoutMs = 50_000;
    private int assistMaxPerMinute = 20;
    private int testMaxPerMinute = 10;
    private int maxImproveInputChars = 15_000;
    private int maxContextChars = 10_000;

    private String geminiBaseUrl = "https://generativelanguage.googleapis.com";
    private String openaiBaseUrl = "https://api.openai.com";
    private String claudeBaseUrl = "https://api.anthropic.com";
    private String grokBaseUrl = "https://api.x.ai";

    private Map<AiProvider, ProviderConfig> providers = defaultProviders();

    @Data
    public static class ProviderConfig {
        private String displayName;
        private boolean recommended;
        private String docsUrl;
        private String badge;
        private List<ModelOption> models;
    }

    @Data
    public static class ModelOption {
        private String id;
        private String label;
        private String tier;
        private boolean defaultModel;

        public ModelOption() {
        }

        public ModelOption(String id, String label, String tier, boolean defaultModel) {
            this.id = id;
            this.label = label;
            this.tier = tier;
            this.defaultModel = defaultModel;
        }
    }

    private static Map<AiProvider, ProviderConfig> defaultProviders() {
        Map<AiProvider, ProviderConfig> map = new EnumMap<>(AiProvider.class);

        ProviderConfig gemini = new ProviderConfig();
        gemini.setDisplayName("Google Gemini");
        gemini.setRecommended(true);
        gemini.setBadge("Gratuito disponível");
        gemini.setDocsUrl("https://aistudio.google.com/apikey");
        gemini.setModels(List.of(
                new ModelOption("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", "Econômico / Rápido", false),
                new ModelOption("gemini-2.5-flash", "Gemini 2.5 Flash", "Equilibrado", true),
                new ModelOption("gemini-2.5-pro", "Gemini 2.5 Pro", "Avançado", false)
        ));
        map.put(AiProvider.GEMINI, gemini);

        ProviderConfig openai = new ProviderConfig();
        openai.setDisplayName("OpenAI");
        openai.setRecommended(false);
        openai.setDocsUrl("https://platform.openai.com/api-keys");
        openai.setModels(List.of(
                new ModelOption("gpt-4.1-nano", "GPT-4.1 Nano", "Econômico / Rápido", false),
                new ModelOption("gpt-4.1-mini", "GPT-4.1 Mini", "Equilibrado", true),
                new ModelOption("gpt-4.1", "GPT-4.1", "Avançado", false)
        ));
        map.put(AiProvider.OPENAI, openai);

        ProviderConfig claude = new ProviderConfig();
        claude.setDisplayName("Anthropic Claude");
        claude.setRecommended(false);
        claude.setDocsUrl("https://console.anthropic.com/settings/keys");
        claude.setModels(List.of(
                new ModelOption("claude-haiku-4-5", "Claude Haiku 4.5", "Econômico / Rápido", false),
                new ModelOption("claude-sonnet-4-5", "Claude Sonnet 4.5", "Equilibrado", true),
                new ModelOption("claude-opus-4-5", "Claude Opus 4.5", "Avançado", false)
        ));
        map.put(AiProvider.CLAUDE, claude);

        ProviderConfig grok = new ProviderConfig();
        grok.setDisplayName("xAI Grok");
        grok.setRecommended(false);
        grok.setDocsUrl("https://console.x.ai/");
        grok.setModels(List.of(
                new ModelOption("grok-3-mini", "Grok 3 Mini", "Econômico / Rápido", false),
                new ModelOption("grok-3", "Grok 3", "Equilibrado", true),
                new ModelOption("grok-4-fast-non-reasoning", "Grok 4 Fast", "Avançado", false)
        ));
        map.put(AiProvider.GROK, grok);

        return map;
    }
}
