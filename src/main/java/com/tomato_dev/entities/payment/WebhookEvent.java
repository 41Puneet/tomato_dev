package com.tomato_dev.entities.payment;

import com.tomato_dev.entities.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
    name="webhook_events",
    uniqueConstraints = {
        @UniqueConstraint(
            name="uk_webhook_provider_event",
            columnNames = "provider_event_id"
        )
    }
)
public class WebhookEvent extends BaseEntity {
    @Column(name="provider_event_id",nullable=false)
    private String providerEventId;
    @Column(nullable = false)
    private boolean processed=false;
    
}
