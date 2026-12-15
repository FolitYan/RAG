package com.fyal.bookhub.auth;

public interface AuthApi {

    long findOrCreateTelegramUser(long telegramId);
}