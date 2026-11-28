package com.kyr.places;

import com.kyr.places.PlacesService.Place;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/places")
@Validated
public class PlacesController {

    private final PlacesService places;

    public PlacesController(PlacesService places) { this.places = places; }

    @GetMapping("/categories")
    public Set<String> categories() { return PlacesService.CATEGORIES.keySet(); }

    /** Coordinates are used only for this lookup and are never stored. */
    @GetMapping("/nearby")
    public List<Place> nearby(
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double lng,
            @RequestParam(defaultValue = "5000") int radius,
            @RequestParam(defaultValue = "court,police,legal_aid") String types) {
        Set<String> cats = Arrays.stream(types.split(","))
                .map(String::trim)
                .filter(PlacesService.CATEGORIES::containsKey)
                .collect(Collectors.toSet());
        if (cats.isEmpty()) cats = Set.of("court", "police", "legal_aid");
        return places.nearby(lat, lng, radius, cats);
    }

    @ExceptionHandler(PlacesService.PlacesUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> unavailable() {
        return Map.of("error", "The map data service is busy. Please try again in a moment.");
    }
}
