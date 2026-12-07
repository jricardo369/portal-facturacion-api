package com.portalfacturacion.adapter.out.persistence.mysql.repository;

import com.portalfacturacion.adapter.out.persistence.mysql.entity.FacturaEntity;
import com.portalfacturacion.adapter.out.persistence.mysql.entity.TicketFacturaEntity;
import com.portalfacturacion.domain.model.Factura;
import com.portalfacturacion.domain.model.Ticket;
import com.portalfacturacion.domain.model.TicketPago;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FacturaRepositoryAdapterTest {

  @Mock FacturaJpaRepository facturaJpaRepository;
  @Mock TicketFacturaJpaRepository ticketFacturaJpaRepository;
  @InjectMocks FacturaRepositoryAdapter adapter;

  private Ticket ticket(List<TicketPago> pagos) {
    return new Ticket("T-1", new BigDecimal("100.00"), new BigDecimal("100.00"), null,
        "CLOSED", "EAT-IN", null, null, "Cliente", null, null, true, List.of(), pagos);
  }

  @Test
  void guardarTicketsFactura_conUnPago_guardaFormaPago() {
    adapter.guardarTicketsFactura(1L,
        List.of(ticket(List.of(new TicketPago("20", "Efectivo", new BigDecimal("100.00"))))));

    ArgumentCaptor<TicketFacturaEntity> captor = ArgumentCaptor.forClass(TicketFacturaEntity.class);
    verify(ticketFacturaJpaRepository).save(captor.capture());
    assertThat(captor.getValue().getFormaPago()).isEqualTo("Efectivo");
  }

  @Test
  void guardarTicketsFactura_variosPagos_uneMetodosDistintos() {
    adapter.guardarTicketsFactura(1L, List.of(ticket(List.of(
        new TicketPago("20", "Efectivo", new BigDecimal("50.00")),
        new TicketPago("21", "Tarjeta", new BigDecimal("50.00")),
        new TicketPago("22", "Efectivo", new BigDecimal("0.00"))))));

    ArgumentCaptor<TicketFacturaEntity> captor = ArgumentCaptor.forClass(TicketFacturaEntity.class);
    verify(ticketFacturaJpaRepository).save(captor.capture());
    assertThat(captor.getValue().getFormaPago()).isEqualTo("Efectivo + Tarjeta");
  }

  @Test
  void guardarTicketsFactura_sinPagos_guardaFormaPagoNula() {
    adapter.guardarTicketsFactura(1L, List.of(ticket(List.of())));

    ArgumentCaptor<TicketFacturaEntity> captor = ArgumentCaptor.forClass(TicketFacturaEntity.class);
    verify(ticketFacturaJpaRepository).save(captor.capture());
    assertThat(captor.getValue().getFormaPago()).isNull();
  }

  @Test
  void findConFiltros_mapeaFormaPago() {
    FacturaEntity factura = new FacturaEntity();
    factura.setIdFactura(1L);
    factura.setFolio("F-1");
    factura.setFecha(Instant.now());
    factura.setSubtotal(BigDecimal.ZERO);
    factura.setImpuesto(BigDecimal.ZERO);
    factura.setTotal(BigDecimal.ZERO);
    factura.setEstatus("VIGENTE");
    Page<FacturaEntity> page = new PageImpl<>(List.of(factura));

    TicketFacturaEntity ticket = new TicketFacturaEntity();
    ticket.setFormaPago("Efectivo");
    when(facturaJpaRepository.findAll(any(Specification.class), any(PageRequest.class))).thenReturn(page);
    when(ticketFacturaJpaRepository.findByIdFactura(1L)).thenReturn(List.of(ticket));

    Factura resultado = adapter.findConFiltros(null, null, null, null, null, null, null, null, null, 0, 10, null)
        .content().get(0);

    assertThat(resultado.getTickets().get(0).getFormaPago()).isEqualTo("Efectivo");
  }
}
