package com.portalfacturacion.adapter.in.web.request;

import java.math.BigDecimal;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ReenviarFacturaRequest(
    @NotBlank @Size(max = 2000) String correoElectronico,
    @NotBlank @Size(max = 2000)
    @Pattern(regexp = "^[A-Za-z0-9\\-,\\s]+$", message = "Formato de ticket invalido")
    String numeroTicket,
    String fecha,
    BigDecimal total) {
}