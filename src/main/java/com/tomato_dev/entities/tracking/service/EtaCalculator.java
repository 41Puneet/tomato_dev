package com.tomato_dev.entities.tracking.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.tomato_dev.entities.rider.dto.LatestRiderLocation;
import com.tomato_dev.entities.restaurant.Restaurant;
import com.tomato_dev.entities.tracking.dto.TrackingEta;

@Component
public class EtaCalculator {
    private final double averageSpeedKmh;
    private final int bufferMinutes;

    public EtaCalculator(
            @Value("${app.tracking.average-speed-kmh:25}") double averageSpeedKmh,
            @Value("${app.tracking.conservative-buffer-minutes:5}") int bufferMinutes) {
        this.averageSpeedKmh = averageSpeedKmh;
        this.bufferMinutes = bufferMinutes;
    }

    public TrackingEta calculate(LatestRiderLocation location, Restaurant restaurant) {
        if (restaurant == null) return null;
        return calculate(location, restaurant.getLatitude(), restaurant.getLongitude());
    }

    public TrackingEta calculate(LatestRiderLocation location, double restaurantLatitude,
                                 double restaurantLongitude) {
        if (location == null || averageSpeedKmh <= 0) return null;
        double distanceKm = haversine(location.latitude().doubleValue(), location.longitude().doubleValue(),
                restaurantLatitude, restaurantLongitude);
        long travelMinutes = (long) Math.ceil((distanceKm / averageSpeedKmh) * 60.0);
        long totalMinutes = travelMinutes + bufferMinutes;
        return new TrackingEta((int) totalMinutes,
                Instant.now().plusMillis(TimeUnit.MINUTES.toMillis(totalMinutes)),
                bufferMinutes, false);
    }

    private double haversine(double lat1, double lon1, double lat2, double lon2) {
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
