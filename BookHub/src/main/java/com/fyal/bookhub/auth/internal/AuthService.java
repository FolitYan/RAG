package com.fyal.bookhub.auth.internal;

import com.fyal.bookhub.auth.AuthApi;
import com.fyal.bookhub.auth.AuthUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
class AuthService implements AuthApi {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String dummyHash;

    AuthService(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    AuthUser register(String email, String password) {
        String normalized = normalize(email);
        try {
            UserEntity saved = users.saveAndFlush(
                    new UserEntity(null, normalized, encoder.encode(password), null));
            return new AuthUser(saved.getId(), normalized);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Пользователь с таким email уже есть");
        }
    }

    AuthUser authenticate(String email, String password) {
        UserEntity user = users.findByEmail(normalize(email)).orElse(null);
        String hash = (user == null || user.getPasswordHash() == null) ? dummyHash : user.getPasswordHash();
        boolean matches = encoder.matches(password, hash);
        if (user == null || user.getPasswordHash() == null || !matches) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Неверный email или пароль");
        }
        return new AuthUser(user.getId(), user.getEmail());
    }

    @Override
    public long findOrCreateTelegramUser(long telegramId) {
        UserEntity user = users.findByTelegramId(telegramId).orElseGet(() -> {
            try {
                return users.saveAndFlush(new UserEntity(null, null, null, telegramId));
            } catch (DataIntegrityViolationException e) {
                return users.findByTelegramId(telegramId).orElseThrow();
            }
        });
        return user.getId();
    }

    private String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}