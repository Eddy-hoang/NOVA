package com.nova.integration.ai;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configuration properties for internal HTTP integration with the Python AI Engine. */
@Validated
@ConfigurationProperties(prefix = "nova.ai")
public class AiEngineProperties {

    private boolean enabled = true;

    @NotBlank
    private String baseUrl = "http://localhost:8000";

    private String internalJwtSecret = "";

    @NotBlank
    private String issuer = "nova-aiot-backend";

    @NotBlank
    private String audience = "nova-ai-engine";

    @Min(100)
    private int connectTimeoutMs = 2000;

    @Min(500)
    private int readTimeoutMs = 25000;

    @Min(500)
    private int sttReadTimeoutMs = 40000;

    @Min(500)
    private int llmReadTimeoutMs = 40000;

    @Min(500)
    private int ttsReadTimeoutMs = 35000;

    @Min(1)
    private int maxHistoryMessages = 12;

    @Min(1)
    private int maxToolCallsPerTurn = 3;

    @Min(100)
    private int ackWaitMs = 2500;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getInternalJwtSecret() { return internalJwtSecret; }
    public void setInternalJwtSecret(String internalJwtSecret) { this.internalJwtSecret = internalJwtSecret; }
    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
    public String getAudience() { return audience; }
    public void setAudience(String audience) { this.audience = audience; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    public int getSttReadTimeoutMs() { return sttReadTimeoutMs; }
    public void setSttReadTimeoutMs(int sttReadTimeoutMs) { this.sttReadTimeoutMs = sttReadTimeoutMs; }
    public int getLlmReadTimeoutMs() { return llmReadTimeoutMs; }
    public void setLlmReadTimeoutMs(int llmReadTimeoutMs) { this.llmReadTimeoutMs = llmReadTimeoutMs; }
    public int getTtsReadTimeoutMs() { return ttsReadTimeoutMs; }
    public void setTtsReadTimeoutMs(int ttsReadTimeoutMs) { this.ttsReadTimeoutMs = ttsReadTimeoutMs; }
    public int getMaxHistoryMessages() { return maxHistoryMessages; }
    public void setMaxHistoryMessages(int maxHistoryMessages) { this.maxHistoryMessages = maxHistoryMessages; }
    public int getMaxToolCallsPerTurn() { return maxToolCallsPerTurn; }
    public void setMaxToolCallsPerTurn(int maxToolCallsPerTurn) { this.maxToolCallsPerTurn = maxToolCallsPerTurn; }
    public int getAckWaitMs() { return ackWaitMs; }
    public void setAckWaitMs(int ackWaitMs) { this.ackWaitMs = ackWaitMs; }
}
