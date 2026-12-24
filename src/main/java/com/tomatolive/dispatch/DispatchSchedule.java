package com.tomatolive.dispatch;

import com.tomatolive.dispatch.DispatchStore.Offer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Time-based work. All state is in PostgreSQL, so it survives restarts and may run on several instances. */
@Component
class DispatchSchedule {

    private static final Logger log = LoggerFactory.getLogger(DispatchSchedule.class);
    private static final int BATCH = 200;
    private static final Duration FORGOTTEN_AFTER = Duration.ofSeconds(60);

    private final DispatchStore store;
    private final DispatchService dispatch;
    private final TransactionTemplate transactions;

    DispatchSchedule(DispatchStore store, DispatchService dispatch, TransactionTemplate transactions) {
        this.store = store;
        this.dispatch = dispatch;
        this.transactions = transactions;
    }

    @Scheduled(fixedDelayString = "PT0.5S")
    void expireOffers() {
        for (Offer offer : store.expiredOffers(BATCH)) {
            try {
                dispatch.expire(offer);
            } catch (RuntimeException e) {
                // One bad offer must not stop the others from expiring.
                log.error("Could not expire offer {}", offer.id(), e);
            }
        }
    }

    @Scheduled(fixedDelayString = "PT0.5S")
    void retryWaitingOrders() {
        transactions.executeWithoutResult(
                status -> store.claimDueRetries(BATCH).forEach(dispatch::requestDispatch));
    }

    @Scheduled(fixedDelayString = "PT30S")
    void adoptForgottenOrders() {
        List<UUID> adopted = store.adoptForgottenOrders(FORGOTTEN_AFTER);
        if (!adopted.isEmpty()) {
            log.warn("Restarted dispatch for {} READY orders that nothing was working on", adopted.size());
        }
    }

    @Scheduled(fixedDelayString = "PT5M")
    void checkCounters() {
        List<UUID> wrong = store.ridersWithWrongCounters();
        if (!wrong.isEmpty()) {
            log.error("Rider capacity counters disagree with offers and assignments for {}", wrong);
        }
    }
}
