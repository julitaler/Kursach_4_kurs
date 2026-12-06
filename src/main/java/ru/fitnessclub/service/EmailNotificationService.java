package ru.fitnessclub.service;

import ru.fitnessclub.config.AppConfig;
import ru.fitnessclub.repository.FitnessRepository;

import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Отправляет email-напоминания из outbox за 24 часа до группового занятия. */
public class EmailNotificationService {
    private static final Logger LOG = Logger.getLogger(EmailNotificationService.class.getName());
    private final FitnessRepository repository;
    private final AppConfig config;
    private ScheduledExecutorService scheduler;
    private volatile boolean missingSmtpLogged;

    public EmailNotificationService(FitnessRepository repository, AppConfig config) {
        this.repository = repository;
        this.config = config;
    }

    public synchronized void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "fitclub-email-reminders");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::dispatchSafely, 15, 60, TimeUnit.SECONDS);
    }

    public synchronized void stop() {
        if (scheduler != null) scheduler.shutdownNow();
    }

    private void dispatchSafely() {
        try { dispatch(); }
        catch (Exception ex) { LOG.log(Level.WARNING, "Не удалось обработать очередь напоминаний", ex); }
    }

    private void dispatch() {
        String host = config.get("MAIL_HOST", "");
        if (host.isBlank()) {
            if (!missingSmtpLogged) {
                LOG.info("MAIL_HOST не задан: напоминания сохраняются в email_outbox и будут отправлены после настройки SMTP");
                missingSmtpLogged = true;
            }
            return;
        }
        List<Map<String, Object>> pending = repository.pendingReminders(25);
        for (Map<String, Object> item : pending) {
            long id = ((Number) item.get("id")).longValue();
            try {
                send(host, item);
                repository.markReminderSent(id);
            } catch (Exception ex) {
                repository.markReminderAttempt(id, ex.getMessage());
                LOG.log(Level.WARNING, "Не удалось отправить напоминание, outbox id=" + id, ex);
            }
        }
    }

    private void send(String host, Map<String, Object> item) throws Exception {
        String user = config.get("MAIL_USER", "");
        String password = config.get("MAIL_PASSWORD", "");
        int port = (int) config.getLong("MAIL_PORT", 587);
        boolean ssl = config.getBoolean("MAIL_SSL", false);
        boolean startTls = config.getBoolean("MAIL_STARTTLS", true);

        Properties properties = new Properties();
        properties.put("mail.smtp.host", host);
        properties.put("mail.smtp.port", String.valueOf(port));
        properties.put("mail.smtp.auth", String.valueOf(!user.isBlank()));
        properties.put("mail.smtp.ssl.enable", String.valueOf(ssl));
        properties.put("mail.smtp.starttls.enable", String.valueOf(startTls));
        properties.put("mail.smtp.connectiontimeout", "10000");
        properties.put("mail.smtp.timeout", "10000");
        properties.put("mail.smtp.writetimeout", "10000");

        Session session = Session.getInstance(properties, user.isBlank() ? null : new Authenticator() {
            @Override protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(user, password);
            }
        });
        MimeMessage message = new MimeMessage(session);
        String from = config.get("MAIL_FROM", user.isBlank() ? "no-reply@fitclub.local" : user);
        message.setFrom(new InternetAddress(from));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(String.valueOf(item.get("recipient"))));
        message.setSubject(String.valueOf(item.get("subject")), "UTF-8");
        message.setText(String.valueOf(item.get("body")), "UTF-8");
        Transport.send(message);
    }
}
