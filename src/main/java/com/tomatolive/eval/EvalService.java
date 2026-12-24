package com.tomatolive.eval;

import com.tomatolive.auth.TokenService;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.eval.EvalDtos.Actor;
import com.tomatolive.eval.EvalDtos.ActorsRequest;
import com.tomatolive.eval.EvalDtos.ActorsResponse;
import com.tomatolive.eval.EvalDtos.RiderActor;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderService;
import com.tomatolive.user.Role;
import com.tomatolive.user.User;
import com.tomatolive.user.UserService;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "tomato.eval.enabled", havingValue = "true")
class EvalService {

    /** About 1 km of latitude. */
    private static final double SPREAD_DEGREES = 0.009;

    private final UserService users;
    private final RestaurantService restaurants;
    private final RiderService riders;
    private final TokenService tokens;

    EvalService(UserService users, RestaurantService restaurants, RiderService riders, TokenService tokens) {
        this.users = users;
        this.restaurants = restaurants;
        this.riders = riders;
        this.tokens = tokens;
    }

    @Transactional
    public ActorsResponse createActors(ActorsRequest request) {
        List<User> riderUsers = users.createEvaluationUsers(Role.RIDER, request.riders());
        riderUsers.forEach(u -> riders.create(u.getId(), request.riderCapacity()));
        List<User> restaurantUsers = users.createEvaluationUsers(Role.RESTAURANT, request.restaurants());
        restaurantUsers.forEach(u -> restaurants.createWithSampleMenu(u.getId(), randomPointNear(request.near())));
        List<User> customerUsers = users.createEvaluationUsers(Role.CUSTOMER, request.customers());

        return new ActorsResponse(
                riderUsers.stream()
                        .map(u -> new RiderActor(u.getId(), tokens.issue(u), request.riderCapacity())).toList(),
                restaurantUsers.stream().map(this::actor).toList(),
                customerUsers.stream().map(this::actor).toList());
    }

    private Actor actor(User user) {
        return new Actor(user.getId(), tokens.issue(user));
    }

    private static GeoPoint randomPointNear(GeoPoint centre) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new GeoPoint(
                Math.clamp(centre.lat() + random.nextDouble(-SPREAD_DEGREES, SPREAD_DEGREES), -90, 90),
                Math.clamp(centre.lng() + random.nextDouble(-SPREAD_DEGREES, SPREAD_DEGREES), -180, 180));
    }
}
