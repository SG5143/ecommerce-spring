package com.lsg.mingler.domain.product.service;

import com.lsg.mingler.domain.product.dao.CategoryRepository;
import com.lsg.mingler.domain.product.dao.ProductImageRepository;
import com.lsg.mingler.domain.product.dao.ProductOptionRepository;
import com.lsg.mingler.domain.product.dao.ProductRepository;
import com.lsg.mingler.domain.product.dto.AdminProductPage;
import com.lsg.mingler.domain.product.dto.AdminProductOptionRequest;
import com.lsg.mingler.domain.product.dto.AdminProductOptionResponse;
import com.lsg.mingler.domain.product.dto.AdminProductRequest;
import com.lsg.mingler.domain.product.dto.AdminProductResponse;
import com.lsg.mingler.domain.product.entity.Product;
import com.lsg.mingler.domain.product.entity.ProductImage;
import com.lsg.mingler.domain.product.entity.ProductOption;
import com.lsg.mingler.global.error.ConflictException;
import com.lsg.mingler.global.error.ResourceNotFoundException;
import java.net.URI;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminProductService {
    private static final int PAGE_SIZE = 20;
    private static final int NAME_LIMIT = 100;
    private static final int DESCRIPTION_LIMIT = 10_000;
    private static final int URL_LIMIT = 500;
    private static final int IMAGE_LIMIT = 20;
    private static final int OPTION_LIMIT = 20;
    private static final Set<String> STATUSES = Set.of(Product.STATUS_ON_SALE, Product.STATUS_SOLD_OUT, Product.STATUS_HIDDEN);

    private final ProductRepository productRepository;
    private final ProductOptionRepository optionRepository;
    private final ProductImageRepository imageRepository;
    private final CategoryRepository categoryRepository;

    public AdminProductPage list(String keyword, String status, int page) {
        if (page < 0) throw new IllegalArgumentException("페이지는 0 이상이어야 합니다.");
        String search = keyword == null ? "" : keyword.strip();
        if (search.length() > NAME_LIMIT) throw new IllegalArgumentException("검색어는 100자 이하여야 합니다.");
        String filter = status == null || status.isBlank() ? null : status;
        if (filter != null) validateStatus(filter);
        Page<Product> products = filter == null
                ? productRepository.findByNameContainingIgnoreCaseOrderByCreatedAtDescIdDesc(search, PageRequest.of(page, PAGE_SIZE))
                : productRepository.findByNameContainingIgnoreCaseAndStatusOrderByCreatedAtDescIdDesc(search, filter, PageRequest.of(page, PAGE_SIZE));
        List<Long> ids = products.getContent().stream().map(Product::getId).toList();
        Map<Long, List<ProductOption>> options = ids.isEmpty() ? Map.of() : optionRepository.findAllByProductIdIn(ids)
                .stream().collect(Collectors.groupingBy(ProductOption::getProductId));
        return new AdminProductPage(products.getContent().stream()
                .map(p -> response(p, options.getOrDefault(p.getId(), List.of()), List.of())).toList(),
                page, PAGE_SIZE, products.getTotalElements(), products.getTotalPages());
    }

    public AdminProductResponse detail(Long id) {
        Product product = productRepository.findById(id).orElseThrow(this::notFound);
        return response(product, optionRepository.findAllByProductIdOrderByIdAsc(id),
                imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(id).stream().map(ProductImage::getImageUrl).toList());
    }

    @Transactional
    public Long create(AdminProductRequest request) {
        validate(request);
        Product product = Product.builder().categoryId(request.categoryId()).name(request.name().strip())
                .description(request.description()).price(request.price()).salePrice(request.salePrice())
                .thumbnailUrl(request.thumbnailUrl().strip()).build();
        apply(product, request);
        productRepository.save(product);
        List<AdminProductOptionRequest> options = normalizedOptions(request);
        boolean defaultOption = isDefaultConfiguration(options);
        for (int index = 0; index < options.size(); index++) {
            AdminProductOptionRequest option = options.get(index);
            optionRepository.save(ProductOption.builder().productId(product.getId()).name(option.name().strip())
                    .extraPrice(option.extraPrice()).stockQuantity(option.stockQuantity()).displayOrder(index)
                    .isDefault(defaultOption).isActive(true).build());
        }
        saveImages(product.getId(), request.imageUrls());
        return product.getId();
    }

    @Transactional
    public Long update(Long id, AdminProductRequest request) {
        Product product = lockProduct(id);
        List<ProductOption> options = optionRepository.findAllByProductIdForUpdate(id);
        validate(request);
        List<AdminProductOptionRequest> requestedOptions = request.options() != null
                ? request.options()
                : legacyOptions(request, options);
        validateOptions(requestedOptions);
        validateExistingOptions(options, requestedOptions);
        apply(product, request);
        updateOptions(id, options, requestedOptions);
        // 이미지 순서 고유 제약 때문에 기존 행 삭제를 INSERT보다 먼저 반영한다.
        imageRepository.deleteAllByProductId(id);
        imageRepository.flush();
        saveImages(id, request.imageUrls());
        return id;
    }

    @Transactional
    public void hide(Long id) {
        lockProduct(id).hide();
    }

    private Product lockProduct(Long id) {
        return productRepository.findAllByIdInForUpdate(List.of(id)).stream().findFirst().orElseThrow(this::notFound);
    }

    private ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("상품을 찾을 수 없습니다.");
    }

    private AdminProductResponse response(Product p, List<ProductOption> options, List<String> images) {
        List<AdminProductOptionResponse> activeOptions = options.stream()
                .filter(option -> Boolean.TRUE.equals(option.getIsActive()))
                .map(option -> new AdminProductOptionResponse(option.getId(), option.getName(), option.getExtraPrice(),
                        option.getStockQuantity(), Boolean.TRUE.equals(option.getIsDefault())))
                .toList();
        Integer stockQuantity = activeOptions.size() == 1 ? activeOptions.getFirst().stockQuantity() : null;
        return new AdminProductResponse(p.getId(), p.getCategoryId(), p.getName(), p.getDescription(), p.getPrice(),
                p.getSalePrice(), p.getStatus(), stockQuantity,
                p.getThumbnailUrl(), images, true, null, activeOptions);
    }

    private void apply(Product p, AdminProductRequest r) {
        p.updateDetails(r.categoryId(), r.name().strip(), r.description(), r.price(), r.salePrice(),
                r.status(), r.thumbnailUrl().strip());
    }

    private void saveImages(Long id, List<String> urls) {
        for (int index = 0; index < urls.size(); index++) {
            imageRepository.save(ProductImage.builder().productId(id).imageUrl(urls.get(index).strip()).displayOrder(index).build());
        }
    }

    private void validate(AdminProductRequest r) {
        if (r == null) throw new IllegalArgumentException("상품 정보가 필요합니다.");
        if (r.name() == null || r.name().isBlank() || r.name().strip().length() > NAME_LIMIT)
            throw new IllegalArgumentException("상품명은 1~100자여야 합니다.");
        if (r.description() != null && r.description().length() > DESCRIPTION_LIMIT)
            throw new IllegalArgumentException("설명은 10000자 이하여야 합니다.");
        if (r.price() == null || r.price() <= 0) throw new IllegalArgumentException("정가는 양의 정수여야 합니다.");
        if (r.salePrice() != null && (r.salePrice() < 0 || r.salePrice() > r.price()))
            throw new IllegalArgumentException("할인가는 0 이상 정가 이하여야 합니다.");
        validateOptions(normalizedOptions(r));
        validateStatus(r.status());
        validateUrl(r.thumbnailUrl());
        if (r.imageUrls() == null || r.imageUrls().size() > IMAGE_LIMIT)
            throw new IllegalArgumentException("상세 이미지 목록은 최대 20개여야 합니다.");
        r.imageUrls().forEach(this::validateUrl);
        if (r.categoryId() == null || categoryRepository.findByIdAndIsActiveTrue(r.categoryId()).isEmpty())
            throw new IllegalArgumentException("활성 카테고리를 선택해주세요.");
    }

    private void validateStatus(String status) {
        if (status == null || !STATUSES.contains(status)) throw new IllegalArgumentException("올바른 판매 상태를 선택해주세요.");
    }

    private void validateUrl(String value) {
        if (value == null || value.isBlank() || value.strip().length() > URL_LIMIT)
            throw new IllegalArgumentException("이미지 URL은 1~500자여야 합니다.");
        try {
            URI uri = URI.create(value.strip());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null)
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("이미지는 호스트가 있는 HTTP(S) URL이어야 합니다.");
        }
    }

    private List<AdminProductOptionRequest> normalizedOptions(AdminProductRequest request) {
        if (request.options() != null) {
            return request.options();
        }
        if (request.stockQuantity() == null) {
            throw new IllegalArgumentException("상품 옵션은 최소 1개 필요합니다.");
        }
        return List.of(new AdminProductOptionRequest(null, "기본 구성", 0,
                request.stockQuantity(), request.expectedStockQuantity()));
    }

    private List<AdminProductOptionRequest> legacyOptions(AdminProductRequest request,
                                                          List<ProductOption> stored) {
        List<ProductOption> active = stored.stream()
                .filter(option -> Boolean.TRUE.equals(option.getIsActive()))
                .toList();
        if (active.size() != 1 || request.stockQuantity() == null) {
            throw new IllegalArgumentException("상품 옵션 정보가 필요합니다.");
        }
        ProductOption option = active.getFirst();
        return List.of(new AdminProductOptionRequest(option.getId(), option.getName(), option.getExtraPrice(),
                request.stockQuantity(), request.expectedStockQuantity()));
    }

    private void validateOptions(List<AdminProductOptionRequest> options) {
        if (options.isEmpty() || options.size() > OPTION_LIMIT) {
            throw new IllegalArgumentException("상품 옵션은 1~20개여야 합니다.");
        }
        Set<Long> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (AdminProductOptionRequest option : options) {
            if (option == null || option.name() == null || option.name().isBlank()
                    || option.name().strip().length() > 100) {
                throw new IllegalArgumentException("옵션명은 1~100자여야 합니다.");
            }
            if (!names.add(option.name().strip().toLowerCase())) {
                throw new IllegalArgumentException("옵션명은 중복될 수 없습니다.");
            }
            if (option.extraPrice() == null || option.extraPrice() < 0) {
                throw new IllegalArgumentException("옵션 추가금은 0 이상의 정수여야 합니다.");
            }
            if (option.stockQuantity() == null || option.stockQuantity() < 0) {
                throw new IllegalArgumentException("옵션 재고는 0 이상의 정수여야 합니다.");
            }
            if (option.id() != null && !ids.add(option.id())) {
                throw new IllegalArgumentException("같은 옵션을 중복해서 수정할 수 없습니다.");
            }
        }
    }

    private void validateExistingOptions(List<ProductOption> stored,
                                         List<AdminProductOptionRequest> requested) {
        Map<Long, ProductOption> activeById = stored.stream()
                .filter(option -> Boolean.TRUE.equals(option.getIsActive()))
                .collect(Collectors.toMap(ProductOption::getId, option -> option));
        for (AdminProductOptionRequest request : requested) {
            if (request.id() == null) {
                continue;
            }
            ProductOption option = activeById.get(request.id());
            if (option == null) {
                throw new IllegalArgumentException("수정할 수 없는 상품 옵션이 포함되어 있습니다.");
            }
            if (request.expectedStockQuantity() == null || request.expectedStockQuantity() < 0) {
                throw new IllegalArgumentException("기존 옵션의 조회 당시 재고가 필요합니다.");
            }
            if (!request.expectedStockQuantity().equals(option.getStockQuantity())) {
                throw new ConflictException("옵션 재고가 변경되었습니다. 새로고침 후 다시 입력해주세요.");
            }
        }
    }

    private void updateOptions(Long productId, List<ProductOption> stored,
                               List<AdminProductOptionRequest> requested) {
        Map<Long, ProductOption> storedById = new HashMap<>();
        stored.forEach(option -> storedById.put(option.getId(), option));
        Set<Long> requestedIds = requested.stream().map(AdminProductOptionRequest::id)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        stored.stream()
                .filter(option -> Boolean.TRUE.equals(option.getIsActive()))
                .filter(option -> !requestedIds.contains(option.getId()))
                .forEach(ProductOption::deactivate);

        boolean defaultConfiguration = isDefaultConfiguration(requested);
        for (int index = 0; index < requested.size(); index++) {
            AdminProductOptionRequest request = requested.get(index);
            if (request.id() != null) {
                storedById.get(request.id()).updateForAdmin(request.name().strip(), request.extraPrice(),
                        request.stockQuantity(), index, false);
            }
        }
        // MySQL의 상품별 기본 옵션 고유 인덱스 충돌을 피하도록 기존 기본값 해제를 먼저 반영한다.
        optionRepository.flush();
        for (int index = 0; index < requested.size(); index++) {
            AdminProductOptionRequest request = requested.get(index);
            if (request.id() == null) {
                optionRepository.save(ProductOption.builder().productId(productId).name(request.name().strip())
                        .extraPrice(request.extraPrice()).stockQuantity(request.stockQuantity()).displayOrder(index)
                        .isActive(true).isDefault(defaultConfiguration).build());
            } else if (defaultConfiguration) {
                storedById.get(request.id()).markDefault();
            }
        }
    }

    private boolean isDefaultConfiguration(List<AdminProductOptionRequest> options) {
        return options.size() == 1
                && "기본 구성".equals(options.getFirst().name().strip())
                && options.getFirst().extraPrice() == 0;
    }
}
