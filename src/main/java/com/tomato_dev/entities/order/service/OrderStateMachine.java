
package com.tomato_dev.entities.order.service;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.exception.BusinessException;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS =
            Map.of(
                OrderStatus.PENDING_PAYMENT,
                Set.of(OrderStatus.PLACED, OrderStatus.CANCELLED),

                OrderStatus.PLACED,
                Set.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED),

                OrderStatus.ACCEPTED,
                Set.of(OrderStatus.READY, OrderStatus.CANCELLED),

                OrderStatus.READY,
                Set.of(OrderStatus.PICKED_UP),

                OrderStatus.PICKED_UP,
                Set.of(OrderStatus.DELIVERED),

                OrderStatus.DELIVERED,
                Set.of(),

                OrderStatus.CANCELLED,
                Set.of()
            );

    public void validateTransition(
            OrderStatus current,
            OrderStatus next) {

        Set<OrderStatus> allowed = TRANSITIONS.get(current);

        if (allowed == null || !allowed.contains(next)) {
            throw new BusinessException(
                    "Invalid order status transition: "
                    + current + " -> " + next
            );
        }
    }
}
