package travel.tripforge.gateway.security;

/** The customer behind a verified token. */
public record Caller(String customerId, String sessionId) {
}
