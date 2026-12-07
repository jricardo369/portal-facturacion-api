package com.portalfacturacion.application.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TicketsReferenciaTest {

  @Test
  void parse_aceptaTicketsSeparadosPorComaYLosNormaliza() {
    assertThat(TicketsReferencia.parse(" 60678, 60671 ,60678 "))
        .containsExactly("60678", "60671");
  }

  @Test
  void parse_rechazaTicketInvalido() {
    assertThatThrownBy(() -> TicketsReferencia.parse("60678, 60 671"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("invalido");
  }

  @Test
  void parse_rechazaListaVacia() {
    assertThatThrownBy(() -> TicketsReferencia.parse(" , "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("obligatorio");
  }

  @Test
  void parse_rechazaMasDelMaximoDeTickets() {
    String tickets = java.util.stream.IntStream.rangeClosed(1, TicketsReferencia.MAX_TICKETS + 1)
        .mapToObj(i -> "T-" + i)
        .collect(java.util.stream.Collectors.joining(","));

    assertThatThrownBy(() -> TicketsReferencia.parse(tickets))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(String.valueOf(TicketsReferencia.MAX_TICKETS));
  }

  @Test
  void primero_devuelveElPrimerTicketNoDuplicado() {
    assertThat(TicketsReferencia.primero(" 60678, 60671 "))
        .isEqualTo("60678");
  }
}
