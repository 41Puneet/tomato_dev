package com.tomato_dev.entities.order.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.tomato_dev.entities.common.enums.OrderStatus;
import com.tomato_dev.entities.common.exception.BusinessException;

class OrderStateMachineTest {

    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @Test
    void allowsOnlyDeclaredTransitions() {
        assertDoesNotThrow(() -> stateMachine.validateTransition(
                OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED));
        assertDoesNotThrow(() -> stateMachine.validateTransition(
                OrderStatus.PLACED, OrderStatus.ACCEPTED));
        assertDoesNotThrow(() -> stateMachine.validateTransition(
                OrderStatus.ACCEPTED, OrderStatus.READY));
        assertDoesNotThrow(() -> stateMachine.validateTransition(
                OrderStatus.READY, OrderStatus.PICKED_UP));
        assertDoesNotThrow(() -> stateMachine.validateTransition(
                OrderStatus.PICKED_UP, OrderStatus.DELIVERED));
    }

    @Test
    void rejectsIllegalAndTerminalTransitions() {
        assertThrows(BusinessException.class, () -> stateMachine.validateTransition(
                OrderStatus.PENDING_PAYMENT, OrderStatus.ACCEPTED));
        assertThrows(BusinessException.class, () -> stateMachine.validateTransition(
                OrderStatus.DELIVERED, OrderStatus.CANCELLED));
        assertThrows(BusinessException.class, () -> stateMachine.validateTransition(
                OrderStatus.CANCELLED, OrderStatus.PLACED));
    }
}
