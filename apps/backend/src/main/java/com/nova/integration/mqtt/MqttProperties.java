package com.nova.integration.mqtt;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "nova.mqtt")
public class MqttProperties {

    private boolean enabled = true;
    private String brokerUri = "tcp://localhost:1883";
    private String username = "nova_backend_svc";
    private String password = "";
    private String clientId = "nova-backend-mqtt";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getBrokerUri() { return brokerUri; }
    public void setBrokerUri(String brokerUri) { this.brokerUri = brokerUri; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
}
