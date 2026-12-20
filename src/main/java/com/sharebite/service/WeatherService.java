package com.sharebite.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fetches live outdoor ambient temperature via Open-Meteo (free, no API key)
 * with a 10-minute cache and graceful offline fallback.
 */
public class WeatherService {
    private static final double OFFLINE_DEFAULT_TEMP_C = 28.0;

    public record WeatherReading(double tempCelsius, boolean liveFromApi) {}

    private record CachedReading(WeatherReading reading, Instant fetchedAt) {}

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final Gson gson = new Gson();
    private final Map<String, CachedReading> cache = new ConcurrentHashMap<>();

    public WeatherReading getAmbientTemperature(double lat, double lng) {
        String key = String.format("%.2f,%.2f", lat, lng);
        CachedReading cached = cache.get(key);
        if (cached != null && Duration.between(cached.fetchedAt(), Instant.now()).toMinutes() < 10) {
            return cached.reading();
        }

        try {
            String url = String.format(
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
                    lat, lng);
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(4)).GET().build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                JsonObject json = gson.fromJson(resp.body(), JsonObject.class);
                JsonObject current = json.getAsJsonObject("current_weather");
                if (current != null && current.has("temperature")) {
                    WeatherReading wr = new WeatherReading(current.get("temperature").getAsDouble(), true);
                    cache.put(key, new CachedReading(wr, Instant.now()));
                    return wr;
                }
            }
        } catch (Exception ignored) {
            // Graceful offline fallback
        }
        return new WeatherReading(OFFLINE_DEFAULT_TEMP_C, false);
    }
}
