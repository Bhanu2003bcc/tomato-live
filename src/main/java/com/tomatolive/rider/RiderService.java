package com.tomatolive.rider;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RiderService {

    private final RiderRepository riders;
    private final int defaultCapacity;

    RiderService(RiderRepository riders, @Value("${tomato.rider.default-capacity}") int defaultCapacity) {
        this.riders = riders;
        this.defaultCapacity = defaultCapacity;
    }

    @Transactional
    public Rider create(UUID userId) {
        return create(userId, defaultCapacity);
    }

    @Transactional
    public Rider create(UUID userId, int capacity) {
        return riders.save(new Rider(userId, capacity));
    }
}
