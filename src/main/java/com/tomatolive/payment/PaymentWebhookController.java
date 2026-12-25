package com.tomatolive.payment;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.payment.PaymentDtos.WebhookEvent;
import com.tomatolive.payment.PaymentDtos.WebhookResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@Tag(name = "Payments")
@SecurityRequirements
class PaymentWebhookController {

    private static final int MAX_BODY_BYTES = 64 * 1024;

    private final WebhookSignature signature;
    private final PaymentService payments;
    private final JsonMapper json;

    PaymentWebhookController(WebhookSignature signature, PaymentService payments, JsonMapper json) {
        this.signature = signature;
        this.payments = payments;
        this.json = json;
    }

    /** Reads the raw bytes itself: the signature covers them exactly, so nothing may parse them first. */
    @PostMapping({"/api/v1/payments/webhook", "/api/payments/webhook"})
    @Operation(summary = "Signed payment provider event",
            description = "Authenticated by X-Signature, not JWT. A repeated event ID returns 200 with no effect.",
            parameters = @Parameter(name = WebhookSignature.HEADER, in = ParameterIn.HEADER, required = true,
                    description = "t=<unix seconds>,v1=<hex HMAC-SHA256(secret, \"<t>.<raw body>\")>"),
            requestBody = @RequestBody(required = true, content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = WebhookEvent.class))))
    WebhookResponse receive(@Parameter(hidden = true) HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Body is too large");
        }
        signature.verify(request.getHeader(WebhookSignature.HEADER), body);
        return new WebhookResponse(payments.handle(parse(body)));
    }

    private WebhookEvent parse(byte[] body) {
        try {
            WebhookEvent event = json.readValue(body, WebhookEvent.class);
            if (event != null) {
                return event;
            }
        } catch (JacksonException e) {
            // Falls through to the same answer as a JSON null.
        }
        throw new ApiException(ErrorCode.INVALID_REQUEST, "Malformed event");
    }
}
