package com.portalfacturacion.application.service;

import com.portalfacturacion.domain.model.Ticket;

public final class TicketPagoValidator {

  private TicketPagoValidator() {
  }

  public static void validar(Ticket ticket) {
    if (ticket == null) {
      throw new IllegalArgumentException("Los datos del ticket son obligatorios");
    }
    if (ticket.getTipoPago() == null) {
      throw new IllegalArgumentException("El ticket " + ticket.getNumeroTicket()
          + " no tiene metodo de pago; no es posible facturarlo");
    }
  }
}
