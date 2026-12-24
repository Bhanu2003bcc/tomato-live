package com.tomatolive.order;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.infrastructure.outbox.Outbox;
import com.tomatolive.order.OrderDtos.CreateOrderRequest;
import com.tomatolive.order.OrderDtos.CreateResult;
import com.tomatolive.order.OrderDtos.OrderResponse;
import com.tomatolive.restaurant.MenuItem;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.user.Role;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class OrderService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[\\x21-\\x7E]{1,255}");

    private final OrderRepository orders;
    private final OrderItemRepository orderItems;
    private final OrderStatusChangeRepository history;
    private final RestaurantService restaurants;
    private final OrderPayments payments;
    private final OrderDispatch dispatch;
    private final Outbox outbox;
    private final TransactionTemplate transactions;
    private final Clock clock;

    OrderService(OrderRepository orders, OrderItemRepository orderItems, OrderStatusChangeRepository history,
            RestaurantService restaurants, OrderPayments payments, OrderDispatch dispatch, Outbox outbox,
            TransactionTemplate transactions, Clock clock) {
        this.orders = orders;
        this.orderItems = orderItems;
        this.history = history;
        this.restaurants = restaurants;
        this.payments = payments;
        this.dispatch = dispatch;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Not one transaction: when two requests with the same key race, the loser's transaction fails on
     * the unique constraint and the winner's order must then be read in a new one.
     */
    CreateResult create(CurrentUser caller, String idempotencyKey, CreateOrderRequest request) {
        if (caller.role() != Role.CUSTOMER) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only customers can place orders");
        }
        if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "Idempotency-Key must be 1 to 255 printable characters without spaces");
        }
        String fingerprint = request.fingerprint();
        return findReplay(caller, idempotencyKey, fingerprint).orElseGet(() -> {
            try {
                return new CreateResult(transactions.execute(
                        status -> insert(caller, idempotencyKey, fingerprint, request)), true);
            } catch (DataIntegrityViolationException e) {
                return findReplay(caller, idempotencyKey, fingerprint).orElseThrow(() -> e);
            }
        });
    }

    private Optional<CreateResult> findReplay(CurrentUser caller, String key, String fingerprint) {
        if (key == null) {
            return Optional.empty();
        }
        return orders.findByCustomerIdAndIdempotencyKey(caller.id(), key).map(order -> {
            if (!order.getRequestHash().equals(fingerprint)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                        "Idempotency-Key was already used for a different order");
            }
            return new CreateResult(respond(order), false);
        });
    }

    private OrderResponse insert(CurrentUser caller, String key, String fingerprint, CreateOrderRequest request) {
        SortedMap<UUID, Integer> quantities = request.quantities();
        List<MenuItem> menuItems = restaurants.menu(request.restaurantId()).stream()
                .filter(item -> quantities.containsKey(item.getId())).toList();
        if (menuItems.size() != quantities.size()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "An item is not on this restaurant's menu");
        }
        BigDecimal total = menuItems.stream()
                .map(item -> item.getPrice().multiply(BigDecimal.valueOf(quantities.get(item.getId()))))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Flush first so a repeated key fails before anything else is written.
        Order order = orders.saveAndFlush(new Order(caller.id(), request.restaurantId(), total,
                request.deliveryLocation(), key, fingerprint, now()));
        List<OrderItem> items = orderItems.saveAll(menuItems.stream()
                .map(item -> new OrderItem(order.getId(), item, quantities.get(item.getId()))).toList());
        payments.open(order.getId(), total);
        record(order, null, caller);
        return OrderResponse.of(order, items);
    }

    @Transactional(readOnly = true)
    public OrderResponse get(CurrentUser caller, UUID orderId) {
        Order order = orders.findById(orderId).orElseThrow(OrderService::notFound);
        requireAccess(caller, order);
        return respond(order);
    }

    @Transactional
    public OrderResponse changeStatus(CurrentUser caller, UUID orderId, OrderStatus next) {
        Order order = orders.findForUpdate(orderId).orElseThrow(OrderService::notFound);
        requireAccess(caller, order);
        OrderStatus previous = order.getStatus();
        OrderStateMachine.check(previous, next, caller.role());
        if (next == OrderStatus.ACCEPTED && !payments.isPaid(orderId)) {
            throw new ApiException(ErrorCode.PAYMENT_REQUIRED, "The order has not been paid yet");
        }
        if (next == OrderStatus.CANCELLED) {
            payments.refundIfPaid(orderId);
            dispatch.onCancelled(orderId);
        } else if (next == OrderStatus.DELIVERED) {
            dispatch.onDelivered(orderId);
        }
        order.moveTo(next, now());
        record(order, previous, caller);
        return respond(order);
    }

    private void requireAccess(CurrentUser caller, Order order) {
        boolean allowed = switch (caller.role()) {
            case CUSTOMER -> order.getCustomerId().equals(caller.id());
            case RESTAURANT -> order.getRestaurantId().equals(caller.id());
            case RIDER -> dispatch.isAssignedTo(order.getId(), caller.id());
            case ADMIN -> true;
        };
        if (!allowed) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You do not have access to this resource");
        }
    }

    /** Every status change leaves one history row and one event, in the caller's transaction. */
    private void record(Order order, OrderStatus previous, CurrentUser actor) {
        history.save(new OrderStatusChange(
                order.getId(), previous, order.getStatus(), actor.id(), order.getUpdatedAt()));
        outbox.append(order.getStatus().eventType(), order.getId(), Map.of(
                "order_id", order.getId(),
                "customer_id", order.getCustomerId(),
                "restaurant_id", order.getRestaurantId(),
                "status", order.getStatus()));
    }

    private OrderResponse respond(Order order) {
        return OrderResponse.of(order, orderItems.findByOrderIdOrderByName(order.getId()));
    }

    /** PostgreSQL keeps microseconds; matching that makes the first response equal later reads. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Order not found");
    }
}
