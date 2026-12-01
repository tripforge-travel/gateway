package travel.tripforge.gateway.config;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import travel.tripforge.gateway.proxy.Service;

/**
 * One {@link RestClient} per downstream service, built from Spring Boot's auto-configured builder so that
 * every call is observed (http.client.requests metrics, trace propagation).
 */
@Configuration(proxyBeanMethods = false)
public class HttpClientConfig {

    @Bean
    HttpClient downstreamHttpClient(GatewayProperties properties) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.client().connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Bean
    Map<Service, RestClient> downstreamClients(RestClient.Builder builder, HttpClient downstreamHttpClient,
            GatewayProperties properties) {
        GatewayProperties.Services urls = properties.services();
        GatewayProperties.Client client = properties.client();
        Map<Service, RestClient> clients = new EnumMap<>(Service.class);
        clients.put(Service.AUTH, build(builder, downstreamHttpClient, urls.auth(), client.authReadTimeout()));
        clients.put(Service.SEARCH, build(builder, downstreamHttpClient, urls.search(), client.readTimeout()));
        clients.put(Service.BOOKING, build(builder, downstreamHttpClient, urls.booking(), client.readTimeout()));
        clients.put(Service.CUSTOMER, build(builder, downstreamHttpClient, urls.customer(), client.readTimeout()));
        clients.put(Service.ITINERARY, build(builder, downstreamHttpClient, urls.itinerary(), client.readTimeout()));
        clients.put(Service.LOYALTY, build(builder, downstreamHttpClient, urls.loyalty(), client.readTimeout()));
        return clients;
    }

    private static RestClient build(RestClient.Builder builder, HttpClient httpClient, String baseUrl,
            Duration readTimeout) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return builder.clone().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
