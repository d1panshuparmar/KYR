package com.kyr.places;

import com.kyr.config.KyrProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs PlacesService against a local fake Overpass server (public Overpass mirrors are often overloaded). */
class PlacesServiceTest {

    private static final String RESPONSE = """
            {"elements":[
              {"type":"way","id":1,"center":{"lat":28.6250,"lon":77.2410},"tags":{"amenity":"courthouse","name":"Patiala House Courts","addr:city":"New Delhi"}},
              {"type":"node","id":2,"lat":28.6145,"lon":77.2095,"tags":{"amenity":"police","name":"Parliament Street Police Station","phone":"+91-11-23361234"}},
              {"type":"node","id":3,"lat":28.6200,"lon":77.2300,"tags":{"office":"government","name":"New Delhi District Legal Services Authority"}},
              {"type":"node","id":4,"lat":28.6300,"lon":77.2200,"tags":{"amenity":"police"}}
            ]}""";

    private HttpServer good;
    private HttpServer broken;
    private final AtomicReference<String> lastQuery = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        good = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        good.createContext("/api/interpreter", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastQuery.set(URLDecoder.decode(body.substring("data=".length()), StandardCharsets.UTF_8));
            byte[] out = RESPONSE.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        good.start();
        broken = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        broken.createContext("/api/interpreter", ex -> { ex.sendResponseHeaders(504, -1); ex.close(); });
        broken.start();
    }

    @AfterEach
    void stop() {
        good.stop(0);
        broken.stop(0);
    }

    private PlacesService service(String urls) { return service(urls, null); }

    private PlacesService service(String urls, String nominatim) {
        return new PlacesService(new KyrProperties("http://localhost", null, null, null,
                new KyrProperties.Places(urls, 25000, nominatim)));
    }

    @Test
    void fallsBackToNominatimWhenOverpassIsDown() throws IOException {
        HttpServer nom = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> nomQuery = new AtomicReference<>();
        nom.createContext("/search", ex -> {
            nomQuery.set(ex.getRequestURI().getQuery());
            byte[] out = """
                    [{"osm_type":"node","osm_id":9,"lat":"28.6150","lon":"77.2100","name":"Connaught Place Police Station",
                      "extratags":{"phone":"112"},"address":{"road":"Outer Circle","city":"New Delhi"}},
                     {"osm_type":"node","osm_id":10,"lat":"29.5","lon":"78.5","name":"Far away station"}]""".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        nom.start();
        try {
            var places = service(url(broken), "http://127.0.0.1:" + nom.getAddress().getPort() + "/search")
                    .nearby(28.6139, 77.2090, 5000, Set.of("police"));
            assertThat(nomQuery.get()).contains("amenity=police", "bounded=1", "viewbox=");
            assertThat(places).hasSize(1); // the far-away result is outside the radius
            assertThat(places.get(0).name()).isEqualTo("Connaught Place Police Station");
            assertThat(places.get(0).category()).isEqualTo("police");
            assertThat(places.get(0).phone()).isEqualTo("112");
            assertThat(places.get(0).address()).isEqualTo("Outer Circle, New Delhi");
        } finally {
            nom.stop(0);
        }
    }

    private String url(HttpServer s) { return "http://127.0.0.1:" + s.getAddress().getPort() + "/api/interpreter"; }

    @Test
    void fallsBackToNextMirrorAndParsesResults() {
        var places = service(url(broken) + "," + url(good))
                .nearby(28.6139, 77.2090, 5000, Set.of("court", "police", "legal_aid"));

        assertThat(lastQuery.get()).contains("[\"amenity\"=\"courthouse\"]", "around:5000", "out center tags");
        assertThat(places).hasSize(3); // unnamed element skipped
        assertThat(places.get(0).name()).isEqualTo("Parliament Street Police Station"); // nearest first
        assertThat(places).extracting(PlacesService.Place::category)
                .containsExactlyInAnyOrder("police", "court", "legal_aid");
        assertThat(places.get(0).distanceMeters()).isLessThan(200);
        assertThat(places.get(0).phone()).isEqualTo("+91-11-23361234");
    }

    @Test
    void reportsUnavailableWhenAllMirrorsFail() {
        assertThatThrownBy(() -> service(url(broken)).nearby(28.6, 77.2, 5000, Set.of("court")))
                .isInstanceOf(PlacesService.PlacesUnavailableException.class);
    }
}
