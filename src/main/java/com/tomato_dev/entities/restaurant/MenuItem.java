package com.tomato_dev.entities.restaurant;

import java.math.BigDecimal;

import com.tomato_dev.entities.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name="menu_items")
public class MenuItem extends BaseEntity{
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="restaurant_id",nullable = false)
    private Restaurant restaurant;
    @Column(nullable = false,length = 150)
    private String name;
    @Column(nullable = false,precision = 12,scale=2)
    private BigDecimal price;
    @Column(name="capacity_units",nullable = false)
    private Integer capacityUnits=1;
    @Column(nullable = false)
    private Boolean active=true;
    
}
