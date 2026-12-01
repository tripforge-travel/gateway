package travel.tripforge.gateway.security;

import java.util.Map;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import travel.tripforge.gateway.proxy.Service;

/**
 * auth's health, as seen from the gateway ({@code GET /actuator/health} on auth). Every public call except
 * login needs a token check, so the gateway is only ready to take traffic while auth is up.
 */
@Component
public class AuthHealthIndicator implements HealthIndicator {

    private final RestClient auth;

    public AuthHealthIndicator(Map<Service, RestClient> downstreamClients) {
        this.auth = downstreamClients.get(Service.AUTH);
    }

    @Override
    public Health health() {
        try {
            auth.get().uri("/actuator/health").retrieve().toBodilessEntity();
            return Health.up().build();
        } catch (RestClientException e) {
            return Health.down().withDetail("error", e.getMessage()).build();
        }
    }
}
