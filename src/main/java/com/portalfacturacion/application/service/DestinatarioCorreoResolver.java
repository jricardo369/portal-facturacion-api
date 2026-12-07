package com.portalfacturacion.application.service;

import com.portalfacturacion.application.port.out.persistence.ConfiguracionPort;
import com.portalfacturacion.domain.model.Configuracion;
import org.springframework.stereotype.Service;

@Service
public class DestinatarioCorreoResolver {

  public static final String CLAVE_CORREO_DUDAS = "correo_dudas_aclaraciones";
  public static final String CORREO_DEFECTO = "osodespiertocoffee@gmail.com";

  private final ConfiguracionPort configuracionPort;

  public DestinatarioCorreoResolver(ConfiguracionPort configuracionPort) {
    this.configuracionPort = configuracionPort;
  }

  public String resolver() {
    return configuracionPort.findByClave(CLAVE_CORREO_DUDAS)
        .filter(c -> c.activo() == null || c.activo())
        .map(Configuracion::valor)
        .filter(v -> v != null && !v.isBlank())
        .orElse(CORREO_DEFECTO);
  }
}
