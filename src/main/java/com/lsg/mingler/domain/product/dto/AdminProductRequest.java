package com.lsg.mingler.domain.product.dto;

import java.util.List;

public record AdminProductRequest(Long categoryId, String name, String description, Integer price,
                                  Integer salePrice, String status, Integer stockQuantity,
                                  String thumbnailUrl, List<String> imageUrls, Integer expectedStockQuantity,
                                  List<AdminProductOptionRequest> options) {

    public AdminProductRequest(Long categoryId, String name, String description, Integer price,
                               Integer salePrice, String status, Integer stockQuantity,
                               String thumbnailUrl, List<String> imageUrls, Integer expectedStockQuantity) {
        this(categoryId, name, description, price, salePrice, status, stockQuantity,
                thumbnailUrl, imageUrls, expectedStockQuantity, null);
    }
}
