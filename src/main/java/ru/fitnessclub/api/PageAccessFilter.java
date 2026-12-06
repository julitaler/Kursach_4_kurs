package ru.fitnessclub.api;

import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.exception.ApiException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Серверная защита ролевых JSP-страниц: URL кабинета не раскрывает чужой интерфейс. */
@WebFilter(urlPatterns = {"/client.jsp", "/trainer.jsp", "/admin.jsp", "/reservations.jsp"})
public class PageAccessFilter implements Filter {
    private ApiContext context;

    @Override public void init(FilterConfig config) { context = ApiContext.from(config.getServletContext()); }

    @Override
    public void doFilter(javax.servlet.ServletRequest request, javax.servlet.ServletResponse response,
                         FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        String token = AuthCookieSupport.read(req);
        if (token == null) {
            redirectToLogin(req, res);
            return;
        }
        final AuthUser user;
        try {
            // Подпись токена + актуальная роль из БД: удалённый пользователь или смена роли действуют сразу.
            user = context.fitnessService().reload(context.jwtService().verify(token));
        } catch (ApiException ex) {
            AuthCookieSupport.clear(req, res);
            redirectToLogin(req, res);
            return;
        }

        boolean reservationsPage = req.getServletPath().endsWith("/reservations.jsp");
        boolean allowed = reservationsPage
                ? (user.isClient() || user.isAdmin())
                : requiredRole(req.getServletPath()).equals(user.getRole());
        if (!allowed) {
            res.sendRedirect(req.getContextPath() + destination(user.getRole()));
            return;
        }
        req.setAttribute(ApiSupport.ATTR_USER, user);
        chain.doFilter(request, response);
    }

    private String requiredRole(String path) {
        if (path.endsWith("/admin.jsp") || "/admin.jsp".equals(path)) return AuthUser.ROLE_ADMIN;
        if (path.endsWith("/trainer.jsp") || "/trainer.jsp".equals(path)) return AuthUser.ROLE_TRAINER;
        return AuthUser.ROLE_CLIENT;
    }

    private String destination(String role) {
        return switch (role) {
            case AuthUser.ROLE_ADMIN -> "/admin.jsp";
            case AuthUser.ROLE_TRAINER -> "/trainer.jsp";
            default -> "/client.jsp";
        };
    }

    private void redirectToLogin(HttpServletRequest req, HttpServletResponse res) throws IOException {
        String next = req.getRequestURI();
        if (req.getQueryString() != null) next += "?" + req.getQueryString();
        String encoded = URLEncoder.encode(next, StandardCharsets.UTF_8);
        res.sendRedirect(req.getContextPath() + "/login.jsp?next=" + encoded);
    }
}
