package com.portalfacturacion.application.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class CorreosDestino {

  public static final int MAX_DESTINATARIOS = 10;
  private static final int MAX_LONGITUD_CORREO = 150;
  private static final Pattern CORREO = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

  private CorreosDestino() {
  }

  public static List<String> parse(String valor) {
    if (valor == null || valor.isBlank()) {
      throw new IllegalArgumentException("El correo electronico es obligatorio");
    }
    Map<String, String> unicos = new LinkedHashMap<>();
    for (String parte : valor.split(",")) {
      String correo = parte.trim();
      if (correo.isEmpty()) {
        continue;
      }
      if (correo.length() > MAX_LONGITUD_CORREO) {
        throw new IllegalArgumentException(
            "El correo electronico no puede exceder " + MAX_LONGITUD_CORREO + " caracteres");
      }
      if (!CORREO.matcher(correo).matches()) {
        throw new IllegalArgumentException("Correo electronico invalido: " + correo);
      }
      unicos.putIfAbsent(correo.toLowerCase(Locale.ROOT), correo);
    }
    if (unicos.isEmpty()) {
      throw new IllegalArgumentException("El correo electronico es obligatorio");
    }
    if (unicos.size() > MAX_DESTINATARIOS) {
      throw new IllegalArgumentException(
          "Solo se permiten hasta " + MAX_DESTINATARIOS + " correos por envio");
    }
    return List.copyOf(unicos.values());
  }

  public static String primero(String valor) {
    return parse(valor).get(0);
  }
}
