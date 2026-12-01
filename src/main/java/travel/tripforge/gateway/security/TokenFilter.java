package travel.tripforge.gateway.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Checks the bearer token of every public API call with auth before the call is routed. Only
 * {@code POST /api/v1/login} is open. The verified caller is stored as the request attribute
 * {@link #CALLER_ATTRIBUTE}.
 */
@Component
public class TokenFilter extends OncePerRequestFilter {

    public static final String CALLER_ATTRIBUTE = "tripforge.gateway.caller";

    private static final Logger log = LoggerFactory.getLogger(TokenFilter.class);
    private static final String API_PREFIX = "/api/v1/";
    private static final String LOGIN_PATH = "/api/v1/login";
    private static final String BEARER = "Bearer ";

    private final AuthClient authClient;
    private final ObjectMapper objectMapper;

    public TokenFilter(AuthClient authClient, ObjectMapper objectMapper) {
        this.authClient = authClient;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.startsWith(API_PREFIX) || path.equals(LOGIN_PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = bearerToken(request);
        if (token == null) {
            reject(response, HttpStatus.UNAUTHORIZED, "A bearer token is required");
            return;
        }
        Optional<Caller> caller;
        try {
            caller = authClient.verify(token);
        } catch (AuthUnavailableException e) {
            log.warn("Token check failed, auth unavailable: {}", e.getMessage());
            reject(response, HttpStatus.SERVICE_UNAVAILABLE, "The token could not be checked, try again");
            return;
        }
        if (caller.isEmpty()) {
            reject(response, HttpStatus.UNAUTHORIZED, "The token is not valid");
            return;
        }
        request.setAttribute(CALLER_ATTRIBUTE, caller.get());
        chain.doFilter(request, response);
    }

    static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return null;
        }
        String token = header.substring(BEARER.length()).trim();
        return token.isEmpty() ? null : token;
    }

    private void reject(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        response.setStatus(status.value());
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
