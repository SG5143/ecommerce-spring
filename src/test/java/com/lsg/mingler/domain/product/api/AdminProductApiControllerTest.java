package com.lsg.mingler.domain.product.api;

import com.lsg.mingler.domain.product.dto.AdminProductPage;
import com.lsg.mingler.domain.product.service.AdminProductService;
import com.lsg.mingler.domain.product.service.CategoryService;
import com.lsg.mingler.global.config.SecurityConfig;
import com.lsg.mingler.global.error.ConflictException;
import com.lsg.mingler.global.error.ResourceNotFoundException;
import com.lsg.mingler.global.jwt.AdminAccessTokenCookie;
import com.lsg.mingler.global.jwt.JwtTokenProvider;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminProductApiController.class)
@Import(SecurityConfig.class)
class AdminProductApiControllerTest {
    private static final String BASE = "/api/v1/admin/products";
    private static final String BODY = """
            {"categoryId":1,"name":"상품","price":1000,"status":"ON_SALE","stockQuantity":10,
             "thumbnailUrl":"https://example.com/image.jpg","imageUrls":[],"expectedStockQuantity":10}
            """;
    @Autowired private MockMvc mvc;
    @MockitoBean private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private AdminProductService service;
    @MockitoBean private CategoryService categoryService;

    private void token(String role) {
        when(jwtTokenProvider.validate("token")).thenReturn(true);
        when(jwtTokenProvider.getMemberId("token")).thenReturn(1L);
        when(jwtTokenProvider.getRole("token")).thenReturn(role);
    }

    @Test
    void 미인증과_관리자쿠키만으로는_모든_API에_접근할_수_없다() throws Exception {
        for (var request : List.of(get(BASE), get(BASE + "/1"), post(BASE), put(BASE + "/1"), delete(BASE + "/1"))) {
            mvc.perform(request).andExpect(status().isUnauthorized());
            mvc.perform(request.cookie(new Cookie(AdminAccessTokenCookie.NAME, "token")))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service);
    }

    @Test
    void 일반회원은_조회와_변경이_403이다() throws Exception {
        token("USER");
        for (var request : List.of(get(BASE), get(BASE + "/1"), post(BASE), put(BASE + "/1"), delete(BASE + "/1"))) {
            mvc.perform(request.header("Authorization", "Bearer token")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void 관리자는_조회_등록_수정_숨김을_수행한다() throws Exception {
        token("ADMIN");
        when(service.list("", null, 0)).thenReturn(new AdminProductPage(List.of(), 0, 20, 0, 0));
        when(service.create(any())).thenReturn(1L);
        when(service.update(eq(1L), any())).thenReturn(1L);

        mvc.perform(get(BASE).header("Authorization", "Bearer token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
        mvc.perform(post(BASE).header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated()).andExpect(header().string("Location", BASE + "/1"))
                .andExpect(jsonPath("$.id").value(1));
        mvc.perform(put(BASE + "/1").header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));
        mvc.perform(delete(BASE + "/1").header("Authorization", "Bearer token")).andExpect(status().isNoContent());
        verify(service).hide(1L);
    }

    @Test
    void 검증_실패와_미존재와_충돌은_공통_오류응답이다() throws Exception {
        token("ADMIN");
        when(service.create(any())).thenThrow(new IllegalArgumentException("입력 오류"));
        when(service.detail(9L)).thenThrow(new ResourceNotFoundException("상품 없음"));
        when(service.update(eq(1L), any())).thenThrow(new ConflictException("재고 변경"));

        mvc.perform(post(BASE).header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("입력 오류"));
        mvc.perform(get(BASE + "/9").header("Authorization", "Bearer token"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("상품 없음"));
        mvc.perform(put(BASE + "/1").header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("재고 변경"));
    }
    @Test
    void 숫자가_아닌_페이지와_상품ID는_400이다() throws Exception {
        token("ADMIN");
        mvc.perform(get(BASE).param("page", "bad").header("Authorization", "Bearer token"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        mvc.perform(get(BASE + "/bad").header("Authorization", "Bearer token"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
