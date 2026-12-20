package com.sharebite.util;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sharebite.model.GeoLocation;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves human-readable place names (e.g. "Indiranagar, Bengaluru") into GPS coordinates
 * using OpenStreetMap Nominatim (free, no API key) with cache and offline city fallback.
 */
public final class GeocodingUtil {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private static final Gson GSON = new Gson();
    private static final Map<String, GeoLocation> CACHE = new ConcurrentHashMap<>();

    private static final Map<String, GeoLocation> OFFLINE_FALLBACK = Map.ofEntries(
            Map.entry("indiranagar", new GeoLocation(12.9784, 77.6408)),
            Map.entry("mg road", new GeoLocation(12.9756, 77.6066)),
            Map.entry("koramangala", new GeoLocation(12.9352, 77.6245)),
            Map.entry("palace grounds", new GeoLocation(13.0031, 77.5920)),
            Map.entry("jayanagar", new GeoLocation(12.9308, 77.5838)),
            Map.entry("whitefield", new GeoLocation(12.9698, 77.7500)),
            Map.entry("bengaluru", new GeoLocation(12.9716, 77.5946)),
            Map.entry("bangalore", new GeoLocation(12.9716, 77.5946)),
            Map.entry("mysuru", new GeoLocation(12.2958, 76.6394)),
            Map.entry("mysore", new GeoLocation(12.2958, 76.6394)),
            Map.entry("shivamogga", new GeoLocation(13.9299, 75.5681)),
            Map.entry("shimoga", new GeoLocation(13.9299, 75.5681)),
            Map.entry("chennai", new GeoLocation(13.0827, 80.2707)),
            Map.entry("hyderabad", new GeoLocation(17.3850, 78.4867)),
            Map.entry("mumbai", new GeoLocation(19.0760, 72.8777)),
            Map.entry("delhi", new GeoLocation(28.6139, 77.2090))
    );

    private GeocodingUtil() {}

    public static Optional<GeoLocation> geocode(String address) {
        if (address == null || address.trim().length() < 3) return Optional.empty();
        String norm = address.trim().toLowerCase();
        if (CACHE.containsKey(norm)) return Optional.of(CACHE.get(norm));

        try {
            String url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q="
                    + URLEncoder.encode(address.trim(), StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "ShareBite-App/1.0")
                    .timeout(Duration.ofSeconds(4))
                    .GET().build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                JsonArray arr = GSON.fromJson(resp.body(), JsonArray.class);
                if (arr != null && !arr.isEmpty()) {
                    JsonObject first = arr.get(0).getAsJsonObject();
                    GeoLocation loc = new GeoLocation(
                            Double.parseDouble(first.get("lat").getAsString()),
                            Double.parseDouble(first.get("lon").getAsString()));
                    CACHE.put(norm, loc);
                    return Optional.of(loc);
                }
            }
        } catch (Exception ignored) {
            // Fall through to offline lookup
        }

        for (Map.Entry<String, GeoLocation> e : OFFLINE_FALLBACK.entrySet()) {
            if (norm.contains(e.getKey())) {
                return Optional.of(e.getValue());
            }
        }
        return Optional.empty();
    }

    public static CompletableFuture<Optional<GeoLocation>> geocodeAsync(String address) {
        return CompletableFuture.supplyAsync(() -> geocode(address));
    }
}
