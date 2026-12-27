package com.example.chatbot;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.ChatBackend;
import com.example.chatbot.mistral.DirectRagClient;
import com.example.chatbot.mistral.MistralClient;
import com.example.chatbot.web.ChatServer;

public class Main {

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.fromEnv();
        ChatBackend backend = config.isDirect() ? new DirectRagClient(config) : new MistralClient(config);
        ChatServer server = new ChatServer(config.port(), backend);
        server.start();

        System.out.println("==================================================");
        System.out.println(" Chatbot Universidad de Verano arrancado");
        System.out.println(" Abre en tu navegador: http://localhost:" + server.port());
        System.out.println(" Modo: " + backend.description());
        System.out.println(" API key configurada: " + (backend.hasApiKey() ? "sí" : "NO (define MISTRAL_API_KEY)"));
        System.out.println("==================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
    }
}
