package com.lsg.mingler.domain.product.dto;

public record AdminProductOptionResponse(Long id, String name, Integer extraPrice,
                                         Integer stockQuantity, boolean defaultOption) {
}
