package travel.tripforge.gateway.proxy;

/** The downstream services the gateway talks to. */
public enum Service {
    AUTH, SEARCH, BOOKING, CUSTOMER, ITINERARY, LOYALTY;

    public String id() {
        return name().toLowerCase();
    }
}
