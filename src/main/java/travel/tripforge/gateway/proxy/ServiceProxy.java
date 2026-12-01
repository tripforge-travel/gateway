package travel.tripforge.gateway.proxy;

import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;

/**
 * Forwards a request to a downstream service and hands its answer back unchanged: status, body and the
 * response headers a client needs. Downstream 4xx/5xx answers are passed through, not turned into errors;
 * connection failures and timeouts surface as {@link org.springframework.web.client.ResourceAccessException}.
 */
@Component
public class ServiceProxy {

    /** Response headers copied back to the caller; hop-by-hop and framing headers are left to Tomcat. */
    private static final Set<String> RESPONSE_HEADERS = Set.of(
            HttpHeaders.CONTENT_TYPE, HttpHeaders.LOCATION, HttpHeaders.CACHE_CONTROL, HttpHeaders.ETAG,
            HttpHeaders.RETRY_AFTER);

    private final Map<Service, RestClient> clients;

    public ServiceProxy(Map<Service, RestClient> downstreamClients) {
        this.clients = downstreamClients;
    }

    public ResponseEntity<byte[]> forward(Service service, HttpMethod method, String uriTemplate,
            Map<String, ?> uriVariables, @Nullable byte[] body, HttpHeaders headers) {
        RestClient client = clients.get(service);
        if (client == null) {
            throw new IllegalStateException("No client configured for " + service);
        }
        RestClient.RequestBodySpec request = client.method(method)
                .uri(uriTemplate, uriVariables)
                .headers(h -> h.addAll(headers));
        if (body != null) {
            request.body(body);
        }
        return request.exchange((req, res) -> {
            HttpHeaders out = new HttpHeaders();
            res.getHeaders().forEach((name, values) -> {
                if (RESPONSE_HEADERS.stream().anyMatch(name::equalsIgnoreCase)) {
                    out.put(name, values);
                }
            });
            byte[] responseBody = StreamUtils.copyToByteArray(res.getBody());
            return ResponseEntity.status(res.getStatusCode()).headers(out).body(responseBody);
        });
    }
}
