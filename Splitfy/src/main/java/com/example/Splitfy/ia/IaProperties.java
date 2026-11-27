package com.example.Splitfy.ia;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "splitfy.ia")
public class IaProperties {
    private boolean enabled;
    private String apiKey = "";
    private String modelo = "gpt-4o-mini";
    private Duration timeout = Duration.ofSeconds(15);
    private int limiteUser = 20;
    private int limiteAdmin = 100;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getModelo() { return modelo; }
    public void setModelo(String modelo) { this.modelo = modelo; }
    public Duration getTimeout() { return timeout; }
    public void setTimeout(Duration timeout) { this.timeout = timeout; }
    public int getLimiteUser() { return limiteUser; }
    public void setLimiteUser(int limiteUser) { this.limiteUser = limiteUser; }
    public int getLimiteAdmin() { return limiteAdmin; }
    public void setLimiteAdmin(int limiteAdmin) { this.limiteAdmin = limiteAdmin; }

    public boolean disponivel() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }
}
