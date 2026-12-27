package com.tomato_dev.entities.rider.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.tomato_dev.entities.rider.Rider;

import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface RiderRepository extends JpaRepository<Rider,UUID>{
    Optional<Rider>findByUser_Id(UUID userId);
    boolean existsByUser_Id(UUID userId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT r FROM Rider r
        WHERE r.id=:riderId
        """)
        Optional<Rider>findByIdForUpdate(@Param("riderId")UUID riderId);
}
