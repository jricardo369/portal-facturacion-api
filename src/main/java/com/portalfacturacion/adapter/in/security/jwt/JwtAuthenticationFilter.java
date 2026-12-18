package com.portalfacturacion.adapter.in.security.jwt;

import com.portalfacturacion.application.port.out.security.TokenProviderPort;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private final TokenProviderPort tokenProvider;

  public JwtAuthenticationFilter(TokenProviderPort tokenProvider) {
    this.tokenProvider = tokenProvider;
  }

  public static final String ATTR_TOKEN_EXPIRED = "auth.token.expired";

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                  FilterChain chain) throws ServletException, IOException {
    String header = request.getHeader("Authorization");
    if (header != null && header.startsWith("Bearer ")) {
      String token = header.substring(7);
      try {
        if (tokenProvider.valido(token)) {
          String username = tokenProvider.obtenerUsuario(token);
          String tipo = tokenProvider.obtenerTipo(token);
          String role = "ROLE_" + (tipo == null ? "OPERADOR" : tipo);
          var auth = new UsernamePasswordAuthenticationToken(username, null,
              List.of(new SimpleGrantedAuthority(role)));
          SecurityContextHolder.getContext().setAuthentication(auth);
        } else if (tokenProvider.expirado(token)) {
          SecurityContextHolder.clearContext();
          request.setAttribute(ATTR_TOKEN_EXPIRED, Boolean.TRUE);
          escribirError(response, 401, "Unauthorized", "SESSION_EXPIRED",
              "La sesión expiró. Vuelva a iniciar sesión.");
          return;
        } else {
          SecurityContextHolder.clearContext();
        }
      } catch (Exception ex) {
        SecurityContextHolder.clearContext();
      }
    }
    chain.doFilter(request, response);
  }

  private void escribirError(HttpServletResponse response, int status, String title,
                             String code, String detail) throws IOException {
    if (response.isCommitted()) {
      return;
    }
    response.setStatus(status);
    response.setContentType("application/problem+json");
    response.setCharacterEncoding("UTF-8");
    String safeDetail = detail == null ? "" : detail.replace("\"", "'");
    response.getWriter().write("{\"title\":\"" + title + "\",\"status\":" + status
        + ",\"code\":\"" + code + "\",\"detail\":\"" + safeDetail + "\"}");
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
      return true;
    }
    String path = request.getServletPath();
    return "/error".equals(path)
        || path.startsWith("/api/v1/auth/")
        || "/api/v1/facturacion/datos-factura".equals(path)
        || "/api/v1/facturacion/factura".equals(path)
        || "/api/v1/facturacion/factura/xml".equals(path)
        || "/api/v1/facturacion/factura/pdf".equals(path)
        || "/api/v1/facturacion/factura/zip".equals(path)
        || path.startsWith("/api/v1/images")
        || path.startsWith("/v3/api-docs")
        || path.startsWith("/swagger-ui")
        || path.startsWith("/actuator/health")
        || path.startsWith("/actuator/info");
  }
}
