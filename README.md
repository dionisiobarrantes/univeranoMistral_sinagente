# univeranoMistral_sinagente

Chatbot web en Java 17 (WAR para Payara 6) con la interfaz personalizada de la
XVI Universidad de Verano Anticapitalista y dos formas de responder:

- **Modo directo (por defecto)**: la app consulta la library mIADocs con la API de
  Conversations y la herramienta `document_library`, sin el agente del SDK en medio.
  Una sola conversación por conversación de usuario (`store=true` guarda el historial
  en Mistral, así los seguimientos recuerdan el contexto). Al arrancar, la app descarga
  el catálogo de documentos (nombre + resumen) desde la API de Libraries y lo incluye
  en las instrucciones: eso hace que la búsqueda apunte al documento correcto.
- **Modo agente** (`MISTRAL_MODO=agente`): como el proyecto original, consulta al agente
  `univerano-agent` desplegado en Mistral Cloud por la API REST de sesiones.

El agente (Python, Agents SDK) se mantiene en el repositorio `univeranoMistral`,
carpeta `agent/`, y sigue disponible para probar desde Vibe.

Las consultas de precios y tarifas usan `MISTRAL_PRICE_MODEL` y mantienen un historial
separado para que los seguimientos conserven el contexto. Si faltan criterios, el chatbot
puede pedir una aclaración antes de dar precios, y responde con frases completas en un tono
cercano pero profesional. El resto de preguntas usa `MISTRAL_MODEL`.

## Latencia medida (preguntas reales sobre mIADocs)

Primera pregunta de la conversación / seguimiento, con las mismas dos preguntas
(mascotas y perros de asistencia) en todos los casos:

| Configuración | 1ª pregunta | Seguimiento | Calidad observada |
|---|---|---|---|
| Agente actual (large redacta + small consulta) | 32,9 s | 24,5 s | Falló en mascotas en esta pasada («no consta») |
| Directo small + catálogo | 8,0 s | 4,5 s | Correctas; respuestas algo telegráficas |
| Directo medium + catálogo | 23,4 s | 8,7 s | Correctas; cortas |
| Directo large + catálogo | 19,8 s | 15,2 s | Correctas y desarrolladas |

Sin catálogo, el modo directo respondía «no consta» incluso con medium: el catálogo es
lo que hace que la búsqueda encuentre la norma de mascotas. Las medidas tienen varianza;
la primera pregunta incluye la creación de la conversación.

## Requisitos

- JDK 17 o superior (el pom compila con `release 17`)
- Maven 3.9+
- Payara 6 (Jakarta EE 10) para el despliegue en servidor
- Una API key de Mistral de una cuenta con acceso a la library mIADocs

## Configuración (variables de entorno)

| Variable | Por defecto | Qué es |
|---|---|---|
| `MISTRAL_API_KEY` | (obligatoria) | API key de Mistral. En Payara se define antes de `start-domain`. |
| `MISTRAL_MODO` | `directo` | `directo` (RAG sin agente) o `agente` (sesiones del agente desplegado). |
| `MISTRAL_MODEL` | `mistral-small-latest` | Modelo del modo directo para el chat general. |
| `MISTRAL_PRICE_MODEL` | `mistral-large-latest` | Modelo para consultas de precios y tarifas, con historial propio. |
| `MISTRAL_LIBRARY_IDS` | id de mIADocs | IDs de las libraries, separados por coma. |
| `MISTRAL_AGENT_NAME` | `univerano-agent` | Solo modo agente. |
| `MISTRAL_BASE_URL` | `https://api.mistral.ai` | URL base de la API. |
| `PORT` | `8080` | Puerto del modo local. |

## Modo local

Run `Main` en IntelliJ y abre http://localhost:8080. Escucha solo en 127.0.0.1.
Cambia de modo con `MISTRAL_MODO` en la Run Configuration.

## Build y despliegue en Payara 6

```bash
mvn clean package        # genera target/univerano-sinagente.war

export MISTRAL_API_KEY="tu_api_key"
export MISTRAL_MODO="directo"
asadmin start-domain

asadmin deploy --contextroot univeranoMistral target/univerano-sinagente.war
# Redeploy: asadmin deploy --force=true --contextroot univeranoMistral target/univerano-sinagente.war
```

- Chat: `http://servidor:8080/univeranoMistral/`
- Salud: `http://servidor:8080/univeranoMistral/api/health` → debe decir
  `"apiKeyConfigured": true` y el `mode` muestra el backend, el modelo y el nº de
  documentos del catálogo.

Seguridad: la API key solo en el entorno del servidor, nunca dentro del WAR. En
producción, HTTPS y autenticación a nivel de Payara, y una API key con límite de
gasto propio para este chatbot (Admin › Billing › Limits).

## Estructura

| Archivo | Qué hace |
|---|---|
| `Main.java` | Solo modo local: arranca el servidor embebido con el backend elegido |
| `config/AppConfig.java` | Lee la configuración de `System.getenv` (modo, modelos, libraries) |
| `mistral/ChatBackend.java` | Interfaz común de los dos backends |
| `mistral/DirectRagClient.java` | Modo directo: Conversations API + catálogo de documentos |
| `mistral/MistralClient.java` | Modo agente: API REST de sesiones del agente |
| `web/MistralContextListener.java` | Modo WAR: crea el backend según `MISTRAL_MODO` |
| `web/ChatServlet.java` | Modo WAR: `POST /api/chat` |
| `web/HealthServlet.java` | Modo WAR: `GET /api/health` |
| `web/ChatServer.java` | Solo modo local: servidor HTTP embebido |
| `json/Json.java` | Parser/serializador JSON mínimo, solo JDK |
| `resources/index.html` | Interfaz personalizada; URLs relativas; guarda el `conversationId` |

## Verificación

- `mvn clean package` genera el WAR con la interfaz en la raíz y sin `Main`/`ChatServer`.
- `mvn clean test-compile` y `java -cp target/classes:target/test-classes com.example.chatbot.mistral.DirectRagClientTest`
  superan 17 comprobaciones del enrutado, los historiales y el aislamiento de los prompts de precios.
- La [evaluación de tarifas](docs/precios/README.md) documenta los datos normalizados,
  las pruebas reales con `small`/`large`, sus latencias y las omisiones que todavía quedan.
- Modo directo probado en local contra un mock de la API: catálogo descargado al
  arrancar, alta de conversación con `document_library`, seguimiento en la misma
  conversación y parseo de contenido en texto y en bloques.
- Modo agente probado igual tras el refactor: sesiones y memoria intactas.
- Contrato real de la API de Conversations y de Libraries validado con llamadas reales
  (las medidas de latencia de la tabla salen de ahí). El cliente Java no se pudo probar
  contra la API real desde el sandbox de desarrollo por el proxy de autenticación;
  su contrato se validó con mock.
