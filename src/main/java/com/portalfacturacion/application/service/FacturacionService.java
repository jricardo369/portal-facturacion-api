package com.portalfacturacion.application.service;

import com.portalfacturacion.application.port.out.facturapi.FacturapiTimbradoPort;
import com.portalfacturacion.configuration.FacturapiProperties;
import com.portalfacturacion.domain.exception.ClienteNoEncontradoException;
import com.portalfacturacion.domain.exception.FacturaDuplicadaException;
import com.portalfacturacion.domain.exception.FacturaNoEncontradaException;
import com.portalfacturacion.domain.exception.TicketNoEncontradoException;
import com.portalfacturacion.domain.exception.TimbradoFallidoException;
import com.portalfacturacion.domain.model.Cliente;
import com.portalfacturacion.domain.model.DatosFactura;
import com.portalfacturacion.domain.model.Factura;
import com.portalfacturacion.domain.model.FacturaTimbrada;
import com.portalfacturacion.domain.model.ItemSolicitudTimbrado;
import com.portalfacturacion.domain.model.ResultadoCancelacion;
import com.portalfacturacion.domain.model.SolicitudTimbrado;
import com.portalfacturacion.domain.model.Ticket;
import com.portalfacturacion.domain.model.TicketItem;
import com.portalfacturacion.domain.model.TicketPago;
import com.portalfacturacion.application.port.out.notification.CorreoPort;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class FacturacionService {

  private static final Logger log = LoggerFactory.getLogger(FacturacionService.class);

  private static final Pattern RFC_PATTERN = Pattern.compile("^[A-ZÑ&]{3,4}\\d{6}[A-Z0-9]{3}$");

  private final TicketService ticketService;
  private final ClienteService clienteService;
  private final FacturaService facturaService;
  private final PlantillaCorreoService plantillas;
  private final CorreoPort correo;
  private final FacturapiTimbradoPort facturapi;
  private final FacturapiProperties propiedades;

  public FacturacionService(TicketService ticketService, ClienteService clienteService,
                              FacturaService facturaService, PlantillaCorreoService plantillas,
                              CorreoPort correo, FacturapiTimbradoPort facturapi,
                              FacturapiProperties propiedades) {
    this.ticketService = ticketService;
    this.clienteService = clienteService;
    this.facturaService = facturaService;
    this.plantillas = plantillas;
    this.correo = correo;
    this.facturapi = facturapi;
    this.propiedades = propiedades;
  }

  public DatosFactura obtenerDatosFactura(String rfc, String numeroTicket) {
    return obtenerDatosFactura(rfc, numeroTicket, null, null);
  }

  public DatosFactura obtenerDatosFactura(String rfc, String numeroTicket,
                                          String fecha, BigDecimal total) {
    if (numeroTicket == null || numeroTicket.isBlank()) {
      throw new IllegalArgumentException("El numero de ticket es obligatorio");
    }
    String noTicket = numeroTicket.trim();
    if (facturaService.existePorNoTicket(noTicket)) {
      throw new FacturaDuplicadaException("El ticket " + noTicket + " ya ha sido facturado");
    }
    Ticket ticket = ticketService.obtenerTicket(noTicket);
    validarFechaContraTicket(ticket, fecha);
    validarTotalContraTicket(ticket, total);
    Cliente cliente = null;
    if (rfc != null && !rfc.isBlank()) {
      try {
        cliente = clienteService.obtenerPorRfc(rfc.trim());
      } catch (ClienteNoEncontradoException ignored) {
        cliente = null;
      }
    }
    return new DatosFactura(ticket, cliente);
  }

  private void validarFechaContraTicket(Ticket ticket, String fecha) {
    if (fecha == null || fecha.isBlank()) {
      return;
    }
    LocalDate esperada = parsearFecha(fecha.trim());
    Instant referencia = ticket.getFechaCierre() != null
        ? ticket.getFechaCierre() : ticket.getFechaEmision();
    if (referencia == null) {
      return;
    }
    ZoneId zona = ZoneId.of("America/Mexico_City");
    LocalDate fechaTicket = referencia.atZone(zona).toLocalDate();
    if (!fechaTicket.equals(esperada)
        && !referencia.atZone(ZoneId.of("UTC")).toLocalDate().equals(esperada)) {
      throw new TicketNoEncontradoException(
          "No se encontró el ticket con la información capturada");
    }
  }

  private LocalDate parsearFecha(String fecha) {
    try {
      return LocalDate.parse(fecha);
    } catch (DateTimeParseException ex) {
      try {
        return Instant.parse(fecha).atZone(ZoneId.of("America/Mexico_City")).toLocalDate();
      } catch (DateTimeParseException ex2) {
        throw new IllegalArgumentException("La fecha debe tener formato yyyy-MM-dd");
      }
    }
  }

  private void validarTotalContraTicket(Ticket ticket, BigDecimal total) {
    if (total == null) {
      return;
    }
    BigDecimal totalTicket = ticket.getTotal();
    if (totalTicket == null) {
      throw new TicketNoEncontradoException(
          //"No se encontró el ticket con el total capturado");
          "No se encontro la factura con los datos proporcionados");
    }
    BigDecimal diferencia = totalTicket.subtract(total).abs();
    if (diferencia.compareTo(new BigDecimal("0.01")) > 0) {
      throw new TicketNoEncontradoException(
          "No se encontro la factura con los datos proporcionados");
    }
  }

  @Transactional(readOnly = true)
  public Factura obtenerFacturaPorTicket(String numeroTicket) {
    if (numeroTicket == null || numeroTicket.isBlank()) {
      throw new IllegalArgumentException("El numero de ticket es obligatorio");
    }
    return facturaService.obtenerPorNoTicket(TicketsReferencia.primero(numeroTicket));
  }

  @Transactional(readOnly = true)
  public DatosFactura buscarFacturaPorFiltro(String filtro) {
    if (filtro == null || filtro.isBlank()) {
      throw new IllegalArgumentException("El filtro es obligatorio");
    }
    String valor = filtro.trim();
    Factura factura;
    try {
      factura = facturaService.obtenerPorNoTicket(valor);
    } catch (FacturaNoEncontradaException ignored) {
      try {
        factura = facturaService.obtenerPorUuid(valor);
      } catch (FacturaNoEncontradaException ex) {
        throw new FacturaNoEncontradaException(
            "No se encontro la factura con los datos proporcionados");
      }
    }
    Cliente cliente = null;
    if (factura.getRfc() != null && !factura.getRfc().isBlank()) {
      try {
        cliente = clienteService.obtenerPorRfc(factura.getRfc().trim());
      } catch (ClienteNoEncontradoException ignored) {
        cliente = null;
      }
    }
    return new DatosFactura(toTicket(factura), cliente);
  }

  private Ticket toTicket(Factura factura) {
    if (factura == null) {
      return null;
    }
    String noTicket = factura.getTickets().isEmpty() ? "" : factura.getTickets().get(0).getNumeroTicket();
    return new Ticket(noTicket, factura.getTotal(), factura.getSubtotal(),
        factura.getImpuesto(), factura.getEstatus(), null,
        factura.getFecha(), factura.getFecha(), factura.getCliente(), null, null,
        false, List.of(), List.of());
  }

  @Transactional
  public DatosFactura facturar(DatosFactura datos) {
    if (datos == null || datos.getCliente() == null) {
      throw new IllegalArgumentException("Los datos del cliente son obligatorios para facturar");
    }
    Cliente cliente = datos.getCliente();
    List<String> destinatarios = CorreosDestino.parse(cliente.getCorreoElectronico());
    String correoEnvio = destinatarios.get(0);
    cliente.setCorreoElectronico(correoEnvio);
    cliente.setRfc(validarRfc(cliente.getRfc(), "facturar"));
    if (cliente.getRegimenFiscal() == null
        || cliente.getRegimenFiscal().isBlank()) {
      throw new IllegalArgumentException("El régimen fiscal es obligatorio para facturar");
    }
    cliente.setRegimenFiscal(cliente.getRegimenFiscal().trim());
    Cliente guardado;
    if (clienteService.existePorRfc(cliente.getRfc())) {
      guardado = clienteService.actualizarPorRfc(cliente.getRfc(), cliente);
    } else {
      guardado = clienteService.crear(cliente);
    }
    List<Ticket> ticketsParaFacturar = datos.getTickets() != null && !datos.getTickets().isEmpty()
        ? datos.getTickets()
        : List.of(datos.getTicket());
    validarAdminMultiTicket(ticketsParaFacturar);
    Factura factura = timbrarYRegistrar(ticketsParaFacturar, guardado, correoEnvio);
    aplicarMontosTimbrados(ticketsParaFacturar.get(0), factura);
    CorreoPreparado preparado = plantillas.construirCorreo("correo_factura.html",
      "titulo=" + "Facturación Oso Despierto",
      "folio=" + factura.getFolio(),
      "total=" + (factura.getTotal() != null ? factura.getTotal().toPlainString() : "0.00"),
      "cliente=" + (factura.getCliente() != null ? factura.getCliente() : "Sin nombre"));
    enviarCorreoTrasCommit(destinatarios, preparado.asunto(),
        preparado.contenido(), factura);
    return new DatosFactura(datos.getTicket(), guardado);
  }

  @Transactional
  public DatosFactura refacturar(DatosFactura datos) {
    if (datos == null || datos.getCliente() == null) {
      throw new IllegalArgumentException("Los datos del cliente son obligatorios para refacturar");
    }
    List<String> destinatarios = CorreosDestino.parse(
        datos.getCliente().getCorreoElectronico());
    String correoEnvio = destinatarios.get(0);
    datos.getCliente().setCorreoElectronico(correoEnvio);
    datos.getCliente().setRfc(validarRfc(datos.getCliente().getRfc(), "refacturar"));
    Cliente guardado = guardarClienteSiCambio(datos.getCliente());
    Factura factura = timbrarYRefacturar(datos.getTicket(), guardado, correoEnvio);
    aplicarMontosTimbrados(datos.getTicket(), factura);
    CorreoPreparado preparado = plantillas.construirCorreo("correo_factura.html",
      "titulo=" + "Refacturación Oso Despierto",
      "folio=" + factura.getFolio(),
      "total=" + (factura.getTotal() != null ? factura.getTotal().toPlainString() : "0.00"),
      "cliente=" + (factura.getCliente() != null ? factura.getCliente() : "Sin nombre"));
    enviarCorreoTrasCommit(destinatarios, preparado.asunto(),
        preparado.contenido(), factura);
    return new DatosFactura(datos.getTicket(), guardado);
  }

  private Cliente guardarClienteSiCambio(Cliente datos) {
    String rfc = datos.getRfc().trim();
    try {
      Cliente actual = clienteService.obtenerPorRfc(rfc);
      if (hayCambiosEnCliente(actual, datos)) {
        return clienteService.actualizarPorRfc(rfc, datos);
      }
      return actual;
    } catch (ClienteNoEncontradoException ignored) {
      return clienteService.crear(datos);
    }
  }

  private boolean hayCambiosEnCliente(Cliente actual, Cliente datos) {
    return !Objects.equals(actual.getRazonSocial(), datos.getRazonSocial())
        || !Objects.equals(actual.getCalle(), datos.getCalle())
        || !Objects.equals(actual.getNumExterior(), datos.getNumExterior())
        || !Objects.equals(actual.getNumInterior(), datos.getNumInterior())
        || !Objects.equals(actual.getReferencia(), datos.getReferencia())
        || !Objects.equals(actual.getEstado(), datos.getEstado())
        || !Objects.equals(actual.getMunicipio(), datos.getMunicipio())
        || !Objects.equals(actual.getColonia(), datos.getColonia())
        || !Objects.equals(actual.getCodigoPostal(), datos.getCodigoPostal())
        || !Objects.equals(actual.getCorreoElectronico(), datos.getCorreoElectronico())
        || !Objects.equals(actual.getRegimenFiscal(), datos.getRegimenFiscal())
        || !Objects.equals(actual.getUsoFactura(), datos.getUsoFactura());
  }

  private void enviarCorreoTrasCommit(List<String> destinatarios, String asunto,
                                      String contenido, Factura factura) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      enviarCorreoConAdjuntos(destinatarios, asunto, contenido, factura);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        enviarCorreoConAdjuntos(destinatarios, asunto, contenido, factura);
      }
    });
  }

  private void enviarCorreoConAdjuntos(List<String> destinatarios, String asunto,
                                       String contenido, Factura factura) {
    String etiqueta = String.join(", ", destinatarios);
    String facturapiId = factura != null ? factura.getFacturapiId() : null;
    try {
      if (facturapiId == null || facturapiId.isBlank()) {
        enviarTextoPlano(destinatarios, asunto, contenido);
        return;
      }
      List<File> adjuntos = new ArrayList<>();
      adjuntos.add(crearAdjunto(facturapi.obtenerXml(facturapiId), nombreAdjunto(factura, "xml"), etiqueta));
      adjuntos.add(crearAdjunto(facturapi.obtenerPdf(facturapiId), nombreAdjunto(factura, "pdf"), etiqueta));
      List<File> validos = adjuntos.stream().filter(java.util.Objects::nonNull).toList();
      if (validos.isEmpty()) {
        enviarTextoPlano(destinatarios, asunto, contenido);
        return;
      }
      for (String destinatario : destinatarios) {
        try {
          correo.enviarTextoPlanoConAdjuntos(destinatario, asunto, contenido, validos);
        } catch (Exception ex) {
          log.warn("No fue posible enviar adjuntos a={}: {}", destinatario, ex.getMessage());
          correo.enviarTextoPlano(destinatario, asunto, contenido);
        }
      }
    } catch (Exception ex) {
      log.warn("No fue posible adjuntar el CFDI a={}: {}", etiqueta, ex.getMessage());
      enviarTextoPlano(destinatarios, asunto, contenido);
    }
  }

  private void enviarTextoPlano(List<String> destinatarios, String asunto, String contenido) {
    for (String destinatario : destinatarios) {
      correo.enviarTextoPlano(destinatario, asunto, contenido);
    }
  }

  private File crearAdjunto(byte[] contenido, String nombre, String destinatario) {
    if (contenido == null || contenido.length == 0) {
      log.warn("El adjunto {} viene vacio; se omite. destino={}", nombre, destinatario);
      return null;
    }
    try {
      File archivo = File.createTempFile("cfdi-", "-" + nombre);
      archivo.deleteOnExit();
      Files.write(archivo.toPath(), contenido);
      return archivo;
    } catch (IOException ex) {
      log.warn("No se pudo preparar el adjunto {}: {}", nombre, ex.getMessage());
      return null;
    }
  }

  private String nombreAdjunto(Factura factura, String extension) {
    String base = null;
    if (factura != null) {
      if (factura.getUuid() != null && !factura.getUuid().isBlank()) {
        base = factura.getUuid();
      } else if (factura.getFolio() != null && !factura.getFolio().isBlank()) {
        base = factura.getFolio();
      }
    }
    if (base == null) {
      base = "factura";
    }
    return base.replaceAll("[^A-Za-z0-9._-]", "_") + "." + extension;
  }

  @Transactional
  public Factura cancelarFactura(String uuid, String motivo) {
    Factura factura = facturaService.obtenerPorUuid(uuid);
    if (factura.getFacturapiId() == null || factura.getFacturapiId().isBlank()) {
      throw new TimbradoFallidoException("La factura no tiene comprobante timbrado en Facturapi");
    }
    if ("CANCELADA".equalsIgnoreCase(factura.getEstatus())) {
      throw new IllegalArgumentException("La factura ya se encuentra cancelada");
    }
    String motivoFinal = (motivo == null || motivo.isBlank())
        ? propiedades.getMotivoCancelacion() : motivo.trim();
    if ("01".equals(motivoFinal)) {
      throw new IllegalArgumentException(
          "El motivo 01 requiere la factura sustituta; utilice la opcion de refacturar");
    }
    ResultadoCancelacion resultado = facturapi.cancelar(factura.getFacturapiId(), motivoFinal, null);
    factura.setCancellationStatus(resultado.getCancellationStatus());
    if (resultado.aceptada()) {
      factura.setEstatus("CANCELADA");
    }
    return facturaService.actualizarPorId(factura.getIdFactura(), factura);
  }

  public byte[] descargarXml(String uuid) {
    return facturapi.obtenerXml(obtenerFacturapiId(uuid));
  }

  public byte[] descargarPdf(String uuid) {
    return facturapi.obtenerPdf(obtenerFacturapiId(uuid));
  }

  public byte[] descargarZip(String uuid) {
    return facturapi.obtenerZip(obtenerFacturapiId(uuid));
  }

  private String obtenerFacturapiId(String uuid) {
    Factura factura = facturaService.obtenerPorUuid(uuid);
    if (factura.getFacturapiId() == null || factura.getFacturapiId().isBlank()) {
      throw new FacturaNoEncontradaException("La factura no tiene comprobante timbrado asociado");
    }
    return factura.getFacturapiId();
  }

  private Factura timbrarYRegistrar(List<Ticket> tickets, Cliente cliente, String correoEnvio) {
    List<Ticket> ticketsValidos = new ArrayList<>();
    for (Ticket ticket : tickets) {
      String noTicket = validarTicketParaFacturar(ticket, "facturar");
      if (facturaService.existePorNoTicket(noTicket)) {
        throw new FacturaDuplicadaException("La factura ya ha sido generada para el ticket " + noTicket);
      }
      Ticket completo = completarTicketConFuDo(ticket, noTicket);
      TicketPagoValidator.validar(completo);
      ticketsValidos.add(completo);
    }
    Ticket ticketFacturable = ticketsValidos.size() == 1 ? ticketsValidos.get(0) : consolidarTickets(ticketsValidos);
    FacturaTimbrada timbrada = timbrar(ticketFacturable, cliente);
    Factura factura = crearFactura(ticketFacturable, cliente, ticketsValidos.get(0).getNumeroTicket().trim(), timbrada, correoEnvio);
    facturaService.guardarTicketsFactura(factura.getIdFactura(), ticketsValidos);
    return factura;
  }

  private Factura timbrarYRefacturar(Ticket ticket, Cliente cliente, String correoEnvio) {
    String noTicket = validarTicketParaFacturar(ticket, "refacturar");
    Ticket ticketFacturable = completarTicketConFuDo(ticket, noTicket);
    TicketPagoValidator.validar(ticketFacturable);
    Factura previa = facturaPreviaTimbrable(noTicket);
    FacturaTimbrada timbrada = timbrar(ticketFacturable, cliente, previa != null ? previa.getUuid() : null);
    cancelarFacturaPrevia(previa, timbrada.getUuid());
    return crearFactura(ticketFacturable, cliente, noTicket, timbrada, correoEnvio);
  }

  private Ticket completarTicketConFuDo(Ticket ticket, String noTicket) {
    if (tienePartidas(ticket)) {
      return ticket;
    }
    log.warn("El ticket {} llego sin partidas (items); se consultan en FuDo", noTicket);
    Ticket desdeFudo = null;
    try {
      desdeFudo = ticketService.obtenerTicket(noTicket);
    } catch (IllegalArgumentException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      log.warn("No fue posible consultar el ticket {} en FuDo: {}", noTicket, ex.getMessage());
    }
    if (!tienePartidas(desdeFudo)) {
      throw new IllegalArgumentException(
          "El ticket " + noTicket + " no tiene partidas (items) para facturar");
    }
    ticket.setItems(desdeFudo.getItems());
    if (ticket.getTotal() == null) {
      ticket.setTotal(desdeFudo.getTotal());
    }
    if (ticket.getSubtotal() == null) {
      ticket.setSubtotal(desdeFudo.getSubtotal());
    }
    if (ticket.getImpuestos() == null) {
      ticket.setImpuestos(desdeFudo.getImpuestos());
    }
    if (ticket.getPagos() == null || ticket.getPagos().isEmpty()) {
      ticket.setPagos(desdeFudo.getPagos());
    }
    return ticket;
  }

  private boolean tienePartidas(Ticket ticket) {
    return ticket != null && ticket.getItems() != null && !ticket.getItems().isEmpty();
  }

  private Factura facturaPreviaTimbrable(String noTicket) {
    try {
      Factura previa = facturaService.obtenerPorNoTicket(noTicket);
      if (previa == null || "CANCELADA".equalsIgnoreCase(previa.getEstatus())) {
        return null;
      }
      return previa;
    } catch (FacturaNoEncontradaException ignored) {
      return null;
    }
  }

  private String validarTicketParaFacturar(Ticket ticket, String operacion) {
    if (ticket == null || ticket.getNumeroTicket() == null || ticket.getNumeroTicket().isBlank()) {
      throw new IllegalArgumentException("El numero de ticket es obligatorio para " + operacion);
    }
    return ticket.getNumeroTicket().trim();
  }

  private boolean esAdmin() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getAuthorities().stream()
        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
  }

  private void validarAdminMultiTicket(List<Ticket> tickets) {
    if (tickets == null || tickets.size() <= 1) {
      return;
    }
    if (!esAdmin()) {
      throw new AccessDeniedException("Solo los administradores pueden facturar multiples tickets");
    }
  }

  private String validarRfc(String rfc, String operacion) {
    if (rfc == null || rfc.isBlank()) {
      throw new IllegalArgumentException("El RFC del cliente es obligatorio para " + operacion);
    }
    String normalizado = rfc.trim().toUpperCase(Locale.ROOT);
    if (!RFC_PATTERN.matcher(normalizado).matches()) {
      throw new IllegalArgumentException(
          "El RFC '" + normalizado + "' no tiene un formato valido del SAT (12 caracteres para "
              + "persona moral o 13 para persona fisica). Ejemplos: ABC010101AB1 (moral), "
              + "ABCD010101AB1 (fisica), XAXX010101000 (publico en general)");
    }
    return normalizado;
  }

  private FacturaTimbrada timbrar(Ticket ticket, Cliente cliente) {
    return timbrar(ticket, cliente, null);
  }

  private FacturaTimbrada timbrar(Ticket ticket, Cliente cliente, String uuidSustitucion) {
    SolicitudTimbrado solicitud = construirSolicitud(ticket, cliente);
    solicitud.setUuidSustitucion(uuidSustitucion);
    FacturaTimbrada timbrada = facturapi.timbrar(solicitud);
    if (timbrada == null || timbrada.getUuid() == null || timbrada.getUuid().isBlank()) {
      throw new TimbradoFallidoException("Facturapi no regreso un UUID valido del CFDI");
    }
    return timbrada;
  }

  private SolicitudTimbrado construirSolicitud(Ticket ticket, Cliente cliente) {
    SolicitudTimbrado solicitud = new SolicitudTimbrado();
    solicitud.setRfc(cliente.getRfc());
    solicitud.setRazonSocial(cliente.getRazonSocial());
    solicitud.setRegimenFiscal(cliente.getRegimenFiscal());
    solicitud.setCodigoPostal(cliente.getCodigoPostal());
    solicitud.setCorreo(cliente.getCorreoElectronico());
    solicitud.setUsoCfdi(cliente.getUsoFactura());
    solicitud.setFormaPago(resolverFormaPago(ticket.getPagos()));
    solicitud.setMetodoPago(propiedades.getPaymentMethod());
    solicitud.setPrecioConImpuestos(propiedades.isTaxIncluded());
    solicitud.setFolioExterno(ticket.getNumeroTicket());
    aplicarReglasPublicoGeneral(solicitud, ticket);
    List<ItemSolicitudTimbrado> items = new ArrayList<>();
    List<Ticket> tickets = ticket.getTickets() != null && !ticket.getTickets().isEmpty()
        ? ticket.getTickets()
        : List.of(ticket);
    for (Ticket t : tickets) {
      items.add(conceptoConsolidado(t));
    }
    solicitud.setItems(items);
    return solicitud;
  }

  private ItemSolicitudTimbrado conceptoConsolidado(Ticket ticket) {
    String descripcion = "Consumo de alimentos " + fechaOperacion(ticket)
        + " Ticket " + ticket.getNumeroTicket();
    BigDecimal precio = resolverImporteConcepto(ticket);
    ItemSolicitudTimbrado concepto = new ItemSolicitudTimbrado(BigDecimal.ONE, descripcion, precio,
        propiedades.getProductKey());
    concepto.setIva(ticket.getIva());
    concepto.setIsr(ticket.getIsr());
    return concepto;
  }

  private BigDecimal resolverImporteConcepto(Ticket ticket) {
    BigDecimal total = ticket.getTotal();
    BigDecimal subtotal = ticket.getSubtotal();
    BigDecimal partidas = sumaImportes(ticket.getItems());
    BigDecimal principal = propiedades.isTaxIncluded() ? total : subtotal;
    BigDecimal alterno = propiedades.isTaxIncluded() ? subtotal : total;
    BigDecimal precio = principal != null ? principal : (partidas != null ? partidas : alterno);
    if (precio == null || precio.compareTo(BigDecimal.ZERO) == 0) {
      throw new IllegalArgumentException("El ticket " + ticket.getNumeroTicket()
          + " no tiene importe para facturar");
    }
    return precio;
  }

  private BigDecimal sumaImportes(List<TicketItem> items) {
    if (items == null || items.isEmpty()) {
      return null;
    }
    BigDecimal suma = BigDecimal.ZERO;
    for (TicketItem item : items) {
      if (item.getImporte() != null) {
        suma = suma.add(item.getImporte());
      }
    }
    return suma.compareTo(BigDecimal.ZERO) == 0 ? null : suma;
  }

  private Ticket consolidarTickets(List<Ticket> tickets) {
    Ticket first = tickets.get(0);
    Ticket consolidated = new Ticket();
    consolidated.setNumeroTicket(String.join(", ", tickets.stream().map(Ticket::getNumeroTicket).toList()));
    consolidated.setSubtotal(sumMontos(tickets, t -> t.getSubtotal()));
    consolidated.setImpuestos(sumMontos(tickets, t -> t.getImpuestos()));
    consolidated.setTotal(sumMontos(tickets, t -> t.getTotal()));
    consolidated.setIva(sumMontos(tickets, t -> t.getIva()));
    consolidated.setIsr(sumMontos(tickets, t -> t.getIsr()));
    consolidated.setCedular(sumMontos(tickets, t -> t.getCedular()));
    consolidated.setFechaEmision(first.getFechaEmision());
    consolidated.setFechaCierre(first.getFechaCierre());
    consolidated.setTipoVenta(first.getTipoVenta());
    consolidated.setItems(new ArrayList<>());
    consolidated.setPagos(new ArrayList<>());
    consolidated.setTickets(tickets);
    return consolidated;
  }

  private BigDecimal sumMontos(List<Ticket> tickets, java.util.function.Function<Ticket, BigDecimal> mapper) {
    BigDecimal suma = BigDecimal.ZERO;
    for (Ticket t : tickets) {
      BigDecimal valor = mapper.apply(t);
      if (valor != null) {
        suma = suma.add(valor);
      }
    }
    return suma;
  }

  private static final String RFC_PUBLICO_GENERAL = "XAXX010101000";

  private void aplicarReglasPublicoGeneral(SolicitudTimbrado solicitud, Ticket ticket) {
    if (!RFC_PUBLICO_GENERAL.equalsIgnoreCase(solicitud.getRfc())) {
      return;
    }
    solicitud.setPublicoGeneral(true);
    solicitud.setRazonSocial("PUBLICO EN GENERAL");
    solicitud.setRegimenFiscal("616");
    solicitud.setUsoCfdi("S01");
    String periodicidad = propiedades.getPublicoGeneralPeriodicity();
    solicitud.setPeriodoPeriodicity(periodicidad);
    LocalDate fecha = fechaOperacion(ticket);
    solicitud.setPeriodoMeses(resolverMesGlobal(fecha, periodicidad));
    solicitud.setPeriodoAnio(fecha.getYear());
  }

  private LocalDate fechaOperacion(Ticket ticket) {
    Instant referencia = ticket.getFechaCierre() != null ? ticket.getFechaCierre()
        : ticket.getFechaEmision() != null ? ticket.getFechaEmision() : Instant.now();
    return referencia.atZone(ZoneId.of("America/Mexico_City")).toLocalDate();
  }

  private String resolverMesGlobal(LocalDate fecha, String periodicidad) {
    if ("two_months".equalsIgnoreCase(periodicidad)) {
      int bimester = (fecha.getMonthValue() + 1) / 2 + 12;
      return String.format("%02d", bimester);
    }
    return String.format("%02d", fecha.getMonthValue());
  }

  private String resolverFormaPago(List<TicketPago> pagos) {
    if (pagos == null || pagos.isEmpty()) {
      return propiedades.getPaymentForm();
    }
    String metodo = pagos.get(0).getMetodo() == null
        ? "" : pagos.get(0).getMetodo().toLowerCase(Locale.ROOT);
    if (metodo.contains("efectivo") || metodo.contains("cash")) {
      return "01";
    }
    if (metodo.contains("transfer") || metodo.contains("spei")) {
      return "03";
    }
    if (metodo.contains("débito") || metodo.contains("debito") || metodo.contains("debit")) {
      return "28";
    }
    if (metodo.contains("crédito") || metodo.contains("credito") || metodo.contains("credit")) {
      return "04";
    }
    return propiedades.getPaymentForm();
  }

  private void aplicarMontosTimbrados(Ticket ticket, Factura factura) {
    if (ticket == null || factura == null) {
      return;
    }
    ticket.setSubtotal(factura.getSubtotal());
    ticket.setImpuestos(factura.getImpuesto());
    ticket.setTotal(factura.getTotal());
  }

  private void cancelarFacturaPrevia(Factura previa, String uuidSustituto) {
    if (previa == null) {
      return;
    }
    if (previa.getFacturapiId() == null || previa.getFacturapiId().isBlank()) {
      facturaService.eliminarPorId(previa.getIdFactura());
      return;
    }
    try {
      ResultadoCancelacion resultado =
          facturapi.cancelar(previa.getFacturapiId(), "01", uuidSustituto);
      previa.setCancellationStatus(resultado.getCancellationStatus());
      if (resultado.aceptada()) {
        previa.setEstatus("CANCELADA");
      }
      facturaService.actualizarPorId(previa.getIdFactura(), previa);
    } catch (RuntimeException ex) {
      log.warn("No fue posible cancelar en Facturapi la factura previa uuid={}: {}",
          previa.getUuid(), ex.getMessage());
      previa.setCancellationStatus("error");
      facturaService.actualizarPorId(previa.getIdFactura(), previa);
    }
  }

  private Factura crearFactura(Ticket ticket, Cliente cliente, String noTicket,
                               FacturaTimbrada timbrada, String correoEnvio) {
    Factura factura = new Factura();
    factura.setFolio(timbrada.getFolio() != null ? timbrada.getFolio() : noTicket);
    factura.setSerie(timbrada.getSerie() != null ? timbrada.getSerie() : "");
    if (ticket.getFechaCierre() != null) {
      factura.setFecha(ticket.getFechaCierre());
    } else if (ticket.getFechaEmision() != null) {
      factura.setFecha(ticket.getFechaEmision());
    } else {
      factura.setFecha(Instant.now());
    }
    factura.setCliente(cliente.getRazonSocial());
    factura.setRfc(cliente.getRfc());
    factura.setRazonSocial(cliente.getRazonSocial());
    factura.setCorreo(correoEnvio);
    factura.setSubtotal(timbrada.getSubtotal() != null ? timbrada.getSubtotal() : ticket.getSubtotal());
    factura.setImpuesto(timbrada.getImpuesto() != null ? timbrada.getImpuesto() : ticket.getImpuestos());
    factura.setIva(ticket.getIva());
    factura.setIsr(ticket.getIsr());
    factura.setCedular(ticket.getCedular());
    factura.setTotal(timbrada.getTotal() != null ? timbrada.getTotal() : ticket.getTotal());
    factura.setEstatus("Cargada");
    factura.setUuid(timbrada.getUuid());
    factura.setFacturapiId(timbrada.getId());
    factura.setCancellationStatus(timbrada.getCancellationStatus());
    return facturaService.crear(factura);
  }
}
