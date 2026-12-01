package travel.tripforge.gateway.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;
import travel.tripforge.gateway.proxy.Service;
import travel.tripforge.gateway.proxy.ServiceProxy;
import travel.tripforge.gateway.security.AuthClient;
import travel.tripforge.gateway.security.AuthUnavailableException;
import travel.tripforge.gateway.security.Caller;

@WebMvcTest(ApiController.class)
class ApiControllerTest {

    private static final String TOKEN = "Bearer good-token";
    private static final Caller CALLER = new Caller("cust-000042", "s-1");

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @MockBean
    ServiceProxy proxy;

    @MockBean
    AuthClient authClient;

    @BeforeEach
    void validToken() {
        given(authClient.verify("good-token")).willReturn(Optional.of(CALLER));
        given(authClient.verify("bad-token")).willReturn(Optional.empty());
        given(proxy.forward(any(), any(), anyString(), anyMap(), any(), any()))
                .willReturn(ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"ok\":true}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void missingTokenIsRejectedWithoutCallingAuth() throws Exception {
        mvc.perform(get("/api/v1/me/trips"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoInteractions(authClient, proxy);
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer bad-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(proxy);
    }

    @Test
    void authDownGives503() throws Exception {
        given(authClient.verify("good-token")).willThrow(new AuthUnavailableException("down"));
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isServiceUnavailable());
        verifyNoInteractions(proxy);
    }

    @Test
    void loginIsOpenAndForwardedToAuth() throws Exception {
        mvc.perform(post("/api/v1/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.test\",\"password\":\"x\"}"))
                .andExpect(status().isOk());
        verify(proxy).forward(eq(Service.AUTH), eq(HttpMethod.POST), eq("/login"), eq(Map.of()), any(), any());
        verifyNoInteractions(authClient);
    }

    @Test
    void logoutForwardsTheToken() throws Exception {
        mvc.perform(post("/api/v1/logout").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isOk());
        ArgumentCaptor<HttpHeaders> headers = ArgumentCaptor.forClass(HttpHeaders.class);
        verify(proxy).forward(eq(Service.AUTH), eq(HttpMethod.POST), eq("/logout"), eq(Map.of()), isNull(),
                headers.capture());
        assertThat(headers.getValue().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo(TOKEN);
    }

    @Test
    void searchIsRoutedWithTheVerifiedCustomer() throws Exception {
        mvc.perform(post("/api/v1/search").header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"LHR\",\"to\":\"JFK\",\"customerId\":\"someone-else\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<HttpHeaders> headers = ArgumentCaptor.forClass(HttpHeaders.class);
        verify(proxy).forward(eq(Service.SEARCH), eq(HttpMethod.POST), eq("/search"), eq(Map.of()),
                body.capture(), headers.capture());
        JsonNode sent = objectMapper.readTree(body.getValue());
        assertThat(sent.get("customerId").asText()).isEqualTo("cust-000042");
        assertThat(sent.get("from").asText()).isEqualTo("LHR");
        assertThat(headers.getValue().getFirst(ApiController.CUSTOMER_ID_HEADER)).isEqualTo("cust-000042");
        assertThat(headers.getValue().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
    }

    @Test
    void searchBodyMustBeAJsonObject() throws Exception {
        mvc.perform(post("/api/v1/search").header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("[1,2]"))
                .andExpect(status().isBadRequest());
        verify(proxy, never()).forward(any(), any(), anyString(), anyMap(), any(), any());
    }

    @Test
    void createBookingIsRoutedToBooking() throws Exception {
        mvc.perform(post("/api/v1/bookings").header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isOk());
        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<HttpHeaders> headers = ArgumentCaptor.forClass(HttpHeaders.class);
        verify(proxy).forward(eq(Service.BOOKING), eq(HttpMethod.POST), eq("/bookings"), eq(Map.of()),
                body.capture(), headers.capture());
        assertThat(objectMapper.readTree(body.getValue()).get("customerId").asText()).isEqualTo("cust-000042");
        assertThat(headers.getValue().getFirst("Idempotency-Key")).isEqualTo("k-1");
    }

    @Test
    void getBookingIsRoutedById() throws Exception {
        mvc.perform(get("/api/v1/bookings/b-9").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isOk());
        verify(proxy).forward(eq(Service.BOOKING), eq(HttpMethod.GET), eq("/bookings/{id}"),
                eq(Map.of("id", "b-9")), isNull(), any());
    }

    @Test
    void meRoutesUseTheVerifiedCustomerId() throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, TOKEN)).andExpect(status().isOk());
        mvc.perform(put("/api/v1/me").header(HttpHeaders.AUTHORIZATION, TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"A\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/trips").header(HttpHeaders.AUTHORIZATION, TOKEN)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/loyalty").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isOk());

        Map<String, String> id = Map.of("id", "cust-000042");
        verify(proxy).forward(eq(Service.CUSTOMER), eq(HttpMethod.GET), eq("/customers/{id}"), eq(id), isNull(),
                any());
        verify(proxy).forward(eq(Service.CUSTOMER), eq(HttpMethod.PUT), eq("/customers/{id}"), eq(id), any(),
                any());
        verify(proxy).forward(eq(Service.ITINERARY), eq(HttpMethod.GET), eq("/trips?customerId={id}"), eq(id),
                isNull(), any());
        verify(proxy).forward(eq(Service.LOYALTY), eq(HttpMethod.GET), eq("/accounts/{id}"), eq(id), isNull(),
                any());
    }

    @Test
    void downstreamStatusIsPassedThrough() throws Exception {
        given(proxy.forward(eq(Service.BOOKING), any(), anyString(), anyMap(), any(), any()))
                .willReturn(ResponseEntity.status(HttpStatus.NOT_FOUND).build());
        mvc.perform(get("/api/v1/bookings/nope").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void downstreamTimeoutGives504() throws Exception {
        given(proxy.forward(eq(Service.SEARCH), any(), anyString(), anyMap(), any(), any()))
                .willThrow(new ResourceAccessException("slow", new SocketTimeoutException("read timed out")));
        mvc.perform(post("/api/v1/search").header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void downstreamUnreachableGives502() throws Exception {
        given(proxy.forward(eq(Service.ITINERARY), any(), anyString(), anyMap(), any(), any()))
                .willThrow(new ResourceAccessException("connection refused"));
        mvc.perform(get("/api/v1/me/trips").header(HttpHeaders.AUTHORIZATION, TOKEN))
                .andExpect(status().isBadGateway());
    }
}
