package travel.tripforge.gateway.proxy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ServiceProxyTest {

    MockRestServiceServer server;
    ServiceProxy proxy;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://itinerary:8080");
        server = MockRestServiceServer.bindTo(builder).build();
        proxy = new ServiceProxy(Map.of(Service.ITINERARY, builder.build()));
    }

    @Test
    void forwardsMethodPathQueryHeadersAndBody() {
        server.expect(requestTo("http://itinerary:8080/trips?customerId=c%201"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Customer-Id", "c 1"))
                .andExpect(content().string("{\"a\":1}"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Customer-Id", "c 1");
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<byte[]> response = proxy.forward(Service.ITINERARY, HttpMethod.POST,
                "/trips?customerId={id}", Map.of("id", "c 1"), "{\"a\":1}".getBytes(StandardCharsets.UTF_8),
                headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("[]");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        server.verify();
    }

    @Test
    void passesErrorStatusAndBodyThrough() {
        server.expect(requestTo("http://itinerary:8080/trips/t-1"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"detail\":\"no\"}"));

        ResponseEntity<byte[]> response = proxy.forward(Service.ITINERARY, HttpMethod.GET, "/trips/{id}",
                Map.of("id", "t-1"), null, new HttpHeaders());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).contains("no");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
