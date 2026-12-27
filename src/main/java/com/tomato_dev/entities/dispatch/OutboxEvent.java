package com.tomato_dev.entities.dispatch;

import com.tomato_dev.entities.common.entity.BaseEntity;
import com.tomato_dev.entities.common.enums.OutboxStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
    name="outbox_events",
    indexes = {
        @Index(
            name="idx_outbox_status_created",
            columnList = "status,created_at"
        )
    }
)
public class OutboxEvent extends BaseEntity {
    @Column(nullable = false)
    private String aggregateType;
    @Column(nullable=false)
    private String aggregateId;
 @Column(nullable=false)
    private String eventType;
    @Column(name="payload", nullable = false, columnDefinition = "TEXT")
    private String payLoad;
    @Enumerated(EnumType.STRING)
    @Column(nullable=false)
    private OutboxStatus status=OutboxStatus.PENDING;
    @Column(nullable = false)
    private int attempts=0;
}
