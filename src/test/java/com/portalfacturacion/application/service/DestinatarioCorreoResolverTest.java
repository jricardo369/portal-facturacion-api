package com.portalfacturacion.application.service;

import com.portalfacturacion.application.port.out.persistence.ConfiguracionPort;
import com.portalfacturacion.domain.model.Configuracion;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DestinatarioCorreoResolverTest {

  private final ConfiguracionPort port = mock(ConfiguracionPort.class);
  private final DestinatarioCorreoResolver resolver = new DestinatarioCorreoResolver(port);

  @Test
  void usaValorActivo() {
    when(port.findByClave("correo_dudas_aclaraciones")).thenReturn(Optional.of(
        new Configuracion(1L, "correo_dudas_aclaraciones", "admin@x.com", "", true, null, null)));
    assertEquals("admin@x.com", resolver.resolver());
  }

  @Test
  void usaDefaultSiNoExiste() {
    when(port.findByClave("correo_dudas_aclaraciones")).thenReturn(Optional.empty());
    assertEquals(DestinatarioCorreoResolver.CORREO_DEFECTO, resolver.resolver());
  }

  @Test
  void usaDefaultSiEstaInactivoOVacio() {
    when(port.findByClave("correo_dudas_aclaraciones")).thenReturn(Optional.of(
        new Configuracion(1L, "correo_dudas_aclaraciones", "  ", "", false, null, null)));
    assertEquals(DestinatarioCorreoResolver.CORREO_DEFECTO, resolver.resolver());
  }
}
