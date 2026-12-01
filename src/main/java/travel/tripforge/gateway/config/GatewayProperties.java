package travel.tripforge.gateway.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Gateway configuration: the base URL of every downstream service and the HTTP client timeouts.
 */
@Validated
@ConfigurationProperties("gateway")
public record GatewayProperties(@Valid @NotNull Services services, @Valid @NotNull @DefaultValue Client client) {

    /** Base URLs of the services the gateway calls (from the {@code <NAME>_URL} env vars). */
    public record Services(
            @NotBlank String auth,
            @NotBlank String search,
            @NotBlank String booking,
            @NotBlank String customer,
            @NotBlank String itinerary,
            @NotBlank String loyalty) {
    }

    /** Timeouts for calls to downstream services. */
    public record Client(
            @DefaultValue("2s") Duration connectTimeout,
            @DefaultValue("10s") Duration readTimeout,
            @DefaultValue("2s") Duration authReadTimeout) {
    }
}
