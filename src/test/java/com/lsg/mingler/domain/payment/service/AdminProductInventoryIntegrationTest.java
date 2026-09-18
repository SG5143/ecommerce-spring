package com.lsg.mingler.domain.payment.service;

import com.lsg.mingler.domain.order.entity.OrderItem;
import com.lsg.mingler.domain.product.dao.CategoryRepository;
import com.lsg.mingler.domain.product.dao.ProductImageRepository;
import com.lsg.mingler.domain.product.dao.ProductOptionRepository;
import com.lsg.mingler.domain.product.dao.ProductRepository;
import com.lsg.mingler.domain.product.dto.AdminProductRequest;
import com.lsg.mingler.domain.product.dto.AdminProductOptionRequest;
import com.lsg.mingler.domain.product.entity.Category;
import com.lsg.mingler.domain.product.service.AdminProductService;
import com.lsg.mingler.global.error.ConflictException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class AdminProductInventoryIntegrationTest {
    @Autowired private AdminProductService adminService;
    @Autowired private PaymentInventoryService inventoryService;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductOptionRepository optionRepository;
    @Autowired private ProductImageRepository imageRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    private Long categoryId;
    private Long productId;
    private Long optionId;

    @BeforeEach
    void 독립된_단일스펙_상품을_등록한다() {
        categoryId = categoryRepository.saveAndFlush(Category.builder().name("관리자 재고 테스트").build()).getId();
        productId = adminService.create(request(10, 10, List.of("https://example.com/old.jpg")));
        optionId = optionRepository.findAllByProductIdOrderByIdAsc(productId).getFirst().getId();
    }

    @AfterEach
    void 테스트_데이터를_정리한다() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (productId != null) {
                imageRepository.deleteAllByProductId(productId);
                optionRepository.deleteAll(optionRepository.findAllByProductIdOrderByIdAsc(productId));
                productRepository.deleteById(productId);
            }
            if (categoryId != null) categoryRepository.deleteById(categoryId);
        });
    }

    private AdminProductRequest request(int stock, int expected, List<String> images) {
        return new AdminProductRequest(categoryId, "관리자 테스트 상품", "설명", 1000, null, "ON_SALE", stock,
                "https://example.com/main.jpg", images, expected);
    }

    private List<OrderItem> items() {
        return List.of(OrderItem.builder().productId(productId).productOptionId(optionId).quantity(1).build());
    }

    @Test
    void 결제_재고_예약과_경합하면_잠금후_최신재고로_충돌을_검사한다() throws Exception {
        CountDownLatch reserved = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch editing = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var payment = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                inventoryService.reserve(items());
                reserved.countDown();
                await(release);
            }));
            try {
                assertThat(reserved.await(5, TimeUnit.SECONDS)).isTrue();
                var edit = executor.submit(() -> {
                    editing.countDown();
                    return adminService.update(productId, request(20, 10, List.of()));
                });
                assertThat(editing.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> edit.get(200, TimeUnit.MILLISECONDS))
                        .isInstanceOf(java.util.concurrent.TimeoutException.class);
                release.countDown();
                payment.get(5, TimeUnit.SECONDS);
                assertThatThrownBy(() -> edit.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(ConflictException.class);
            } finally {
                release.countDown();
            }
        }
        assertThat(optionRepository.findById(optionId).orElseThrow().getStockQuantity()).isEqualTo(9);
        assertThat(adminService.detail(productId).imageUrls()).containsExactly("https://example.com/old.jpg");
    }

    @Test
    void 관리자_수정후에도_기존옵션의_예약재고를_복구할_수_있다() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> inventoryService.reserve(items()));

        adminService.update(productId, request(20, 9, List.of("https://example.com/2.jpg", "https://example.com/1.jpg")));
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> inventoryService.restore(items()));
        adminService.hide(productId);

        assertThat(optionRepository.findById(optionId).orElseThrow().getStockQuantity()).isEqualTo(21);
        assertThat(adminService.detail(productId).imageUrls()).containsExactly("https://example.com/2.jpg", "https://example.com/1.jpg");
        assertThat(adminService.detail(productId).status()).isEqualTo("HIDDEN");
    }

    @Test
    void 기본구성에_옵션을_추가하고_기존옵션을_삭제해도_참조행은_보존한다() {
        List<AdminProductOptionRequest> addedOptions = List.of(
                new AdminProductOptionRequest(optionId, "블랙", 0, 10, 10),
                new AdminProductOptionRequest(null, "화이트", 1000, 5, null));
        AdminProductRequest addRequest = new AdminProductRequest(categoryId, "관리자 테스트 상품", "설명",
                1000, null, "ON_SALE", null, "https://example.com/main.jpg",
                List.of("https://example.com/1.jpg", "https://example.com/2.jpg"), null, addedOptions);

        adminService.update(productId, addRequest);

        var added = adminService.detail(productId);
        assertThat(added.options()).extracting(option -> option.name()).containsExactly("블랙", "화이트");
        assertThat(added.options()).allMatch(option -> !option.defaultOption());
        Long whiteId = added.options().get(1).id();

        AdminProductRequest removeRequest = new AdminProductRequest(categoryId, "관리자 테스트 상품", "설명",
                1000, null, "ON_SALE", null, "https://example.com/main.jpg", List.of(), null,
                List.of(new AdminProductOptionRequest(whiteId, "화이트", 1000, 5, 5)));
        adminService.update(productId, removeRequest);

        assertThat(adminService.detail(productId).options()).extracting(option -> option.name()).containsExactly("화이트");
        assertThat(optionRepository.findById(optionId).orElseThrow().getIsActive()).isFalse();
        assertThat(optionRepository.findById(optionId).orElseThrow().getId()).isEqualTo(optionId);
        assertThat(adminService.detail(productId).imageUrls()).isEmpty();
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("동시성 테스트 대기시간 초과");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
