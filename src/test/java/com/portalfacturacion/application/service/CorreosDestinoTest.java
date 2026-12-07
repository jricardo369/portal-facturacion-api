package com.portalfacturacion.application.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorreosDestinoTest {

  @Test
  void parse_aceptaCorreosSeparadosPorComaYLosNormaliza() {
    assertThat(CorreosDestino.parse(" uno@correo.com, dos@correo.com ,uno@correo.com "))
        .containsExactly("uno@correo.com", "dos@correo.com");
  }

  @Test
  void parse_rechazaCorreoInvalido() {
    assertThatThrownBy(() -> CorreosDestino.parse("uno@correo.com, invalido"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("invalido");
  }

  @Test
  void parse_rechazaListaVacia() {
    assertThatThrownBy(() -> CorreosDestino.parse(" , "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("obligatorio");
  }

  @Test
  void parse_rechazaMasDeDiezDestinatarios() {
    String correos = java.util.stream.IntStream.rangeClosed(1, 11)
        .mapToObj(i -> "correo" + i + "@ejemplo.com")
        .collect(java.util.stream.Collectors.joining(","));

    assertThatThrownBy(() -> CorreosDestino.parse(correos))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("10");
  }

  @Test
  void primero_devuelveElPrimerCorreoNoDuplicado() {
    assertThat(CorreosDestino.primero(" primero@correo.com, segundo@correo.com "))
        .isEqualTo("primero@correo.com");
  }
}
