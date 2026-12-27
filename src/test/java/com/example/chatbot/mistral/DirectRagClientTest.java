package com.example.chatbot.mistral;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.json.Json;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DirectRagClientTest {

    private static int checks;

    public static void main(String[] args) throws Exception {
        testClassifier();
        testModelRouting();
        System.out.println("DirectRagClientTest: " + checks + " comprobaciones superadas");
    }

    private static void testClassifier() {
        check(!DirectRagClient.isPriceQuery("¿Dónde se celebra el evento?", false), "pregunta general");
        check(DirectRagClient.isPriceQuery("¿Cuáles son los precios?", false), "precios generales");
        check(DirectRagClient.isPriceQuery("¿Cuánto cuesta el fin de semana?", false), "precio de fin de semana");
        check(!DirectRagClient.isPriceQuery("¿Cuál es el precio de la lanzadera?", false), "precio de transporte");
        check(DirectRagClient.isPriceQuery("¿Y para los niños?", true), "seguimiento infantil");
        check(!DirectRagClient.isPriceQuery("¿Y para los niños?", false), "seguimiento sin historial");
        check(DirectRagClient.isPriceQuery("¿Y en litera?", true), "seguimiento de alojamiento");
        check(DirectRagClient.isPriceQuery("¿Y antes del 1 de julio?", true), "seguimiento de vigencia");
        check(DirectRagClient.isPriceQuery("¿Y con la tarifa normal?", true), "seguimiento de tarifa");
        check(!DirectRagClient.isPriceQuery("¿Háblame del programa?", true), "cambio de tema");
    }

    private static void testModelRouting() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> models = new ArrayList<>();
        List<String> paths = new ArrayList<>();
        List<String> instructions = new ArrayList<>();
        server.createContext("/v1/libraries/test/documents", exchange -> respond(exchange, "{\"data\":[]}"));
        server.createContext("/v1/conversations", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            paths.add(path);
            if (path.equals("/v1/conversations")) {
                Map<String, Object> body = Json.parseObject(request);
                String model = Json.asString(body.get("model"));
                models.add(model);
                instructions.add(Json.asString(body.get("instructions")));
                respond(exchange, "{\"conversation_id\":\"conv-" + model + "\",\"outputs\":[]}");
            } else {
                respond(exchange, "{\"outputs\":[]}");
            }
        });
        server.start();
        try {
            AppConfig config = new AppConfig(
                    "test", "http://127.0.0.1:" + server.getAddress().getPort(), "agent", "directo",
                    "small", "large", List.of("test"), 0);
            DirectRagClient client = new DirectRagClient(config);
            client.chat("general", "¿Dónde se celebra el evento?");
            client.chat("prices", "¿Cuáles son los precios?");
            client.chat("prices", "¿Y en litera?");
            client.chat("general", "¿Cuál es el programa?");
            check(models.equals(List.of("small", "large")), "modelos de apertura: " + models);
            check(!instructions.get(0).contains("PROACTIVIDAD"), "prompt general sin proactividad de precios");
            check(instructions.get(1).contains("PROACTIVIDAD"), "prompt de precios proactivo");
            check(!instructions.get(0).contains("TONO:"), "prompt general sin instrucción de tono de precios");
            check(instructions.get(1).contains("TONO:"), "prompt de precios con tono cercano");
            check(paths.get(2).equals("/v1/conversations/conv-large"), "historial de precios: " + paths);
            check(paths.get(3).equals("/v1/conversations/conv-small"), "historial general: " + paths);
        } finally {
            server.stop(0);
        }
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
