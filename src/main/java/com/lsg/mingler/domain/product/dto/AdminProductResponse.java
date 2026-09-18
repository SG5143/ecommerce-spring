package com.lsg.mingler.domain.product.dto;

import java.util.List;

public record AdminProductResponse(Long id, Long categoryId, String name, String description,
                                   Integer price, Integer salePrice, String status, Integer stockQuantity,
                                   String thumbnailUrl, List<String> imageUrls,
                                   boolean editable, String blockedReason,
                                   List<AdminProductOptionResponse> options) {
}
