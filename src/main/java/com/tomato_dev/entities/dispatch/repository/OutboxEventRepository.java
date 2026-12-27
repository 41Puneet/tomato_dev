package com.tomato_dev.entities.dispatch.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tomato_dev.entities.common.enums.OutboxStatus;
import com.tomato_dev.entities.dispatch.OutboxEvent;
import jakarta.persistence.LockModeType;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent,UUID> {
    List<OutboxEvent>findTop100ByStatusOrderByCreatedAtAsc(OutboxStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from OutboxEvent e where e.id = :id")
    java.util.Optional<OutboxEvent> findByIdForUpdate(@Param("id") UUID id);
}
