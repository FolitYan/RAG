package com.fyal.bookhub.catalog;

import com.fyal.bookhub.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile")
class ProfileController {

    private final CatalogService service;

    ProfileController(CatalogService service) {
        this.service = service;
    }

    @GetMapping
    ProfileDto profile(@AuthenticationPrincipal AuthUser user) {
        return service.profile(user.id(), user.email());
    }
}
