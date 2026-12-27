package com.example.chatbot.config;

import java.util.ArrayList;
import java.util.List;

public record AppConfig(
        String apiKey,
        String baseUrl,
        String agentName,
        String modo,
        String model,
        String priceModel,
        List<String> libraryIds,
        int port) {

    public static final String DEFAULT_LIBRARY_IDS = "01a1c7e2-2584-7583-a4eb-916575296d68";

    public static AppConfig fromEnv() {
        String apiKey = System.getenv("MISTRAL_API_KEY");
        String baseUrl = envOr("MISTRAL_BASE_URL", "https://api.mistral.ai");
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String agentName = envOr("MISTRAL_AGENT_NAME", "univerano-agent");
        String modo = envOr("MISTRAL_MODO", "directo");
        String model = envOr("MISTRAL_MODEL", "mistral-small-latest");
        String priceModel = envOr("MISTRAL_PRICE_MODEL", "mistral-large-latest");

        List<String> libraryIds = new ArrayList<>();
        String libs = System.getenv("MISTRAL_LIBRARY_IDS");
        if (libs == null || libs.isBlank()) {
            libs = DEFAULT_LIBRARY_IDS;
        }
        for (String id : libs.split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) {
                libraryIds.add(trimmed);
            }
        }

        int port = Integer.parseInt(envOr("PORT", "8080"));

        return new AppConfig(apiKey, baseUrl, agentName, modo, model, priceModel, libraryIds, port);
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    public boolean isDirect() {
        return !modo.equalsIgnoreCase("agente");
    }

    private static String envOr(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }
}
