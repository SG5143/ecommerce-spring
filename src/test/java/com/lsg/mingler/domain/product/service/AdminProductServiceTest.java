package com.lsg.mingler.domain.product.service;

import com.lsg.mingler.domain.product.dao.CategoryRepository;
import com.lsg.mingler.domain.product.dao.ProductImageRepository;
import com.lsg.mingler.domain.product.dao.ProductOptionRepository;
import com.lsg.mingler.domain.product.dao.ProductRepository;
import com.lsg.mingler.domain.product.dto.AdminProductRequest;
import com.lsg.mingler.domain.product.dto.AdminProductOptionRequest;
import com.lsg.mingler.domain.product.entity.Category;
import com.lsg.mingler.domain.product.entity.Product;
import com.lsg.mingler.domain.product.entity.ProductImage;
import com.lsg.mingler.domain.product.entity.ProductOption;
import com.lsg.mingler.global.error.ConflictException;
import com.lsg.mingler.global.error.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminProductServiceTest {
    @Mock private ProductRepository productRepository;
    @Mock private ProductOptionRepository optionRepository;
    @Mock private ProductImageRepository imageRepository;
    @Mock private CategoryRepository categoryRepository;
    @InjectMocks private AdminProductService service;

    private AdminProductRequest request(List<String> images, int expectedStock) {
        return new AdminProductRequest(1L, " 새 상품 ", "설명", 10000, 8000, "ON_SALE", 20,
                "https://example.com/main.jpg", images, expectedStock);
    }

    private Product product() {
        Product product = Product.builder().categoryId(1L).name("원래 상품").price(9000).build();
        ReflectionTestUtils.setField(product, "id", 3L);
        return product;
    }

    private ProductOption option(boolean isDefault, boolean active) {
        ProductOption option = ProductOption.builder().productId(3L).name("기본 구성")
                .stockQuantity(10).isDefault(isDefault).isActive(active).build();
        ReflectionTestUtils.setField(option, "id", 7L);
        return option;
    }

    private void category() {
        when(categoryRepository.findByIdAndIsActiveTrue(1L)).thenReturn(Optional.of(Category.builder().name("의류").build()));
    }

    @Test
    void 등록은_상품과_활성_기본구성_및_입력순서의_이미지를_저장한다() {
        category();
        when(productRepository.save(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            ReflectionTestUtils.setField(product, "id", 3L);
            return product;
        });

        Long id = service.create(request(List.of("https://example.com/2.jpg", "https://example.com/1.jpg"), 10));

        assertThat(id).isEqualTo(3L);
        ArgumentCaptor<Product> products = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(products.capture());
        assertThat(products.getValue().getName()).isEqualTo("새 상품");
        ArgumentCaptor<ProductOption> options = ArgumentCaptor.forClass(ProductOption.class);
        verify(optionRepository).save(options.capture());
        assertThat(options.getValue().getIsDefault()).isTrue();
        assertThat(options.getValue().getIsActive()).isTrue();
        assertThat(options.getValue().getStockQuantity()).isEqualTo(20);
        assertThat(options.getValue().getExtraPrice()).isZero();
        ArgumentCaptor<ProductImage> images = ArgumentCaptor.forClass(ProductImage.class);
        verify(imageRepository, org.mockito.Mockito.times(2)).save(images.capture());
        assertThat(images.getAllValues()).extracting(ProductImage::getDisplayOrder).containsExactly(0, 1);
        assertThat(images.getAllValues()).extracting(ProductImage::getImageUrl)
                .containsExactly("https://example.com/2.jpg", "https://example.com/1.jpg");
    }

    @Test
    void 등록할때_여러옵션을_입력순서대로_저장한다() {
        category();
        when(productRepository.save(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            ReflectionTestUtils.setField(product, "id", 3L);
            return product;
        });
        List<AdminProductOptionRequest> options = List.of(
                new AdminProductOptionRequest(null, "S", 0, 10, null),
                new AdminProductOptionRequest(null, "M", 1000, 20, null));
        AdminProductRequest request = new AdminProductRequest(1L, "상품", "설명", 10000, null,
                "ON_SALE", null, "https://example.com/main.jpg", List.of(), null, options);

        service.create(request);

        ArgumentCaptor<ProductOption> saved = ArgumentCaptor.forClass(ProductOption.class);
        verify(optionRepository, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(ProductOption::getName).containsExactly("S", "M");
        assertThat(saved.getAllValues()).extracting(ProductOption::getDisplayOrder).containsExactly(0, 1);
        assertThat(saved.getAllValues()).allMatch(option -> !option.getIsDefault());
    }

    @Test
    void 수정은_상품부터_잠그고_옵션ID를_유지하며_빈_이미지목록으로_제거한다() {
        Product product = product();
        ProductOption option = option(true, true);
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));
        when(optionRepository.findAllByProductIdForUpdate(3L)).thenReturn(List.of(option));
        category();

        service.update(3L, request(List.of(), 10));

        assertThat(product.getName()).isEqualTo("새 상품");
        assertThat(option.getId()).isEqualTo(7L);
        assertThat(option.getStockQuantity()).isEqualTo(20);
        var order = inOrder(productRepository, optionRepository, imageRepository);
        order.verify(productRepository).findAllByIdInForUpdate(List.of(3L));
        order.verify(optionRepository).findAllByProductIdForUpdate(3L);
        order.verify(imageRepository).deleteAllByProductId(3L);
        verify(imageRepository, never()).save(any());
    }

    @Test
    void 재고가_바뀌면_상품과_이미지를_변경하지_않는다() {
        Product product = product();
        ProductOption option = option(true, true);
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));
        when(optionRepository.findAllByProductIdForUpdate(3L)).thenReturn(List.of(option));
        category();

        assertThatThrownBy(() -> service.update(3L, request(List.of(), 11))).isInstanceOf(ConflictException.class);

        assertThat(product.getName()).isEqualTo("원래 상품");
        assertThat(option.getStockQuantity()).isEqualTo(10);
        verifyNoInteractions(imageRepository);
    }

    @Test
    void 기존옵션을_수정하고_새옵션을_추가하며_누락옵션은_비활성화한다() {
        Product product = product();
        ProductOption retained = option(false, true);
        ProductOption removed = option(false, true);
        ReflectionTestUtils.setField(removed, "id", 8L);
        List<AdminProductOptionRequest> requested = List.of(
                new AdminProductOptionRequest(7L, "블랙", 1000, 8, 10),
                new AdminProductOptionRequest(null, "화이트", 0, 5, null));
        AdminProductRequest request = new AdminProductRequest(1L, "새 상품", "설명", 10000, null,
                "ON_SALE", null, "https://example.com/main.jpg", List.of(), null, requested);
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));
        when(optionRepository.findAllByProductIdForUpdate(3L)).thenReturn(List.of(retained, removed));
        category();

        service.update(3L, request);

        assertThat(retained.getName()).isEqualTo("블랙");
        assertThat(retained.getStockQuantity()).isEqualTo(8);
        assertThat(retained.getDisplayOrder()).isZero();
        assertThat(retained.getIsActive()).isTrue();
        assertThat(removed.getIsActive()).isFalse();
        ArgumentCaptor<ProductOption> added = ArgumentCaptor.forClass(ProductOption.class);
        verify(optionRepository).save(added.capture());
        assertThat(added.getValue().getName()).isEqualTo("화이트");
        assertThat(added.getValue().getDisplayOrder()).isEqualTo(1);
    }

    @Test
    void 다른상품이나_비활성옵션_ID는_수정할_수_없다() {
        Product product = product();
        ProductOption inactive = option(false, false);
        List<AdminProductOptionRequest> requested = List.of(
                new AdminProductOptionRequest(7L, "블랙", 0, 10, 10));
        AdminProductRequest request = new AdminProductRequest(1L, "상품", "설명", 10000, null,
                "ON_SALE", null, "https://example.com/main.jpg", List.of(), null, requested);
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));
        when(optionRepository.findAllByProductIdForUpdate(3L)).thenReturn(List.of(inactive));
        category();

        assertThatThrownBy(() -> service.update(3L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("수정할 수 없는");

        assertThat(product.getName()).isEqualTo("원래 상품");
        verifyNoInteractions(imageRepository);
    }

    @Test
    void 기존옵션별_재고가_바뀌면_전체수정을_거부한다() {
        Product product = product();
        ProductOption stored = option(false, true);
        List<AdminProductOptionRequest> requested = List.of(
                new AdminProductOptionRequest(7L, "블랙", 0, 20, 9));
        AdminProductRequest request = new AdminProductRequest(1L, "상품", "설명", 10000, null,
                "ON_SALE", null, "https://example.com/main.jpg", List.of(), null, requested);
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));
        when(optionRepository.findAllByProductIdForUpdate(3L)).thenReturn(List.of(stored));
        category();

        assertThatThrownBy(() -> service.update(3L, request)).isInstanceOf(ConflictException.class);

        assertThat(stored.getStockQuantity()).isEqualTo(10);
        assertThat(product.getName()).isEqualTo("원래 상품");
        verifyNoInteractions(imageRepository);
    }

    @Test
    void 중복된_옵션명은_등록할_수_없다() {
        List<AdminProductOptionRequest> options = List.of(
                new AdminProductOptionRequest(null, "Black", 0, 10, null),
                new AdminProductOptionRequest(null, " black ", 0, 5, null));
        AdminProductRequest request = new AdminProductRequest(1L, "상품", "설명", 10000, null,
                "ON_SALE", null, "https://example.com/main.jpg", List.of(), null, options);

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("중복");

        verifyNoInteractions(productRepository, optionRepository, imageRepository, categoryRepository);
    }

    @Test
    void 다중옵션_상품도_옵션과_이력을_건드리지_않고_반복_숨김이_가능하다() {
        Product product = product();
        when(productRepository.findAllByIdInForUpdate(List.of(3L))).thenReturn(List.of(product));

        service.hide(3L);
        service.hide(3L);

        assertThat(product.getStatus()).isEqualTo("HIDDEN");
        verifyNoInteractions(optionRepository, imageRepository, categoryRepository);
        verify(productRepository, never()).delete(any());
    }

    @Test
    void 없는_상품_조회와_수정과_삭제는_404_예외다() {
        assertThatThrownBy(() -> service.detail(9L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.update(9L, request(List.of(), 10))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.hide(9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void 비활성_카테고리는_등록할_수_없다() {
        assertThatThrownBy(() -> service.create(request(List.of(), 10))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(productRepository, optionRepository, imageRepository);
    }

    @Test
    void 상세는_숨김상품도_수정가능여부와_이미지를_반환한다() {
        Product product = product();
        product.hide();
        when(productRepository.findById(3L)).thenReturn(Optional.of(product));
        when(optionRepository.findAllByProductIdOrderByIdAsc(3L)).thenReturn(List.of(option(false, true)));
        when(imageRepository.findAllByProductIdOrderByDisplayOrderAscIdAsc(3L)).thenReturn(List.of(
                ProductImage.builder().productId(3L).imageUrl("https://example.com/a.jpg").build()));

        var response = service.detail(3L);

        assertThat(response.status()).isEqualTo("HIDDEN");
        assertThat(response.editable()).isTrue();
        assertThat(response.blockedReason()).isNull();
        assertThat(response.stockQuantity()).isEqualTo(10);
        assertThat(response.options()).extracting(option -> option.name()).containsExactly("기본 구성");
        assertThat(response.imageUrls()).containsExactly("https://example.com/a.jpg");
    }

    @Test
    void 목록은_숨김포함_페이지와_옵션을_일괄조회한다() {
        when(productRepository.findByNameContainingIgnoreCaseOrderByCreatedAtDescIdDesc("상품", PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(product()), PageRequest.of(0, 20), 1));
        when(optionRepository.findAllByProductIdIn(List.of(3L))).thenReturn(List.of(option(true, true)));

        var response = service.list(" 상품 ", "", 0);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().getFirst().editable()).isTrue();
        assertThat(response.totalElements()).isEqualTo(1);
        verifyNoInteractions(imageRepository);
    }

    static Stream<AdminProductRequest> invalidRequests() {
        AdminProductRequest base = new AdminProductRequest(1L, "상품", "설명", 100, null, "ON_SALE", 0, "https://example.com/a.jpg", List.of(), 0);
        return Stream.of(
                new AdminProductRequest(1L, " ", "", 100, null, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "가".repeat(101), "", 100, null, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "가".repeat(10001), 100, null, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 0, null, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, 101, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, -1, "ON_SALE", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "BAD", 0, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", -1, base.thumbnailUrl(), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, "javascript:alert(1)", List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, "https:/a.jpg", List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, "https://example.com/" + "a".repeat(500), List.of(), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, base.thumbnailUrl(), java.util.Collections.nCopies(21, base.thumbnailUrl()), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, base.thumbnailUrl(), List.of("bad"), 0),
                new AdminProductRequest(1L, "상품", "", 100, null, "ON_SALE", 0, base.thumbnailUrl(), null, 0));
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void 잘못된_입력은_저장전에_거부한다(AdminProductRequest request) {
        assertThatThrownBy(() -> service.create(request)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(productRepository, optionRepository, imageRepository);
    }
}
