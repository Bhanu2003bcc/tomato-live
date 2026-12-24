package com.tomatolive.order;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Stand-ins for modules that do not exist yet. Both refuse: no order counts as paid until Phase 3
 * and none has a rider until Phase 5. Each phase deletes its stand-in.
 */
@Configuration
class PendingModulesConfig {

    @Bean
    PaymentGate paymentGate() {
        return orderId -> false;
    }

    @Bean
    AssignmentLookup assignmentLookup() {
        return (orderId, riderId) -> false;
    }
}
