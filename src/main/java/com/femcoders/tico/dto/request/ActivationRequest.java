package com.femcoders.tico.dto.request;

import com.femcoders.tico.exception.MaxUtf8Bytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ActivationRequest(

        @NotBlank(message = "Se requiere correo electrónico")
        String email,

        @NotBlank(message = "Se requiere el código") @Size(min = 6, max = 6, message = "El código debe tener 6 caracteres")
        String code,

        @NotBlank(message = "Se requiere la contraseña") @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres") @MaxUtf8Bytes
        String password,

        @NotBlank(message = "Se requiere confirmar la contraseña")
        String confirmPassword) {

}
