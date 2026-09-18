package com.lsg.mingler.domain.product.api;

import com.lsg.mingler.domain.product.dto.AdminProductPage;
import com.lsg.mingler.domain.product.dto.AdminProductRequest;
import com.lsg.mingler.domain.product.dto.AdminProductResponse;
import com.lsg.mingler.domain.product.dto.AdminProductSaved;
import com.lsg.mingler.domain.product.service.AdminProductService;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/products")
public class AdminProductApiController {
    private final AdminProductService service;

    @GetMapping
    public AdminProductPage list(@RequestParam(defaultValue = "") String keyword,
                                 @RequestParam(required = false) String status,
                                 @RequestParam(defaultValue = "0") int page) {
        return service.list(keyword, status, page);
    }

    @GetMapping("/{id}")
    public AdminProductResponse detail(@PathVariable Long id) {
        return service.detail(id);
    }

    @PostMapping
    public ResponseEntity<AdminProductSaved> create(@RequestBody AdminProductRequest request) {
        Long id = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + id)).body(new AdminProductSaved(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<AdminProductSaved> update(@PathVariable Long id, @RequestBody AdminProductRequest request) {
        return ResponseEntity.ok(new AdminProductSaved(service.update(id, request)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> hide(@PathVariable Long id) {
        service.hide(id);
        return ResponseEntity.noContent().build();
    }
}
