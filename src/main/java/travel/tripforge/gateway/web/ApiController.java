package travel.tripforge.gateway.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import travel.tripforge.gateway.proxy.Service;
import travel.tripforge.gateway.proxy.ServiceProxy;
import travel.tripforge.gateway.security.Caller;
import travel.tripforge.gateway.security.TokenFilter;

/**
 * The public TripForge API. Every route except login is reached only after {@link TokenFilter} has checked
 * the token with auth; the verified customer id is passed on as {@value #CUSTOMER_ID_HEADER} and, for
 * search and booking requests, also set as {@code customerId} in the JSON body (overriding any value the
 * client sent, so a customer can only act as themselves).
 */
@RestController
@RequestMapping("/api/v1")
public class ApiController {

    public static final String CUSTOMER_ID_HEADER = "X-Customer-Id";

    /** Request headers passed through from the client. */
    private static final List<String> FORWARDED_HEADERS = List.of(
            HttpHeaders.ACCEPT, HttpHeaders.ACCEPT_LANGUAGE, "Idempotency-Key");

    private final ServiceProxy proxy;
    private final ObjectMapper objectMapper;

    public ApiController(ServiceProxy proxy, ObjectMapper objectMapper) {
        this.proxy = proxy;
        this.objectMapper = objectMapper;
    }

    // --- sessions (auth) ---

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> login(@RequestBody byte[] body, HttpServletRequest request) {
        return proxy.forward(Service.AUTH, HttpMethod.POST, "/login", Map.of(), body, headers(request, null, true));
    }

    @PostMapping("/logout")
    public ResponseEntity<byte[]> logout(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            HttpServletRequest request) {
        HttpHeaders headers = headers(request, caller, false);
        headers.set(HttpHeaders.AUTHORIZATION, request.getHeader(HttpHeaders.AUTHORIZATION));
        return proxy.forward(Service.AUTH, HttpMethod.POST, "/logout", Map.of(), null, headers);
    }

    // --- search ---

    @PostMapping(path = "/search", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> search(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            @RequestBody ObjectNode body, HttpServletRequest request) {
        return proxy.forward(Service.SEARCH, HttpMethod.POST, "/search", Map.of(),
                withCustomer(body, caller), headers(request, caller, true));
    }

    // --- bookings ---

    @PostMapping(path = "/bookings", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> createBooking(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            @RequestBody ObjectNode body, HttpServletRequest request) {
        return proxy.forward(Service.BOOKING, HttpMethod.POST, "/bookings", Map.of(),
                withCustomer(body, caller), headers(request, caller, true));
    }

    @GetMapping("/bookings/{id}")
    public ResponseEntity<byte[]> getBooking(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            @PathVariable String id, HttpServletRequest request) {
        return proxy.forward(Service.BOOKING, HttpMethod.GET, "/bookings/{id}", Map.of("id", id), null,
                headers(request, caller, false));
    }

    // --- the signed-in customer ---

    @GetMapping("/me")
    public ResponseEntity<byte[]> me(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            HttpServletRequest request) {
        return proxy.forward(Service.CUSTOMER, HttpMethod.GET, "/customers/{id}",
                Map.of("id", caller.customerId()), null, headers(request, caller, false));
    }

    @PutMapping(path = "/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> updateMe(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            @RequestBody byte[] body, HttpServletRequest request) {
        return proxy.forward(Service.CUSTOMER, HttpMethod.PUT, "/customers/{id}",
                Map.of("id", caller.customerId()), body, headers(request, caller, true));
    }

    @GetMapping("/me/trips")
    public ResponseEntity<byte[]> myTrips(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            HttpServletRequest request) {
        return proxy.forward(Service.ITINERARY, HttpMethod.GET, "/trips?customerId={id}",
                Map.of("id", caller.customerId()), null, headers(request, caller, false));
    }

    @GetMapping("/me/loyalty")
    public ResponseEntity<byte[]> myLoyalty(@RequestAttribute(TokenFilter.CALLER_ATTRIBUTE) Caller caller,
            HttpServletRequest request) {
        return proxy.forward(Service.LOYALTY, HttpMethod.GET, "/accounts/{id}",
                Map.of("id", caller.customerId()), null, headers(request, caller, false));
    }

    private byte[] withCustomer(ObjectNode body, Caller caller) {
        body.put("customerId", caller.customerId());
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise request body", e);
        }
    }

    private static HttpHeaders headers(HttpServletRequest request, @Nullable Caller caller, boolean jsonBody) {
        HttpHeaders headers = new HttpHeaders();
        for (String name : FORWARDED_HEADERS) {
            String value = request.getHeader(name);
            if (value != null) {
                headers.set(name, value);
            }
        }
        if (!headers.containsKey(HttpHeaders.ACCEPT)) {
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        }
        if (jsonBody) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (caller != null) {
            headers.set(CUSTOMER_ID_HEADER, caller.customerId());
        }
        return headers;
    }
}
