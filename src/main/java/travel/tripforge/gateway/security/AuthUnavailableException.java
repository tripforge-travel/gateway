package travel.tripforge.gateway.security;

/** The auth service could not be asked whether a token is valid. */
public class AuthUnavailableException extends RuntimeException {

    public AuthUnavailableException(String message) {
        super(message);
    }

    public AuthUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
