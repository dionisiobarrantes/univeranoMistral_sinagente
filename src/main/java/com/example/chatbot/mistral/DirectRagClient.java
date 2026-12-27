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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Modo directo: consulta RAG a la library con la API de Conversations, sin el agente
 * del SDK en medio. Una conversación por usuario y modelo (store=true guarda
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
            EXTENSIÓN: responde solo a lo preguntado, con la extensión mínima suficiente; no rellenes para alcanzar un número de frases. \
            COLETILLAS: no añadas presentación del evento, fechas o lugar de celebración, ni web, Telegram o teléfono, salvo que la pregunta trate de eso o sean imprescindibles para responder. \
            En preguntas de precios, limita la respuesta a modalidades, tarifas, precios y vigencia; no añadas contexto general ni contactos. \
            El catálogo solo sirve para localizar los documentos; los datos concretos (precios, fechas, normas) deben salir de los documentos.
            """;

    private static final String PRICE_INSTRUCTIONS = """
            PRECIOS: cada fila del CSV es una combinación indivisible; nunca combines grupo_edad, estancia, alojamiento, tarifa, vigencia o precio de filas distintas. \
            PROACTIVIDAD: si la pregunta no concreta grupo_edad, estancia, alojamiento o vigencia, no des tarifas todavía. Formula como máximo dos preguntas breves y naturales para aclarar esos datos; no elijas valores por tu cuenta. \
            TONO: cercano y natural, pero profesional; empieza con una frase breve que reformule los criterios. Escribe los importes en oraciones con verbo, como «la tarifa normal es de…» o «cuesta…», no en listas de etiqueta e importe. No repitas grupo_edad, vigencia o nombres de campos si ya constan en la introducción, ni añadas un cierre que repita los criterios. Puedes ofrecer comparar otra modalidad solo si resulta útil; no uses emojis, exclamaciones ni trato familiar, ni añadas contactos o contexto no solicitado. \
            Si solo falta la tarifa y el resto ya está claro, muestra las tres tarifas de esa única combinación. \
            Cuando la consulta ya sea concreta, responde únicamente con las filas que cumplan TODOS los filtros; no añadas otros grupos, estancias, alojamientos o vigencias. Conserva grupo_edad y vigencia junto a cada precio y comprueba cada importe contra una sola fila. \
            """;

    private static final List<String> PRICE_TERMS = List.of(
            "precio", "tarifa", "cuesta", "cuestan", "coste", "costo", "euro", "pagar", "paga",
            "descuento", "gratis", "gratuit");
    private static final List<String> PRICE_FILTERS = List.of(
            "fin de semana", "litera", "tienda", "campaña", "niñ", "adult", "estudiante", "parado",
            "apoyo", "julio", "antes", "después", "despues", "día suelto", "dia suelto",
            "dias sueltos", "días sueltos", "completa", "pernocta", "años", "0-5", "5-12",
            "tarifa normal", " la normal");

    private final AppConfig config;
    private final HttpClient http;
    private final Map<String, String> conversations = new ConcurrentHashMap<>();
    private final Map<String, String> priceConversations = new ConcurrentHashMap<>();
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
        boolean priceQuery = isPriceQuery(message, priceConversations.containsKey(conversationId));
        Map<String, String> activeConversations = priceQuery ? priceConversations : conversations;
        String mistralId = activeConversations.get(conversationId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("stream", false);
        body.put("store", true);
        body.put("inputs", message);
        Map<String, Object> response;
        if (mistralId == null) {
            body.put("model", priceQuery ? config.priceModel() : config.model());
            body.put("instructions", INSTRUCTIONS + (priceQuery ? PRICE_INSTRUCTIONS : "") + catalog);
            body.put("tools", List.of(Map.of("type", "document_library", "library_ids", config.libraryIds())));
            body.put("completion_args", Map.of("temperature", 0.2));
            response = post("/v1/conversations", body);
            mistralId = str(response, "conversation_id");
            if (mistralId == null) {
                throw new MistralException("La API no devolvió conversation_id: " + Json.write(response));
            }
            activeConversations.put(conversationId, mistralId);
        } else {
            response = post("/v1/conversations/" + mistralId, body);
        }
        return new ChatResult(conversationId, extractReply(response));
    }

    @Override
    public String description() {
        return "directo sin agente · modelo " + config.model() + " · precios " + config.priceModel()
                + " · catálogo de " + catalogDocs + " documentos";
    }

    @Override
    public boolean hasApiKey() {
        return config.hasApiKey();
    }

    static boolean isPriceQuery(String message, boolean hasPriceConversation) {
        String text = message.toLowerCase(Locale.ROOT);
        boolean priceTerm = containsAny(text, PRICE_TERMS);
        boolean priceFilter = containsAny(text, PRICE_FILTERS);
        if (hasPriceConversation && (priceTerm || priceFilter)) {
            return true;
        }
        return priceTerm && (priceFilter || text.contains("precios") || text.contains("tarifas"));
    }

    private static boolean containsAny(String text, List<String> terms) {
        return terms.stream().anyMatch(text::contains);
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
