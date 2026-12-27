package com.tomato_dev.entities.dispatch.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tomato_dev.entities.common.enums.OfferStatus;
import com.tomato_dev.entities.dispatch.DispatchOffer;

import jakarta.persistence.LockModeType;

public interface DispatchOfferRepository extends JpaRepository<DispatchOffer,UUID>{
    List<DispatchOffer>findByRider_IdAndStatus(UUID riderId,OfferStatus status);
    List<DispatchOffer> findByOrder_Id(UUID orderId);
    List<DispatchOffer> findByOrder_IdAndStatus(UUID orderId, OfferStatus status);
    List<DispatchOffer> findByStatusAndExpiresAtBefore(OfferStatus status, Instant expiresAt);
    Optional<DispatchOffer>findByIdAndRider_Id(UUID offerId,UUID riderId);
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o 
        FROM DispatchOffer o 
        WHERE o.id=:offerId
    """)
    Optional<DispatchOffer>findByIdForUpdate(
        @Param("offerId")UUID offerId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from DispatchOffer o where o.order.id = :orderId and o.status = :status")
    List<DispatchOffer> findByOrderIdAndStatusForUpdate(
            @Param("orderId") UUID orderId, @Param("status") OfferStatus status);
}
