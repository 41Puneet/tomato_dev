package com.tomato_dev.entities.payment;

import java.math.BigDecimal;

import com.tomato_dev.entities.common.entity.BaseEntity;
import com.tomato_dev.entities.common.enums.PaymentStatus;
import com.tomato_dev.entities.order.OrderEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@jakarta.persistence.Table(name = "payments")
public class Payment extends BaseEntity{
    
    @OneToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="order_id",nullable=false)
    private OrderEntity order;
    @Column(nullable =false,precision = 12,scale=2)
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    @Column(nullable=false)
    private PaymentStatus status=PaymentStatus.PENDING;
    private String providerTransactionId;
}
