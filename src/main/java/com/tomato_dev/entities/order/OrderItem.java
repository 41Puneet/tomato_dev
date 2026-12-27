package com.tomato_dev.entities.order;

import java.math.BigDecimal;

import com.tomato_dev.entities.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@jakarta.persistence.Table(name = "order_items")
public class OrderItem extends BaseEntity{

    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="order_id",nullable = false)
    private OrderEntity order;
    @Column(nullable=false)
    private String itemName;

    @Column(nullable=false)
    private int quantity;
    @Column(nullable = false,precision = 12,scale=2)
    private BigDecimal unitPrice;
    @Column(nullable=false)
    private int capacityUnits=1;
    
}
