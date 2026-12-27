package com.tomato_dev.entities.restaurant.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato_dev.entities.restaurant.MenuItem;

public interface MenuItemRepository extends JpaRepository<MenuItem,UUID>{
    List<MenuItem> findAllByIdInAndRestaurant_Id(List<UUID> ids, UUID restaurantId);
    
}
