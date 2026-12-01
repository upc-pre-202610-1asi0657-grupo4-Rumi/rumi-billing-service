package com.rumi.billing.infrastructure.web.dto;

import com.rumi.billing.application.PlatformSubscriptionPage;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "PlatformSubscriptionPage", description = "Paged platform subscription search results")
public record PlatformSubscriptionPageResponse(List<PlatformSubscriptionResponse> items, int page, int size,
                                               long totalItems, int totalPages) {

    public static PlatformSubscriptionPageResponse from(PlatformSubscriptionPage page) {
        return new PlatformSubscriptionPageResponse(page.items().stream()
                .map(PlatformSubscriptionResponse::from).toList(), page.page(), page.size(), page.totalItems(),
                page.totalPages());
    }
}
