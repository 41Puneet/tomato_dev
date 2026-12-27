package com.tomato_dev.entities.rider;

import java.time.Instant;

import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name="riders")
public class Rider extends BaseEntity{
    
    @OneToOne(fetch = FetchType.LAZY,optional=false)
    @JoinColumn(
        name="user_id",
        nullable=false,
        unique = true
    )
    private User user;
    @Column(nullable =false)
    private int capacity;
    @Column(nullable =false)
    private int reservedCapacity;
    @Column(nullable =false)
    private boolean online=false;
    private Instant lastSeen;
}
