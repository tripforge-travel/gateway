package travel.tripforge.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import travel.tripforge.gateway.proxy.Service;

class AuthClientTest {

    MockRestServiceServer server;
    AuthClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://auth");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AuthClient(Map.of(Service.AUTH, builder.build()));
    }

    @Test
    void activeTokenGivesTheCaller() {
        server.expect(requestTo("http://auth/tokens/verify")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"token\":\"t\"}"))
                .andRespond(withSuccess("{\"active\":true,\"customerId\":\"c-1\",\"sessionId\":\"s-1\"}",
                        MediaType.APPLICATION_JSON));
        assertThat(client.verify("t")).contains(new Caller("c-1", "s-1"));
        server.verify();
    }

    @Test
    void inactiveTokenGivesNothing() {
        server.expect(requestTo("http://auth/tokens/verify"))
                .andRespond(withSuccess("{\"active\":false}", MediaType.APPLICATION_JSON));
        assertThat(client.verify("t")).isEmpty();
    }

    @Test
    void clientErrorFromAuthMeansInvalidToken() {
        server.expect(requestTo("http://auth/tokens/verify")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThat(client.verify("t")).isEmpty();
    }

    @Test
    void serverErrorFromAuthMeansUnavailable() {
        server.expect(requestTo("http://auth/tokens/verify")).andRespond(withServerError());
        assertThatThrownBy(() -> client.verify("t")).isInstanceOf(AuthUnavailableException.class);
    }
}
