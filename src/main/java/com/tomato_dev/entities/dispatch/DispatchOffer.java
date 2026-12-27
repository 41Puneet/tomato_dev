package com.tomato_dev.entities.dispatch;

import java.time.Instant;

import com.tomato_dev.entities.common.entity.BaseEntity;
import com.tomato_dev.entities.common.enums.OfferStatus;
import com.tomato_dev.entities.order.OrderEntity;
import com.tomato_dev.entities.rider.Rider;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
    name="dispatch_offers",
    uniqueConstraints = {
        @UniqueConstraint(
            name="uk_offer_order_rider",
            columnNames = {"order_id","rider_id"}
        )
    },
    indexes = {
        @Index(
            name="idx_offer_order",columnList = "order_id"
        ),
        @Index(
            name="idx_offer_rider_status",columnList = "rider_id,status"
        )
    }
)
public class DispatchOffer extends BaseEntity{
    @ManyToOne(fetch = FetchType.LAZY,optional = false)
    @JoinColumn(name="order_id",nullable = false)
    private OrderEntity order;
    @ManyToOne(fetch = FetchType.LAZY,optional = false)
    @JoinColumn(name="rider_id",nullable = false)
    private Rider rider;
    @Enumerated(EnumType.STRING)
    @Column(nullable=false)
    private OfferStatus status=OfferStatus.PENDING;
    @Column(nullable=false)
    private Instant expiresAt;
    private Instant respondedAt;
}
