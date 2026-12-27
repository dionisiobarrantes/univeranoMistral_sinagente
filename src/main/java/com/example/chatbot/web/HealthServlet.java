package com.example.chatbot.web;

import com.example.chatbot.json.Json;
import com.example.chatbot.mistral.ChatBackend;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@WebServlet("/api/health")
public class HealthServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        ChatBackend backend = (ChatBackend) getServletContext().getAttribute(MistralContextListener.ATTRIBUTE);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("mode", backend != null ? backend.description() : "no inicializado");
        body.put("apiKeyConfigured", backend != null && backend.hasApiKey());
        resp.setContentType("application/json; charset=utf-8");
        resp.getWriter().write(Json.write(body));
    }
}
