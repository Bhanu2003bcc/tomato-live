package com.tomatolive.payment;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.order.OrderAccess;
import com.tomatolive.payment.PaymentDtos.MockPaymentRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Pays without real money, so it exists only when MOCK_PAYMENTS_ENABLED=true. */
@RestController
@ConditionalOnProperty(name = "tomato.payment.mock-enabled", havingValue = "true")
@Tag(name = "Payments")
class MockPaymentController {

    private final MockPaymentProvider provider;
    private final OrderAccess orders;

    MockPaymentController(MockPaymentProvider provider, OrderAccess orders) {
        this.provider = provider;
        this.orders = orders;
    }

    @PostMapping({"/api/v1/payments/mock/{orderId}", "/api/payments/mock/{orderId}"})
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Simulate the customer paying (development only)")
    void pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId,
            @Valid @RequestBody MockPaymentRequest request) {
        provider.report(orderId, orders.totalForCustomer(CurrentUser.from(jwt), orderId), request.succeed());
    }
}
