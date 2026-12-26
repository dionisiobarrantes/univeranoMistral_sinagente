# univeranoMistral_sinagente

Chatbot web en Java 17 (WAR para Payara 6) con la interfaz personalizada de la
XVI Universidad de Verano Anticapitalista.

Versión base: la app consulta al agente `univerano-agent` desplegado en Mistral
Cloud mediante la API REST de sesiones (`/v2/agents/sessions`), con memoria por
conversación (`conversationId` → sesión durable). El agente (Python, Agents SDK) se
mantiene en el repositorio `univeranoMistral`, carpeta `agent/`.

El modo directo (consulta RAG a la library mIADocs sin agente, para reducir
latencia) se añade en la rama `vibe/mododirecto-921f84` con su PR.

## Requisitos

- JDK 17 o superior (el pom compila con `release 17`; vale cualquier JDK posterior)
- Maven 3.9+
- Payara 6 (Jakarta EE 10) para el despliegue en servidor
- Una API key de Mistral con acceso a los recursos necesarios

## Configuración (variables de entorno)

| Variable | Por defecto | Qué es |
|---|---|---|
| `MISTRAL_API_KEY` | (obligatoria) | API key de Mistral. En Payara se define antes de `start-domain`. |
| `MISTRAL_AGENT_NAME` | `univerano-agent` | Nombre del agente desplegado en Mistral Cloud. |
| `MISTRAL_BASE_URL` | `https://api.mistral.ai` | URL base de la API. |
| `PORT` | `8080` | Puerto del modo local. |

## Modo local

Run `Main` en IntelliJ (o `java -cp target/classes com.example.chatbot.Main`) y abre
http://localhost:8080. Escucha solo en 127.0.0.1.

## Build y despliegue en Payara 6

```bash
mvn clean package        # genera target/univerano.war

# Variables ANTES de arrancar el dominio (si cambian, reinicia):
export MISTRAL_API_KEY="tu_api_key"
export MISTRAL_AGENT_NAME="univerano-agent"
asadmin start-domain

asadmin deploy --contextroot univeranoMistral target/univerano.war
# Redeploy: asadmin deploy --force=true --contextroot univeranoMistral target/univerano.war
```

- Chat: `http://servidor:8080/univeranoMistral/`
- Salud: `http://servidor:8080/univeranoMistral/api/health` (debe decir `"apiKeyConfigured": true`)

Seguridad: la API key solo en el entorno del servidor, nunca dentro del WAR. En
producción, HTTPS y autenticación a nivel de Payara.

## Estructura

| Archivo | Qué hace |
|---|---|
| `Main.java` | Solo modo local: arranca el servidor embebido |
| `config/AppConfig.java` | Lee la configuración de `System.getenv` |
| `mistral/MistralClient.java` | Cliente de la API REST de sesiones del agente |
| `web/MistralContextListener.java` | Modo WAR: crea el cliente al arrancar la app |
| `web/ChatServlet.java` | Modo WAR: `POST /api/chat` |
| `web/HealthServlet.java` | Modo WAR: `GET /api/health` |
| `web/ChatServer.java` | Solo modo local: servidor HTTP embebido |
| `json/Json.java` | Parser/serializador JSON mínimo, solo JDK |
| `resources/index.html` | Interfaz personalizada (título, subtítulo e icono del bot); URLs relativas |
