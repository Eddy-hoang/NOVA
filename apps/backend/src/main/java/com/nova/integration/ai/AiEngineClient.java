package com.nova.integration.ai;

import com.nova.common.ApiException;
import com.nova.common.RequestIdFilter;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Resilient HTTP client communicating exclusively with Python AI Engine /internal/v1/* routes. */
@Service
@EnableConfigurationProperties(AiEngineProperties.class)
public class AiEngineClient {

    private final AiEngineProperties props;
    private final InternalServiceJwtService jwtService;
    private final ObjectMapper objectMapper;
    private final RestClient sttClient;
    private final RestClient llmClient;
    private final RestClient ttsClient;

    public AiEngineClient(
            AiEngineProperties props,
            InternalServiceJwtService jwtService,
            ObjectMapper objectMapper) {
        this.props = props;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;

        String normalizedBase =
                props.getBaseUrl().endsWith("/")
                        ? props.getBaseUrl().substring(0, props.getBaseUrl().length() - 1)
                        : props.getBaseUrl();

        HttpClient httpClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()))
                        .build();

        this.sttClient =
                buildClient(httpClient, normalizedBase, props.getSttReadTimeoutMs());
        this.llmClient =
                buildClient(httpClient, normalizedBase, props.getLlmReadTimeoutMs());
        this.ttsClient =
                buildClient(httpClient, normalizedBase, props.getTtsReadTimeoutMs());
    }

    private static RestClient buildClient(HttpClient httpClient, String baseUrl, int readTimeoutMs) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    public AiEngineDtos.OrchestratorTurnResponse orchestrateTurn(
            AiEngineDtos.OrchestratorTurnRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/orchestrator/turn",
                request,
                AiEngineDtos.OrchestratorTurnResponse.class);
    }

    public AiEngineDtos.OrchestratorRespondResponse synthesizeToolResponse(
            AiEngineDtos.OrchestratorRespondRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/orchestrator/respond",
                request,
                AiEngineDtos.OrchestratorRespondResponse.class);
    }

    public AiEngineDtos.SttResponse transcribeSpeech(AiEngineDtos.SttRequest request) {
        return postInternal(
                sttClient,
                "/internal/v1/speech/stt",
                request,
                AiEngineDtos.SttResponse.class);
    }

    public AiEngineDtos.TtsResponse synthesizeSpeech(AiEngineDtos.TtsRequest request) {
        return postInternal(
                ttsClient,
                "/internal/v1/speech/tts",
                request,
                AiEngineDtos.TtsResponse.class);
    }

    // ==================== Phase 8: Knowledge / RAG ====================

    public AiEngineDtos.RagIndexResponse indexDocument(AiEngineDtos.RagIndexRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/rag/index",
                request,
                AiEngineDtos.RagIndexResponse.class);
    }

    public AiEngineDtos.RagDeleteResponse deleteDocument(UUID tenantId, UUID documentId) {
        return exchangeInternal(
                llmClient,
                HttpMethod.DELETE,
                "/internal/v1/rag/documents/{documentId}?tenantId={tenantId}",
                new Object[] {documentId, tenantId},
                null,
                AiEngineDtos.RagDeleteResponse.class);
    }

    public AiEngineDtos.RagQueryResponse queryKnowledge(AiEngineDtos.RagQueryRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/rag/query",
                request,
                AiEngineDtos.RagQueryResponse.class);
    }

    // ==================== Phase 8: Vision / OCR ====================

    public AiEngineDtos.VisionAnalyzeResponse analyzeImage(
            AiEngineDtos.VisionAnalyzeRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/vision/analyze",
                request,
                AiEngineDtos.VisionAnalyzeResponse.class);
    }

    public AiEngineDtos.FaceAnalyzeResponse analyzeFaces(
            AiEngineDtos.FaceAnalyzeRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/vision/face-analyze",
                request,
                AiEngineDtos.FaceAnalyzeResponse.class);
    }

    // ==================== Phase 8: Learning (Tutor / Quiz / Flashcards) ====================

    public AiEngineDtos.TutorResponse askTutor(AiEngineDtos.TutorRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/learning/tutor",
                request,
                AiEngineDtos.TutorResponse.class);
    }

    public AiEngineDtos.QuizGenerateResponse generateQuiz(
            AiEngineDtos.QuizGenerateRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/learning/quiz/generate",
                request,
                AiEngineDtos.QuizGenerateResponse.class);
    }

    public AiEngineDtos.FlashcardsGenerateResponse generateFlashcards(
            AiEngineDtos.FlashcardsGenerateRequest request) {
        return postInternal(
                llmClient,
                "/internal/v1/learning/flashcards/generate",
                request,
                AiEngineDtos.FlashcardsGenerateResponse.class);
    }

    private <T> T postInternal(
            RestClient client, String path, Object body, Class<T> responseType) {
        return exchangeInternal(client, HttpMethod.POST, path, new Object[0], body, responseType);
    }

    private <T> T exchangeInternal(
            RestClient client,
            HttpMethod method,
            String path,
            Object[] uriVariables,
            Object body,
            Class<T> responseType) {
        if (!props.isEnabled()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_ENGINE_DISABLED",
                    "AI Engine Disabled",
                    "service-unavailable",
                    "AI Engine integration is currently disabled.");
        }

        String token;
        try {
            token = jwtService.issueBackendToken();
        } catch (IllegalStateException ex) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_ENGINE_MISCONFIGURED",
                    "AI Engine Unavailable",
                    "service-unavailable",
                    ex.getMessage());
        }

        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }

        try {
            RestClient.RequestBodySpec spec =
                    client.method(method)
                            .uri(path, uriVariables)
                            .accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON)
                            .header("X-Internal-Auth", "Bearer " + token)
                            .header("X-Request-Id", requestId);
            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            T response = spec.retrieve().body(responseType);
            if (response == null) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "AI_ENGINE_EMPTY_RESPONSE",
                        "Invalid AI Engine Response",
                        "bad-gateway",
                        "AI Engine returned an empty response body.");
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw mapHttpError(ex);
        } catch (ResourceAccessException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof HttpTimeoutException
                    || (cause != null && cause.getClass().getSimpleName().contains("Timeout"))) {
                throw new ApiException(
                        HttpStatus.GATEWAY_TIMEOUT,
                        "AI_ENGINE_TIMEOUT",
                        "AI Engine Timeout",
                        "gateway-timeout",
                        "AI Engine did not respond within the configured timeout.");
            }
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_ENGINE_UNAVAILABLE",
                    "AI Engine Unavailable",
                    "service-unavailable",
                    "Could not reach AI Engine service.");
        }
    }

    private ApiException mapHttpError(RestClientResponseException ex) {
        int code = ex.getStatusCode().value();
        String detail = extractProblemDetail(ex.getResponseBodyAsString());
        if (code == 400 || code == 413 || code == 422) {
            return new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AI_INPUT",
                    "Invalid Request",
                    "validation-error",
                    detail != null ? detail : "AI Engine rejected the input payload.");
        }
        if (code == 429) {
            return new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "AI_PROVIDER_RATE_LIMITED",
                    "AI Provider Rate Limited",
                    "rate-limited",
                    detail != null ? detail : "Upstream AI provider rate limit exceeded.");
        }
        if (code == 504) {
            return new ApiException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "AI_ENGINE_TIMEOUT",
                    "AI Engine Timeout",
                    "gateway-timeout",
                    detail != null ? detail : "Upstream AI provider timed out.");
        }
        if (code == 401 || code == 403) {
            return new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_ENGINE_AUTH_FAILED",
                    "AI Engine Auth Failed",
                    "bad-gateway",
                    "Internal service authentication with AI Engine failed.");
        }
        if (code == 502) {
            return new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_PROVIDER_ERROR",
                    "Upstream AI Provider Error",
                    "bad-gateway",
                    detail != null ? detail : "Upstream AI provider returned an error.");
        }
        return new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AI_ENGINE_UNAVAILABLE",
                "AI Engine Unavailable",
                "service-unavailable",
                detail != null ? detail : "AI Engine returned HTTP " + code + ".");
    }

    private String extractProblemDetail(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(rawBody);
            if (node.hasNonNull("detail")) {
                return node.get("detail").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
