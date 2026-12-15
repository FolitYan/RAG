package com.fyal.bookhub.auth.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "telegram_id")
    private Long telegramId;

    protected UserEntity() {
    }

    UserEntity(Long id, String email, String passwordHash, Long telegramId) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.telegramId = telegramId;
    }

    Long getId() {
        return id;
    }

    String getEmail() {
        return email;
    }

    String getPasswordHash() {
        return passwordHash;
    }
}