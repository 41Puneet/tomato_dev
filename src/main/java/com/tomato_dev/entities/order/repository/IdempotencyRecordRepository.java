package com.tomato_dev.entities.order.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato_dev.entities.order.IdempotencyRecord;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID>{
    Optional<IdempotencyRecord> findByCustomer_IdAndIdempotencyKey(
            UUID customerId, String idempotencyKey);
    
}
