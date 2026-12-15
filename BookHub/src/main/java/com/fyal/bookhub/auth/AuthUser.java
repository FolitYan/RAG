package com.fyal.bookhub.auth;

import java.io.Serializable;

public record AuthUser(long id, String email) implements Serializable {
}