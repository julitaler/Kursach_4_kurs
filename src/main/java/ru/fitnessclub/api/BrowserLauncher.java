package ru.fitnessclub.api;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import java.awt.Desktop;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Открывает сайт в браузере после запуска через {@code mvn tomcat7:run}.
 * Работает только если заданы системные свойства fitclub.openBrowser=true и fitclub.url
 * (их выставляет tomcat7-maven-plugin из pom.xml); в обычном Tomcat ничего не делает.
 * Отключить: {@code mvn tomcat7:run -Dfitclub.openBrowser=false}.
 */
@WebListener
public class BrowserLauncher implements ServletContextListener {
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);

    @Override
    public void contextInitialized(ServletContextEvent event) {
        if (!Boolean.parseBoolean(System.getProperty("fitclub.openBrowser", "false"))) return;
        String url = System.getProperty("fitclub.url");
        if (url == null || url.isBlank() || !STARTED.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> openWhenReady(url), "fitclub-open-browser");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) { }

    /** Ждёт, пока порт начнёт принимать соединения (до 60 с), затем открывает страницу. */
    private static void openWhenReady(String url) {
        try {
            URI uri = URI.create(url);
            int port = uri.getPort() > 0 ? uri.getPort() : 80;
            long deadline = System.currentTimeMillis() + 60_000;
            while (System.currentTimeMillis() < deadline) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress("localhost", port), 300);
                    break;
                } catch (Exception notReady) {
                    Thread.sleep(300);
                }
            }
            browse(uri);
        } catch (Exception ignored) {
            // браузер не открылся - не страшно, адрес виден в консоли Tomcat
        }
    }

    private static void browse(URI uri) throws Exception {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(uri);
            return;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String target = uri.toString();
        if (os.contains("win")) new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", target).start();
        else if (os.contains("mac")) new ProcessBuilder("open", target).start();
        else new ProcessBuilder("xdg-open", target).start();
    }
}
