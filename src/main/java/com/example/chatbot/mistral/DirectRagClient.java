package com.example.chatbot.mistral;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.json.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Modo directo: consulta RAG a la library con la API de Conversations, sin el agente
 * del SDK en medio. Una conversación por conversación de usuario (store=true guarda
 * el historial en Mistral, así los seguimientos recuerdan el contexto).
 * El catálogo de documentos se construye al arrancar desde la API de Libraries y se
 * incluye en las instrucciones para que la búsqueda apunte al documento correcto.
 */
public class DirectRagClient implements ChatBackend {

    private static final String INSTRUCTIONS = """
            Eres el asistente de información de la XVI Universidad de Verano Anticapitalista (La Granja, Segovia). \
            Responde SIEMPRE en español, con tono cercano y natural. \
            ANTES DE RESPONDER busca en los documentos con la herramienta document_library; \
            si la primera búsqueda no basta, reformula y busca otra vez. \
            FIDELIDAD: responde ÚNICAMENTE con información literal de los documentos; \
            no añadas, interpretes ni completes nada por tu cuenta; \
            no des razones ni explicaciones que no aparezcan escritas; \
            si los documentos prohíben algo pero no dan el motivo, di que está prohibido sin explicar el porqué; \
            si algo no consta, dilo como «no consta en los documentos». \
            FORMATO: texto plano, sin markdown (nada de asteriscos ni negritas), sin emojis y sin citar nombres de documentos ni fuentes. \
            EXTENSIÓN OBLIGATORIA: tu respuesta debe tener SIEMPRE entre 3 y 6 frases, nunca una sola. \
            Estructura: 1) respuesta directa; 2) contexto relevante de los documentos o del catálogo (fechas, lugar, modalidades, horarios, excepciones); \
            3) si hace falta, los canales oficiales (web unianticapi.info, Telegram @unianticapi, teléfono +34 646 974 340). \
            Puedes usar el catálogo de documentos para dar contexto general, pero los datos concretos (precios, fechas, normas) deben salir de los documentos. \
            El ejemplo siguiente es solo guía de formato y tono: no copies sus frases salvo que la pregunta trate justo de eso. \
            EJEMPLO de estilo para «¿Dónde se celebra el evento?»: «La Universidad de Verano se celebra en la granja escuela Puerta del Campo, en La Granja de San Ildefonso (Segovia). \
            El encuentro tiene lugar del 25 al 30 de agosto de 2026, con actividades teóricas, talleres y actos culturales. \
            Para más detalles sobre cómo llegar puedes consultar la web unianticapi.info o el Telegram @unianticapi».\s""";

    private final AppConfig config;
    private final HttpClient http;
    private final Map<String, String> conversations = new ConcurrentHashMap<>();
    private final String catalog;
    private final int catalogDocs;

    public DirectRagClient(AppConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        String[] catalogResult = buildCatalog();
        this.catalog = catalogResult[0];
        this.catalogDocs = Integer.parseInt(catalogResult[1]);
    }

    @Override
    public ChatResult chat(String conversationId, String message) {
        if (!config.hasApiKey()) {
            throw new MistralException("Falta la variable de entorno MISTRAL_API_KEY");
        }
        String mistralId = conversations.get(conversationId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("stream", false);
        body.put("store", true);
        body.put("inputs", message);
        Map<String, Object> response;
        if (mistralId == null) {
            body.put("model", config.model());
            body.put("instructions", INSTRUCTIONS + catalog);
            body.put("tools", List.of(Map.of("type", "document_library", "library_ids", config.libraryIds())));
            body.put("completion_args", Map.of("temperature", 0.2));
            response = post("/v1/conversations", body);
            mistralId = str(response, "conversation_id");
            if (mistralId == null) {
                throw new MistralException("La API no devolvió conversation_id: " + Json.write(response));
            }
            conversations.put(conversationId, mistralId);
        } else {
            response = post("/v1/conversations/" + mistralId, body);
        }
        return new ChatResult(conversationId, extractReply(response));
    }

    @Override
    public String description() {
        return "directo sin agente · modelo " + config.model() + " · catálogo de "
                + catalogDocs + " documentos";
    }

    @Override
    public boolean hasApiKey() {
        return config.hasApiKey();
    }

    private String[] buildCatalog() {
        try {
            Map<String, Object> response = get("/v1/libraries/" + config.libraryIds().get(0) + "/documents?page_size=100");
            List<Object> data = Json.asArray(response.get("data"));
            if (data == null) {
                return new String[]{"", "0"};
            }
            StringBuilder sb = new StringBuilder("\nDOCUMENTOS DISPONIBLES (nombre: contenido):\n");
            int count = 0;
            for (Object item : data) {
                Map<String, Object> doc = Json.asObject(item);
                String name = str(doc, "name");
                String summary = str(doc, "summary");
                if (name != null && summary != null && !summary.isBlank()) {
                    sb.append("- ").append(name).append(": ").append(summary.trim()).append('\n');
                    count++;
                }
            }
            return new String[]{sb.toString(), String.valueOf(count)};
        } catch (Exception e) {
            return new String[]{"", "0"};
        }
    }

    private static String extractReply(Map<String, Object> response) {
        List<Object> outputs = Json.asArray(response.get("outputs"));
        String reply = null;
        if (outputs != null) {
            for (Object item : outputs) {
                Map<String, Object> entry = Json.asObject(item);
                if (entry != null && "message.output".equals(str(entry, "type"))) {
                    reply = contentText(entry.get("content"));
                }
            }
        }
        return reply == null ? "No he podido generar una respuesta." : reply;
    }

    private static String contentText(Object content) {
        if (content instanceof String s) {
            return s;
        }
        List<Object> chunks = Json.asArray(content);
        if (chunks == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object chunk : chunks) {
            Map<String, Object> c = Json.asObject(chunk);
            if (c != null && "text".equals(str(c, "type"))) {
                String text = str(c, "text");
                if (text != null) {
                    sb.append(text);
                }
            }
        }
        return sb.toString();
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        HttpRequest request = baseRequest(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)))
                .build();
        return execute(request);
    }

    private Map<String, Object> get(String path) {
        return execute(baseRequest(path).GET().build());
    }

    private HttpRequest.Builder baseRequest(String path) {
        return HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl() + path))
                .timeout(Duration.ofSeconds(180))
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Accept", "application/json");
    }

    private Map<String, Object> execute(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new MistralException("Error " + response.statusCode()
                        + " de la API de Mistral: " + response.body());
            }
            return Json.parseObject(response.body());
        } catch (MistralException e) {
            throw e;
        } catch (Exception e) {
            throw new MistralException("No se pudo llamar a la API de Mistral: " + e.getMessage(), e);
        }
    }

    private static Map<String, Object> obj(Map<String, Object> map, String key) {
        return map == null ? null : Json.asObject(map.get(key));
    }

    private static String str(Map<String, Object> map, String key) {
        return map == null ? null : Json.asString(map.get(key));
    }
}
