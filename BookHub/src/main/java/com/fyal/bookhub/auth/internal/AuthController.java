package com.fyal.bookhub.auth.internal;

import com.fyal.bookhub.auth.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    record RegisterRequest(@NotBlank @Email @Size(max = 255) String email,
                           @NotBlank @Size(min = 8, max = 72) String password) {
    }

    record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    private final AuthService service;
    private final SecurityContextRepository contextRepository;

    AuthController(AuthService service, SecurityContextRepository contextRepository) {
        this.service = service;
        this.contextRepository = contextRepository;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AuthUser register(@Valid @RequestBody RegisterRequest body,
                      HttpServletRequest request, HttpServletResponse response) {
        AuthUser user = service.register(body.email(), body.password());
        startSession(user, request, response);
        return user;
    }

    @PostMapping("/login")
    AuthUser login(@Valid @RequestBody LoginRequest body,
                   HttpServletRequest request, HttpServletResponse response) {
        AuthUser user = service.authenticate(body.email(), body.password());
        startSession(user, request, response);
        return user;
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    @GetMapping("/me")
    AuthUser me(@AuthenticationPrincipal AuthUser user) {
        return user;
    }

    private void startSession(AuthUser user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }
}