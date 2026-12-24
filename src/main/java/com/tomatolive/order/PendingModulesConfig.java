package com.tomatolive.order;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Stand-in for dispatch, which does not exist yet: no order has a rider. Phase 5 deletes this class.
 */
@Configuration
class PendingModulesConfig {

    @Bean
    AssignmentLookup assignmentLookup() {
        return (orderId, riderId) -> false;
    }
}
