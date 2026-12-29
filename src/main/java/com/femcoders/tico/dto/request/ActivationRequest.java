package com.femcoders.tico.dto.request;

import com.femcoders.tico.exception.MaxUtf8Bytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ActivationRequest(

        @NotBlank
        String email,

        @NotBlank @Size(min = 6, max = 6)
        String code,

        @NotBlank @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres") @MaxUtf8Bytes
        String password,

        @NotBlank
        String confirmPassword) {

}
