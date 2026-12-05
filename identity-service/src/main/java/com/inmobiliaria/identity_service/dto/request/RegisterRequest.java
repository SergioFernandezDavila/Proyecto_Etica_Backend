package com.inmobiliaria.identity_service.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import java.time.LocalDate;

public record RegisterRequest(
    @NotBlank(message = "El nombre es obligatorio") String firstName,
    @NotBlank(message = "El apellido es obligatorio") String lastName,
    @NotBlank(message = "El correo electrónico es obligatorio")
        @Email(message = "El correo electrónico no tiene un formato válido")
        String email,
    @NotBlank(message = "La contraseña es obligatoria") String password,
    @NotBlank(message = "El teléfono es obligatorio") String phone,
    @NotNull(message = "La fecha de nacimiento es obligatoria")
        @Past(message = "La fecha de nacimiento debe ser una fecha pasada")
        LocalDate birthDate,
    String recaptchaToken) {}
