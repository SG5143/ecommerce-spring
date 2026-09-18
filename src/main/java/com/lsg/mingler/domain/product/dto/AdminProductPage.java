package com.lsg.mingler.domain.product.dto;

import java.util.List;

public record AdminProductPage(List<AdminProductResponse> items, int page, int size,
                               long totalElements, int totalPages) {
}
