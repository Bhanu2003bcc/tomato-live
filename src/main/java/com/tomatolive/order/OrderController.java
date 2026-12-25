package com.tomatolive.order;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.order.OrderDtos.CreateOrderRequest;
import com.tomatolive.order.OrderDtos.CreateResult;
import com.tomatolive.order.OrderDtos.OrderResponse;
import com.tomatolive.order.OrderDtos.StatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/v1/orders", "/api/orders"})
@Tag(name = "Orders")
class OrderController {

    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping
    @Operation(summary = "Place an order (customer)",
            description = "The total is calculated from menu prices. Repeating an Idempotency-Key with the same "
                    + "order returns the original with 200; with a different order it returns 422.")
    @ApiResponse(responseCode = "201", description = "Order created")
    @ApiResponse(responseCode = "200", description = "Earlier order returned for a repeated Idempotency-Key")
    ResponseEntity<OrderResponse> create(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        CreateResult result = orders.create(CurrentUser.from(jwt), idempotencyKey, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.order());
    }

    @GetMapping("/{id}")
    @Operation(summary = "View an order (its customer, restaurant or assigned rider, or an admin)")
    OrderResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return orders.get(CurrentUser.from(jwt), id);
    }

    @PostMapping("/{id}/status")
    @Operation(summary = "Change an order's status (depends on the step)", description = """
            | From | To | Who |
            |---|---|---|
            | PLACED | ACCEPTED | Its restaurant, once the order is paid |
            | ACCEPTED | READY | Its restaurant |
            | READY | PICKED_UP | The assigned rider |
            | PICKED_UP | DELIVERED | The assigned rider |
            | PLACED | CANCELLED | Its customer or restaurant, or an admin |
            | ACCEPTED | CANCELLED | Its restaurant, or an admin |
            | READY | CANCELLED | An admin |

            Any other step returns 409, as does accepting an unpaid order. The wrong role gets 403.""")
    OrderResponse changeStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody StatusRequest request) {
        return orders.changeStatus(CurrentUser.from(jwt), id, request.status());
    }
}
