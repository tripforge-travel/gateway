package travel.tripforge.gateway.security;

import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import travel.tripforge.gateway.proxy.Service;

/** Checks a caller's token with the auth service ({@code POST /tokens/verify}). */
@Component
public class AuthClient {

    private final RestClient auth;

    public AuthClient(Map<Service, RestClient> downstreamClients) {
        this.auth = downstreamClients.get(Service.AUTH);
    }

    /**
     * @return the authenticated customer, or empty when auth says the token is not valid
     * @throws AuthUnavailableException when auth cannot answer (down, timing out, 5xx)
     */
    public Optional<Caller> verify(String token) {
        VerifyResponse response;
        try {
            response = auth.post()
                    .uri("/tokens/verify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("token", token))
                    .exchange((req, res) -> {
                        HttpStatusCode status = res.getStatusCode();
                        if (status.is2xxSuccessful()) {
                            return res.bodyTo(VerifyResponse.class);
                        }
                        if (status.is4xxClientError()) {
                            return VerifyResponse.INACTIVE;
                        }
                        throw new AuthUnavailableException("auth answered " + status.value());
                    });
        } catch (ResourceAccessException e) {
            throw new AuthUnavailableException("auth is not reachable: " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new AuthUnavailableException("auth gave an unreadable answer: " + e.getMessage(), e);
        }
        if (response == null || !response.active() || response.customerId() == null) {
            return Optional.empty();
        }
        return Optional.of(new Caller(response.customerId(), response.sessionId()));
    }

    record VerifyResponse(boolean active, String customerId, String sessionId) {
        static final VerifyResponse INACTIVE = new VerifyResponse(false, null, null);
    }
}
