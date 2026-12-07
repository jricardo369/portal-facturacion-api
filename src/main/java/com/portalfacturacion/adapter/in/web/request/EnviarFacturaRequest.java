package com.portalfacturacion.adapter.in.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EnviarFacturaRequest(
    @NotBlank @Size(max = 2000) String correoElectronico,
    @NotBlank @Size(max = 2000)
    @Pattern(regexp = "^[A-Za-z0-9\\-,\\s]+$", message = "Formato de ticket invalido")
    String numeroTicket) {
}
