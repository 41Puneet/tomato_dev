package com.tomato_dev.entities.restaurant.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato_dev.entities.restaurant.Restaurant;

public interface RestaurantRepository extends JpaRepository<Restaurant,UUID>{
    Optional<Restaurant>findByUser_Id(UUID userId);
    boolean existsByUser_Id(UUID userId);
}
