package ru.fitnessclub.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import ru.fitnessclub.exception.ApiException;

import javax.servlet.AsyncContext;
import javax.servlet.AsyncEvent;
import javax.servlet.AsyncListener;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** SSE-канал для событий расписания и записей; соединения закрываются контейнером или при остановке приложения. */
public class EventHub {
    private static final Logger LOG = Logger.getLogger(EventHub.class.getName());
    private final ObjectMapper mapper;
    private static final int BUFFER_SIZE = 200;
    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    /** Последние события для повтора пропущенного после обрыва (Last-Event-ID). */
    private final Deque<Buffered> buffer = new ArrayDeque<>();

    private record Buffered(long id, String event, String json) { }
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "fitclub-sse-heartbeat"); t.setDaemon(true); return t;
    });

    public EventHub(ObjectMapper mapper) {
        this.mapper = mapper;
        heartbeat.scheduleAtFixedRate(this::sendHeartbeats, 20, 20, TimeUnit.SECONDS);
    }

    public void connect(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("Connection", "keep-alive");
        response.setHeader("X-Accel-Buffering", "no");
        AsyncContext async = request.startAsync();
        async.setTimeout(0);
        String id = UUID.randomUUID().toString();
        Client client = new Client(id, async, response.getWriter());
        clients.put(id, client);
        async.addListener(new AsyncListener() {
            public void onComplete(AsyncEvent event) { remove(); }
            public void onTimeout(AsyncEvent event) { remove(); }
            public void onError(AsyncEvent event) { remove(); }
            public void onStartAsync(AsyncEvent event) { event.getAsyncContext().addListener(this); }
            private void remove() { clients.remove(id); }
        });
        client.raw("retry: 3000\n\n");
        replayMissed(client, lastEventId(request));
        client.send(0, "connected", "{\"connected\":true}");
    }

    private long lastEventId(HttpServletRequest request) {
        String header = request.getHeader("Last-Event-ID");
        if (header == null) return -1;
        try { return Long.parseLong(header.trim()); } catch (NumberFormatException e) { return -1; }
    }

    private void replayMissed(Client client, long lastId) {
        if (lastId < 0) return;
        java.util.List<Buffered> missed;
        synchronized (buffer) { missed = buffer.stream().filter(b -> b.id() > lastId).toList(); }
        for (Buffered b : missed) client.send(b.id(), b.event(), b.json());
    }

    /** В SSE отправляется только тип события: персональные данные остаются за JWT-защищёнными API. */
    public void publish(String event, Object payload) {
        String json;
        try { json = mapper.writeValueAsString(Map.of("event", event)); }
        catch (Exception e) { LOG.log(Level.WARNING, "SSE: не удалось сериализовать событие", e); return; }
        long id = sequence.incrementAndGet();
        synchronized (buffer) {
            buffer.addLast(new Buffered(id, event, json));
            while (buffer.size() > BUFFER_SIZE) buffer.removeFirst();
        }
        for (Client client : clients.values()) client.send(id, event, json);
    }

    public void close() {
        heartbeat.shutdownNow();
        for (Client client : clients.values()) client.close();
        clients.clear();
    }

    private void sendHeartbeats() {
        for (Client client : clients.values()) client.heartbeat();
    }

    private final class Client {
        private final String id;
        private final AsyncContext async;
        private final PrintWriter writer;
        private volatile boolean closed;

        private Client(String id, AsyncContext async, PrintWriter writer) {
            this.id = id; this.async = async; this.writer = writer;
        }

        /** id = 0 - служебное событие без идентификатора (не попадает в Last-Event-ID). */
        synchronized void send(long eventId, String event, String json) {
            if (closed) return;
            try {
                if (eventId > 0) writer.write("id: " + eventId + "\n");
                writer.write("event: " + event + "\n");
                writer.write("data: " + json + "\n\n");
                writer.flush();
                if (writer.checkError()) close();
            } catch (Exception ex) {
                LOG.log(Level.FINE, "SSE client disconnected: " + id, ex);
                close();
            }
        }

        synchronized void raw(String text) {
            if (closed) return;
            writer.write(text);
            writer.flush();
        }

        synchronized void heartbeat() {
            if (!closed) { writer.write(": ping\n\n"); writer.flush(); if (writer.checkError()) close(); }
        }

        synchronized void close() {
            if (closed) return;
            closed = true;
            clients.remove(id);
            try { async.complete(); } catch (IllegalStateException ignored) { }
        }
    }
}
