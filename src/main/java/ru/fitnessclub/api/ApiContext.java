package ru.fitnessclub.api;

import ru.fitnessclub.config.AppConfig;
import ru.fitnessclub.service.FitnessService;
import ru.fitnessclub.service.JwtService;
import ru.fitnessclub.service.ReservationService;

import javax.servlet.ServletContext;

/** Общие зависимости API, создаваемые при запуске приложения. */
public class ApiContext {
    public static final String ATTRIBUTE = "apiContext";

    private final JwtService jwtService;
    private final FitnessService fitnessService;
    private final AppConfig config;
    private final RequestValidator validator;
    private final EventHub events;
    private final ReservationService reservationService;

    public ApiContext(JwtService jwtService, FitnessService fitnessService, AppConfig config,
                      RequestValidator validator, EventHub events, ReservationService reservationService) {
        this.jwtService = jwtService;
        this.fitnessService = fitnessService;
        this.config = config;
        this.validator = validator;
        this.events = events;
        this.reservationService = reservationService;
    }

    public static ApiContext from(ServletContext servletContext) {
        Object ctx = servletContext.getAttribute(ATTRIBUTE);
        if (ctx == null) throw new IllegalStateException("API не инициализирован: проверьте настройки .env и БД");
        return (ApiContext) ctx;
    }

    public JwtService jwtService() { return jwtService; }
    public FitnessService fitnessService() { return fitnessService; }
    public AppConfig config() { return config; }
    public RequestValidator validator() { return validator; }
    public EventHub events() { return events; }
    public ReservationService reservationService() { return reservationService; }
}
