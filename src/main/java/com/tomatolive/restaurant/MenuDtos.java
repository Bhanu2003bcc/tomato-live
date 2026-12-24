package com.tomatolive.restaurant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

final class MenuDtos {

    private MenuDtos() {
    }

    record AddItemRequest(
            @Schema(example = "Masala dosa") @NotBlank @Size(max = 100) String name,
            @Schema(example = "150.00") @NotNull @DecimalMin("0.01") @Digits(integer = 6, fraction = 2)
            BigDecimal price) {
    }

    record ItemResponse(UUID id, @Schema(example = "Masala dosa") String name,
            @Schema(example = "150.00") BigDecimal price) {

        static ItemResponse of(MenuItem item) {
            return new ItemResponse(item.getId(), item.getName(), item.getPrice());
        }
    }

    record MenuResponse(List<ItemResponse> items) {
    }
}
