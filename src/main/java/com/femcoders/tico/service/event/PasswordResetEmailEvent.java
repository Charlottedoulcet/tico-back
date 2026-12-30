package com.femcoders.tico.service.event;

public record PasswordResetEmailEvent(Long userId, String toEmail, String userName, String code) {
}
