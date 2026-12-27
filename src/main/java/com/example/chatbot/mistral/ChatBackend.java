package com.example.chatbot.mistral;

public interface ChatBackend {

    record ChatResult(String conversationId, String reply) {}

    ChatResult chat(String conversationId, String message);

    String description();

    boolean hasApiKey();
}
