package com.tomato_dev.entities.payment.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tomato_dev.entities.payment.WebhookEvent;

import jakarta.persistence.LockModeType;

public interface WebhookRepository extends JpaRepository<WebhookEvent,UUID> {
    boolean existsByProviderEventId(String eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WebhookEvent w where w.providerEventId = :eventId")
    java.util.Optional<WebhookEvent> findByProviderEventIdForUpdate(@Param("eventId") String eventId);
}
