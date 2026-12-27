package com.tomato_dev.entities.order;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
    name="idempotency_records",
    uniqueConstraints = {
        @UniqueConstraint(
            name="uk_customer_idempotency",
            columnNames = {"customer_id","idempotency_key"}
        )
    }
)
public class IdempotencyRecord extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY,optional=false)
    @JoinColumn(name="customer_id",nullable = false)
    private User customer;
    @Column(name="idempotency_key",nullable=false)
    private String idempotencyKey;
    @Column(nullable = false,length = 64)
    private String requestHash;
    @OneToOne(fetch=FetchType.LAZY,optional = false)
    @JoinColumn(name="order_id",nullable=false,unique = true)
    private OrderEntity order;
}
