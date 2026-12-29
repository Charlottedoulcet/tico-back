package com.femcoders.tico.service.event;

public record ActivationEmailEvent(Long userId, String toEmail, String userName, String code) {
}
