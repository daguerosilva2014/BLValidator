package com.blvalidator.auth;

public record AuthSession(String token, AccountInfo account) {
}
