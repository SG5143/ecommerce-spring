package com.lsg.mingler.domain.product.dto;

public record AdminProductOptionRequest(Long id, String name, Integer extraPrice,
                                        Integer stockQuantity, Integer expectedStockQuantity) {
}
