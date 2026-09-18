package com.lsg.mingler.web;

import com.lsg.mingler.domain.member.service.MemberService;
import com.lsg.mingler.domain.product.dao.CategoryRepository;
import org.springframework.web.bind.annotation.PathVariable;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
public class AdminViewController {

    private final MemberService memberService;
    private final CategoryRepository categoryRepository;

    @GetMapping("/admin")
    public String dashboard(@AuthenticationPrincipal Long memberId, Model model) {
        model.addAttribute("adminName", memberService.getName(memberId));
        return "admin/dashboard";
    }

    @GetMapping("/admin/products")
    public String products(@AuthenticationPrincipal Long memberId, Model model) {
        model.addAttribute("adminName", memberService.getName(memberId));
        return "admin/products";
    }

    @GetMapping("/admin/products/new")
    public String newProduct(@AuthenticationPrincipal Long memberId, Model model) {
        prepareForm(memberId, model);
        return "admin/product-form";
    }

    @GetMapping("/admin/products/{id}/edit")
    public String editProduct(@PathVariable Long id, @AuthenticationPrincipal Long memberId, Model model) {
        prepareForm(memberId, model);
        model.addAttribute("productId", id);
        return "admin/product-form";
    }

    private void prepareForm(Long memberId, Model model) {
        model.addAttribute("adminName", memberService.getName(memberId));
        model.addAttribute("categories", categoryRepository.findAllByIsActiveTrueOrderByDisplayOrderAscIdAsc());
    }
}
