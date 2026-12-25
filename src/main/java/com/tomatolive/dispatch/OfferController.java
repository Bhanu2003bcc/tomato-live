package com.tomatolive.dispatch;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.dispatch.DispatchStore.Offer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/v1/riders/{id}/offers", "/api/riders/{id}/offers"})
@Tag(name = "Riders")
class OfferController {

    private final DispatchService dispatch;

    OfferController(DispatchService dispatch) {
        this.dispatch = dispatch;
    }

    record OffersResponse(List<OpenOffer> offers) {
    }

    record OpenOffer(UUID offerId, UUID orderId) {
    }

    record AnswerResponse(UUID offerId, UUID orderId, @Schema(example = "ACCEPTED") String status) {
    }

    @GetMapping
    @Operation(summary = "The rider's open offers (that rider only)")
    OffersResponse open(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return new OffersResponse(dispatch.openOffers(CurrentUser.from(jwt), id).stream()
                .map(offer -> new OpenOffer(offer.id(), offer.orderId())).toList());
    }

    @PostMapping("/{offerId}/accept")
    @Operation(summary = "Accept an offer within 30 seconds",
            description = "Returns 409 if the offer has expired, was already answered, or the order was cancelled.")
    AnswerResponse accept(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID offerId) {
        Offer offer = dispatch.accept(CurrentUser.from(jwt), id, offerId);
        return new AnswerResponse(offer.id(), offer.orderId(), "ACCEPTED");
    }

    @PostMapping("/{offerId}/reject")
    @Operation(summary = "Decline an offer, so the next rider is asked at once")
    AnswerResponse reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID offerId) {
        Offer offer = dispatch.reject(CurrentUser.from(jwt), id, offerId);
        return new AnswerResponse(offer.id(), offer.orderId(), "REJECTED");
    }
}
