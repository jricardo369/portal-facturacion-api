package com.portalfacturacion.application.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

public final class TicketsReferencia {

  public static final int MAX_TICKETS = 20;
  private static final int MAX_LONGITUD_TICKET = 30;
  private static final Pattern TICKET = Pattern.compile("^[A-Za-z0-9\\-]{1,30}$");

  private TicketsReferencia() {
  }

  public static List<String> parse(String valor) {
    if (valor == null || valor.isBlank()) {
      throw new IllegalArgumentException("El numero de ticket es obligatorio");
    }
    LinkedHashSet<String> unicos = new LinkedHashSet<>();
    for (String parte : valor.split(",")) {
      String ticket = parte.trim();
      if (ticket.isEmpty()) {
        continue;
      }
      if (ticket.length() > MAX_LONGITUD_TICKET) {
        throw new IllegalArgumentException(
            "El numero de ticket no puede exceder " + MAX_LONGITUD_TICKET + " caracteres");
      }
      if (!TICKET.matcher(ticket).matches()) {
        throw new IllegalArgumentException("Formato de ticket invalido: " + ticket);
      }
      unicos.add(ticket);
    }
    if (unicos.isEmpty()) {
      throw new IllegalArgumentException("El numero de ticket es obligatorio");
    }
    if (unicos.size() > MAX_TICKETS) {
      throw new IllegalArgumentException(
          "Solo se permiten hasta " + MAX_TICKETS + " tickets por envio");
    }
    return List.copyOf(unicos);
  }

  public static String primero(String valor) {
    return parse(valor).get(0);
  }
}
