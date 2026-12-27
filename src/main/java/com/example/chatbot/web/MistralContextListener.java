package com.example.chatbot.web;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.ChatBackend;
import com.example.chatbot.mistral.DirectRagClient;
import com.example.chatbot.mistral.MistralClient;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

@WebListener
public class MistralContextListener implements ServletContextListener {

    public static final String ATTRIBUTE = "chatBackend";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        AppConfig config = AppConfig.fromEnv();
        ChatBackend backend = config.isDirect() ? new DirectRagClient(config) : new MistralClient(config);
        context.setAttribute(ATTRIBUTE, backend);
        context.log("univerano: backend " + backend.description());
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        event.getServletContext().removeAttribute(ATTRIBUTE);
    }
}
