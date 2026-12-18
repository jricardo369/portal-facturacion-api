package com.portalfacturacion.application.service;

import com.portalfacturacion.application.port.in.factura.EnviarFacturaUseCase;
import com.portalfacturacion.application.port.out.facturapi.FacturapiTimbradoPort;
import com.portalfacturacion.application.port.out.persistence.FacturaRepositoryPort;
import com.portalfacturacion.application.port.out.notification.CorreoPort;
import com.portalfacturacion.domain.exception.FacturaNoEncontradaException;
import com.portalfacturacion.domain.model.Factura;
import java.io.File;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class EnvioFacturaService implements EnviarFacturaUseCase {

  private static final Logger log = LoggerFactory.getLogger(EnvioFacturaService.class);

  private final FacturaRepositoryPort facturaRepo;
  private final PlantillaCorreoService plantillas;
  private final CorreoPort correo;
  private final FacturapiTimbradoPort facturapi;

  public EnvioFacturaService(FacturaRepositoryPort facturaRepo,
                                PlantillaCorreoService plantillas,
                                CorreoPort correo,
                                FacturapiTimbradoPort facturapi) {
    this.facturaRepo = facturaRepo;
    this.plantillas = plantillas;
    this.correo = correo;
    this.facturapi = facturapi;
  }

  @Override
  public CorreoPreparado enviarFactura(String correoElectronico, String numeroTicket) {
    List<String> tickets = ticketsPermitidos(numeroTicket);
    Factura factura = buscarFactura(tickets)
        .orElseThrow(() -> new FacturaNoEncontradaException(
          "No se encontro ninguna factura asociada al ticket: " + numeroTicket));
    CorreoPreparado preparado = construirCorreo(factura);
    List<String> destinatarios = CorreosDestino.parse(correoElectronico);
    enviar(destinatarios, preparado, factura);
    log.info("Correo encolado a: {} con el asunto: {}", destinatarios, preparado.asunto());
    return preparado;
  }

  @Override
  public CorreoPreparado reenviarFactura(String correoElectronico, String numeroTicket,
      String fecha, BigDecimal total) {
    List<String> tickets = ticketsPermitidos(numeroTicket);
    Factura factura = buscarFactura(tickets)
        .orElseThrow(() -> {
          log.warn("No se reenvia correo: la factura con los datos proporcionados no fue encontrada: {}", numeroTicket);
          return new FacturaNoEncontradaException(
            "Factura no encontrada con los datos ingresados");
        });
    if (!coincide(factura, fecha, total)) {
      log.warn("No se reenvia correo: la factura no coincide con los datos proporcionados: {}", numeroTicket);
      throw new FacturaNoEncontradaException("Factura no encontrada con los datos ingresados");
    }
    // El correo solo se envia si la factura fue encontrada.
    List<String> destinatarios = CorreosDestino.parse(correoElectronico);
    CorreoPreparado preparado = construirCorreo(factura);
    enviar(destinatarios, preparado, factura);
    log.info("Correo reenviado encolado a: {} con el asunto: {}", destinatarios, preparado.asunto());
    return preparado;
  }

  private List<String> ticketsPermitidos(String numeroTicket) {
    List<String> tickets = TicketsReferencia.parse(numeroTicket);
    if (tickets.size() > 1 && !esAdmin()) {
      throw new AccessDeniedException(
          "Solo los administradores pueden enviar comprobantes con varios tickets");
    }
    return tickets;
  }

  private Optional<Factura> buscarFactura(List<String> tickets) {
    for (String ticket : tickets) {
      Optional<Factura> encontrada = facturaRepo.findByNoTicket(ticket);
      if (encontrada.isPresent()) {
        return encontrada;
      }
    }
    return Optional.empty();
  }

  private boolean esAdmin() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getAuthorities().stream()
        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
  }

  private CorreoPreparado construirCorreo(Factura factura) {
    return plantillas.construirCorreo("correo_factura.html",
      "titulo=" + "Facturación Oso Despierto",
      "folio=" + factura.getFolio(),
      "total=" + (factura.getTotal() != null ? factura.getTotal().toPlainString() : "0.00"),
      "cliente=" + (factura.getCliente() != null ? factura.getCliente() : "Sin nombre"));
  }

  private void enviar(List<String> destinatarios, CorreoPreparado preparado, Factura factura) {
    List<File> adjuntos = adjuntarXmlYPdf(factura);
    for (String destinatario : destinatarios) {
      if (adjuntos.isEmpty()) {
        correo.enviarTextoPlano(destinatario, preparado.asunto(), preparado.contenido());
      } else {
        correo.enviarTextoPlanoConAdjuntos(destinatario, preparado.asunto(),
            preparado.contenido(), adjuntos);
      }
    }
  }

  private List<File> adjuntarXmlYPdf(Factura factura) {
    List<File> adjuntos = new ArrayList<>();
    if (factura.getFacturapiId() == null || factura.getFacturapiId().isBlank()) {
      log.warn("La factura {} no tiene comprobante timbrado en Facturapi; se omite el envio de XML y PDF",
          factura.getUuid());
      return adjuntos;
    }
    String noTicket = factura.getTickets().isEmpty() ? "" : factura.getTickets().get(0).getNumeroTicket();
    String base = factura.getUuid() != null && !factura.getUuid().isBlank()
        ? factura.getUuid() : noTicket;
    agregarAdjunto(adjuntos, base + ".xml",
        () -> facturapi.obtenerXml(factura.getFacturapiId()));
    agregarAdjunto(adjuntos, base + ".pdf",
        () -> facturapi.obtenerPdf(factura.getFacturapiId()));
    return adjuntos;
  }

  private boolean coincide(Factura factura, String fecha, BigDecimal total) {
    if (fecha != null && !fecha.isBlank()) {
      LocalDate esperada;
      try {
        esperada = LocalDate.parse(fecha.trim());
      } catch (DateTimeParseException ex) {
        try {
          esperada = Instant.parse(fecha.trim()).atZone(ZoneId.of("America/Mexico_City")).toLocalDate();
        } catch (DateTimeParseException ex2) {
          return false;
        }
      }
      Instant referencia = factura.getFecha();
      if (referencia != null) {
        LocalDate fechaFactura = referencia.atZone(ZoneId.of("America/Mexico_City")).toLocalDate();
        LocalDate fechaUtc = referencia.atZone(ZoneId.of("UTC")).toLocalDate();
        if (!fechaFactura.equals(esperada) && !fechaUtc.equals(esperada)) {
          return false;
        }
      }
    }
    if (total != null) {
      BigDecimal totalFactura = factura.getTotal();
      if (totalFactura == null) {
        return false;
      }
      BigDecimal diferencia = totalFactura.subtract(total).abs();
      if (diferencia.compareTo(new BigDecimal("0.01")) > 0) {
        return false;
      }
    }
    return true;
  }

  private void agregarAdjunto(List<File> adjuntos, String nombre, java.util.function.Supplier<byte[]> contenido) {
    try {
      byte[] bytes = contenido.get();
      if (bytes == null || bytes.length == 0) {
        return;
      }
      File archivo = File.createTempFile("cfdi-", "-" + nombre);
      archivo.deleteOnExit();
      Files.write(archivo.toPath(), bytes);
      adjuntos.add(archivo);
    } catch (IOException | RuntimeException ex) {
      log.warn("No fue posible preparar el adjunto {}: {}", nombre, ex.getMessage());
    }
  }
}
