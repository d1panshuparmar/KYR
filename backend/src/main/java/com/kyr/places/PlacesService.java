package com.kyr.places;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyr.config.KyrProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds courts, police stations, legal-aid offices, lawyers and government offices near a point using
 * OpenStreetMap data (Overpass API). No API key is required. Results are cached for 10 minutes on a
 * ~100 m grid so that exact user coordinates are not repeatedly sent upstream.
 */
@Service
public class PlacesService {

    private static final Logger log = LoggerFactory.getLogger(PlacesService.class);

    public record Place(String id, String name, String category, double lat, double lng, int distanceMeters,
                        String address, String phone, String website, String openingHours) {}

    /** category -> Overpass selectors */
    static final Map<String, List<String>> CATEGORIES = new LinkedHashMap<>();
    static {
        CATEGORIES.put("court", List.of("[\"amenity\"=\"courthouse\"]"));
        CATEGORIES.put("police", List.of("[\"amenity\"=\"police\"]"));
        CATEGORIES.put("legal_aid", List.of(
                "[\"name\"~\"Legal Services Authority|Legal Aid|DLSA|Vidhik Seva|Nyay Seva\",i]",
                "[\"office\"=\"lawyer\"][\"lawyer\"=\"legal_aid\"]"));
        CATEGORIES.put("lawyer", List.of("[\"office\"=\"lawyer\"]"));
        CATEGORIES.put("notary", List.of("[\"office\"=\"notary\"]"));
        CATEGORIES.put("consumer_commission", List.of("[\"name\"~\"Consumer (Disputes|Commission|Forum|Redressal)\",i]"));
        CATEGORIES.put("labour_office", List.of("[\"name\"~\"Labour (Office|Commissioner|Court)|Shram\",i]"));
        CATEGORIES.put("government_office", List.of("[\"office\"=\"government\"]", "[\"amenity\"=\"townhall\"]"));
    }

    private record CacheEntry(long at, List<Place> places) {}

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final KyrProperties.Places cfg;

    public PlacesService(KyrProperties props) { this.cfg = props.places(); }

    public List<Place> nearby(double lat, double lng, int radius, Set<String> categories) {
        int r = Math.min(Math.max(radius, 500), cfg.maxRadiusMeters());
        double gLat = Math.round(lat * 1000) / 1000.0;
        double gLng = Math.round(lng * 1000) / 1000.0;
        String key = gLat + "," + gLng + "," + r + "," + new java.util.TreeSet<>(categories);
        CacheEntry hit = cache.get(key);
        if (hit != null && System.currentTimeMillis() - hit.at() < 600_000) return withDistance(hit.places(), lat, lng);

        StringBuilder q = new StringBuilder("[out:json][timeout:20];(");
        Map<String, String> selectorCategory = new LinkedHashMap<>();
        for (String c : categories) {
            for (String sel : CATEGORIES.getOrDefault(c, List.of())) {
                for (String type : List.of("node", "way")) {
                    q.append(type).append(sel).append("(around:").append(r).append(',').append(gLat).append(',').append(gLng).append(");");
                }
                selectorCategory.put(sel, c);
            }
        }
        q.append(");out center tags 120;");

        List<Place> places = new ArrayList<>();
        try {
            String overpass;
            try {
                overpass = queryOverpass(q.toString());
            } catch (PlacesUnavailableException e) {
                // Overpass is down or overloaded: serve an older cached answer, else ask Nominatim.
                if (hit != null) return withDistance(hit.places(), lat, lng);
                List<Place> fallback = nominatim(gLat, gLng, r, categories);
                cache.put(key, new CacheEntry(System.currentTimeMillis(), fallback));
                return withDistance(fallback, lat, lng);
            }
            JsonNode root = mapper.readTree(overpass);
            for (JsonNode el : root.path("elements")) {
                JsonNode tags = el.path("tags");
                String name = tags.path("name").asText(tags.path("name:en").asText(""));
                if (name.isBlank()) continue;
                double pLat = el.has("lat") ? el.path("lat").asDouble() : el.path("center").path("lat").asDouble();
                double pLng = el.has("lon") ? el.path("lon").asDouble() : el.path("center").path("lon").asDouble();
                places.add(new Place(el.path("type").asText() + "/" + el.path("id").asText(), name,
                        categorize(tags, name), pLat, pLng, 0, address(tags),
                        text(tags, "phone", "contact:phone"), text(tags, "website", "contact:website"),
                        text(tags, "opening_hours")));
            }
        } catch (PlacesUnavailableException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlacesUnavailableException();
        } catch (Exception e) {
            log.warn("Overpass query failed: {}", e.toString());
            throw new PlacesUnavailableException();
        }
        // de-duplicate by name+category (ways and nodes of the same building)
        Map<String, Place> unique = new LinkedHashMap<>();
        for (Place p : places) unique.putIfAbsent(p.category() + "|" + p.name().toLowerCase(), p);
        List<Place> result = new ArrayList<>(unique.values());
        cache.put(key, new CacheEntry(System.currentTimeMillis(), result));
        if (cache.size() > 5000) cache.clear();
        return withDistance(result, lat, lng);
    }

    private static final String USER_AGENT = "KYR-Legal-Assistant/1.0 (legal-aid finder)";
    private static final long MIRROR_COOLDOWN_MS = 120_000;

    /** mirror url -> time until which it is skipped after a failure */
    private final Map<String, Long> mirrorDownUntil = new ConcurrentHashMap<>();

    /**
     * Public Overpass servers are often overloaded, so try each configured mirror in turn. A mirror that
     * just failed is skipped for a couple of minutes so later searches fall back quickly.
     */
    private String queryOverpass(String query) throws InterruptedException {
        String body = "data=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        long now = System.currentTimeMillis();
        for (String raw : cfg.overpassUrl().split(",")) {
            String url = raw.trim();
            if (url.isEmpty() || mirrorDownUntil.getOrDefault(url, 0L) > now) continue;
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("User-Agent", USER_AGENT)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    mirrorDownUntil.remove(url);
                    return res.body();
                }
                log.warn("Overpass mirror {} returned {}", url, res.statusCode());
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Overpass mirror {} failed: {}", url, e.toString());
            }
            mirrorDownUntil.put(url, System.currentTimeMillis() + MIRROR_COOLDOWN_MS);
        }
        throw new PlacesUnavailableException();
    }

    // ------------------------------------------------------------------ Nominatim fallback

    /** category -> Nominatim searches: "amenity=x" uses the structured amenity search, anything else is free text */
    static final Map<String, List<String>> NOMINATIM_SEARCHES = new LinkedHashMap<>();
    static {
        NOMINATIM_SEARCHES.put("court", List.of("amenity=courthouse"));
        NOMINATIM_SEARCHES.put("police", List.of("amenity=police"));
        NOMINATIM_SEARCHES.put("legal_aid", List.of("Legal Services Authority", "legal aid"));
        NOMINATIM_SEARCHES.put("lawyer", List.of("lawyer"));
        NOMINATIM_SEARCHES.put("notary", List.of("notary"));
        NOMINATIM_SEARCHES.put("consumer_commission", List.of("consumer commission", "consumer forum"));
        NOMINATIM_SEARCHES.put("labour_office", List.of("labour office"));
        NOMINATIM_SEARCHES.put("government_office", List.of("amenity=townhall", "government office"));
    }

    private final Object nominatimLock = new Object();
    private long lastNominatimCall = 0;

    /** Searches OpenStreetMap's Nominatim inside the radius' bounding box (1 request/second, per its usage policy). */
    private List<Place> nominatim(double lat, double lng, int r, Set<String> categories) throws InterruptedException {
        if (cfg.nominatimUrl() == null || cfg.nominatimUrl().isBlank()) throw new PlacesUnavailableException();
        double dLat = r / 111_320.0, dLng = r / (111_320.0 * Math.cos(Math.toRadians(lat)));
        String viewbox = (lng - dLng) + "," + (lat + dLat) + "," + (lng + dLng) + "," + (lat - dLat);

        List<Place> out = new ArrayList<>();
        int ok = 0;
        for (String c : categories) {
            for (String search : NOMINATIM_SEARCHES.getOrDefault(c, List.of())) {
                String param = search.startsWith("amenity=")
                        ? "amenity=" + URLEncoder.encode(search.substring(8), StandardCharsets.UTF_8)
                        : "q=" + URLEncoder.encode(search, StandardCharsets.UTF_8);
                String url = cfg.nominatimUrl() + "?" + param + "&viewbox=" + viewbox
                        + "&bounded=1&format=jsonv2&limit=40&extratags=1&addressdetails=1";
                try {
                    HttpResponse<String> res;
                    synchronized (nominatimLock) {
                        long wait = lastNominatimCall + 1100 - System.currentTimeMillis();
                        if (wait > 0) Thread.sleep(wait);
                        res = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                                .header("User-Agent", USER_AGENT).GET().build(), HttpResponse.BodyHandlers.ofString());
                        lastNominatimCall = System.currentTimeMillis();
                    }
                    if (res.statusCode() != 200) {
                        log.warn("Nominatim returned {}", res.statusCode());
                        continue;
                    }
                    ok++;
                    for (JsonNode el : mapper.readTree(res.body())) {
                        String name = el.path("name").asText("");
                        if (name.isBlank()) continue;
                        double pLat = el.path("lat").asDouble(), pLng = el.path("lon").asDouble();
                        if (haversine(lat, lng, pLat, pLng) > r) continue;
                        JsonNode x = el.path("extratags");
                        out.add(new Place(el.path("osm_type").asText() + "/" + el.path("osm_id").asText(), name, c,
                                pLat, pLng, 0, nominatimAddress(el.path("address")),
                                text(x, "phone", "contact:phone"), text(x, "website", "contact:website"),
                                text(x, "opening_hours")));
                    }
                } catch (InterruptedException e) {
                    throw e;
                } catch (Exception e) {
                    log.warn("Nominatim search failed: {}", e.toString());
                }
            }
        }
        if (ok == 0) throw new PlacesUnavailableException();
        log.info("Overpass unavailable; served {} places from Nominatim", out.size());
        Map<String, Place> unique = new LinkedHashMap<>();
        for (Place p : out) unique.putIfAbsent(p.id(), p);
        return new ArrayList<>(unique.values());
    }

    private static String nominatimAddress(JsonNode a) {
        List<String> parts = new ArrayList<>();
        for (String k : List.of("house_number", "road", "suburb", "city", "town", "village", "postcode")) {
            String v = a.path(k).asText("");
            if (!v.isBlank()) parts.add(v);
        }
        return String.join(", ", parts);
    }

    private static String categorize(JsonNode tags, String name) {
        String n = name.toLowerCase();
        if (n.contains("legal services") || n.contains("legal aid") || n.contains("dlsa") || n.contains("vidhik")) return "legal_aid";
        if (n.contains("consumer")) return "consumer_commission";
        if (n.contains("labour") || n.contains("shram")) return "labour_office";
        if ("courthouse".equals(tags.path("amenity").asText())) return "court";
        if ("police".equals(tags.path("amenity").asText())) return "police";
        if ("lawyer".equals(tags.path("office").asText())) return "lawyer";
        if ("notary".equals(tags.path("office").asText())) return "notary";
        return "government_office";
    }

    private static List<Place> withDistance(List<Place> places, double lat, double lng) {
        return places.stream()
                .map(p -> new Place(p.id(), p.name(), p.category(), p.lat(), p.lng(),
                        (int) haversine(lat, lng, p.lat(), p.lng()), p.address(), p.phone(), p.website(), p.openingHours()))
                .sorted(Comparator.comparingInt(Place::distanceMeters))
                .limit(80)
                .toList();
    }

    static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double R = 6_371_000;
        double dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static String address(JsonNode t) {
        List<String> parts = new ArrayList<>();
        for (String k : List.of("addr:housenumber", "addr:street", "addr:suburb", "addr:city", "addr:postcode")) {
            String v = t.path(k).asText("");
            if (!v.isBlank()) parts.add(v);
        }
        return parts.isEmpty() ? t.path("addr:full").asText("") : String.join(", ", parts);
    }

    private static String text(JsonNode t, String... keys) {
        for (String k : keys) {
            String v = t.path(k).asText("");
            if (!v.isBlank()) return v;
        }
        return "";
    }

    public static class PlacesUnavailableException extends RuntimeException {}
}
