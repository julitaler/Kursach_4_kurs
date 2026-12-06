package ru.fitnessclub.api;

import ru.fitnessclub.config.AppConfig;
import ru.fitnessclub.db.Database;
import ru.fitnessclub.db.DatabaseInitializer;
import ru.fitnessclub.repository.FitnessRepository;
import ru.fitnessclub.repository.ReservationRepository;
import ru.fitnessclub.service.ReservationService;
import ru.fitnessclub.service.EmailNotificationService;
import ru.fitnessclub.service.FitnessService;
import ru.fitnessclub.service.JwtService;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import java.util.logging.Logger;

/** Инициализирует БД, сервисы API, SSE и планировщик напоминаний. */
@WebListener
public class ApiBootstrapListener implements ServletContextListener {
    private static final Logger LOG = Logger.getLogger(ApiBootstrapListener.class.getName());
    private EmailNotificationService notifications;
    private EventHub events;
    private RequestValidator validator;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        AppConfig config = AppConfig.load();
        String dbUrl = config.resolveDatabaseUrl(config.get("DB_URL", "jdbc:sqlite:data/fitclub.db"));
        Database db = new Database(dbUrl);
        DatabaseInitializer.init(db, config.getBoolean("DB_RESET_ON_START", false));

        JwtService jwt = new JwtService(config.require("JWT_SECRET"), config.getLong("JWT_TTL_SECONDS", 3600));
        FitnessRepository repository = new FitnessRepository(db);
        FitnessService service = new FitnessService(repository, jwt);
        validator = new RequestValidator();
        events = new EventHub(Json.mapper());
        event.getServletContext().setAttribute(ApiContext.ATTRIBUTE,
                new ApiContext(jwt, service, config, validator, events,
                        new ReservationService(new ReservationRepository(db))));

        notifications = new EmailNotificationService(repository, config);
        notifications.start();
        event.getServletContext().setAttribute("emailNotificationService", notifications);
        LOG.info("FitClub запущен. БД: " + dbUrl);
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (notifications != null) notifications.stop();
        if (events != null) events.close();
        if (validator != null) validator.close();
    }
}
