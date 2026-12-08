package openmsme.fpo.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import openmsme.fpo.domain.Checker;
import openmsme.fpo.domain.Director;
import openmsme.fpo.domain.FarmerClass;
import openmsme.fpo.domain.Finding;
import openmsme.fpo.domain.Meeting;
import openmsme.fpo.domain.Member;
import openmsme.fpo.domain.Registers;
import openmsme.fpo.domain.Registry;
import openmsme.fpo.domain.ShareEvent;
import openmsme.fpo.domain.Text;

/**
 * The local web interface and its JSON API, on the JDK's built-in HTTP server.
 * Same-origin only: the interface is served from the jar's resources and talks
 * to /api on the same loopback address. Every change answers with the whole
 * state, so the page never shows a stale register. No outbound request of any kind.
 */
final class Server {

    private static final int MAX_BODY = 1 << 20;

    private final Store store;
    private final Clock clock;
    private final HttpServer http;

    Server(Store store, Clock clock, InetSocketAddress addr) throws IOException {
        this.store = store;
        this.clock = clock;
        this.http = HttpServer.create(addr, 0);
        http.createContext("/api/", this::api);
        http.createContext("/", this::asset);
    }

    void start() {
        http.start();
    }

    void stop() {
        http.stop(0);
    }

    InetSocketAddress address() {
        return http.getAddress();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------- static files ----------

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml");

    private void asset(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod()) && !"HEAD".equals(ex.getRequestMethod())) {
                send(ex, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) {
                p = "/index.html";
            }
            // Only plain names under web/ are served; nothing with .. or a backslash.
            if (p.contains("..") || p.contains("\\") || !p.matches("/[A-Za-z0-9_./-]+")) {
                send(ex, 404, "text/plain; charset=utf-8", "not found");
                return;
            }
            String ext = p.substring(p.lastIndexOf('.') + 1);
            String type = TYPES.get(ext);
            try (InputStream in = Server.class.getResourceAsStream("/web" + p)) {
                if (in == null || type == null) {
                    send(ex, 404, "text/plain; charset=utf-8", "not found");
                    return;
                }
                send(ex, 200, type, in.readAllBytes());
            }
        }
    }

    // ---------- API ----------

    private void api(HttpExchange ex) throws IOException {
        try (ex) {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            try {
                if (!"GET".equals(method) && !sameOrigin(ex)) {
                    sendError(ex, 403, "cross-origin request refused");
                    return;
                }
                route(ex, method, path, q);
            } catch (IllegalArgumentException | ArithmeticException e) {
                sendError(ex, 400, e.getMessage());
            } catch (IllegalStateException e) {
                sendError(ex, 409, e.getMessage());
            }
        }
    }

    private void route(HttpExchange ex, String method, String path, Map<String, String> q) throws IOException {
        String key = method + " " + path;
        LocalDate today = today();
        switch (key) {
            case "GET /api/state" -> {
                sendJson(ex, 200, state());
                return;
            }
            case "PUT /api/company" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Codec.applyCompany(r.company(), b);
                    for (Member m : r.members()) {
                        r.checkMember(m);
                    }
                });
            }
            case "POST /api/member" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Member m = r.admit();
                    Codec.applyMember(m, b);
                    r.add(m);
                });
            }
            case "PUT /api/member" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Member m = r.member(q.getOrDefault("folio", ""));
                    Codec.applyMember(m, b);
                    r.checkMember(m);
                });
            }
            case "POST /api/land" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.member(q.getOrDefault("folio", "")).addLand(Codec.land(b)));
            }
            case "DELETE /api/land" -> store.update(r -> r.member(q.getOrDefault("folio", ""))
                    .removeLand(Codec.integer(new HashMap<>(q), "i", -1)));
            case "POST /api/cease" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.cease(q.getOrDefault("folio", ""), required(Codec.date(b, "date"), "date"),
                        Codec.str(b, "reason")));
            }
            case "POST /api/allot" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.allot(Codec.str(b, "folio"), Codec.date(b, "date"), Codec.longValue(b, "shares"),
                        Codec.str(b, "authority"), Codec.str(b, "note")));
            }
            case "POST /api/transfer" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.transfer(Codec.str(b, "from"), Codec.str(b, "to"), Codec.date(b, "date"),
                        Codec.longValue(b, "shares"), Codec.str(b, "numbers"), Text.paise(Codec.str(b, "consideration")),
                        Codec.str(b, "authority"), Codec.str(b, "note")));
            }
            case "DELETE /api/ledger" -> store.update(Registry::undoLastEvent);
            case "POST /api/director" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Director d = r.newDirector();
                    Codec.applyDirector(d, b);
                    r.add(d);
                });
            }
            case "PUT /api/director" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Director d = r.director(Codec.integer(new HashMap<>(q), "id", 0));
                    Codec.applyDirector(d, b);
                    r.checkDirector(d);
                });
            }
            case "POST /api/director/leave" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.director(Codec.integer(new HashMap<>(q), "id", 0))
                        .leave(Codec.date(b, "date"), Codec.str(b, "reason")));
            }
            case "POST /api/meeting" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.addMeeting(Meeting.Type.parse(Codec.str(b, "type")), Codec.date(b, "date"),
                        Codec.str(b, "venue"), Codec.str(b, "notes")));
            }
            case "PUT /api/meeting" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> {
                    Meeting m = r.meeting(meetingId(q));
                    m.particulars(Meeting.Type.parse(Codec.str(b, "type")), Codec.date(b, "date"), Codec.str(b, "venue"),
                            Codec.str(b, "notes"));
                    // Re-check attendance against who was entitled on the (possibly new) date.
                    r.setAttendance(m.id(), m.presentInOrder());
                });
            }
            case "DELETE /api/meeting" -> store.update(r -> r.deleteMeeting(meetingId(q)));
            case "PUT /api/attendance" -> {
                Map<String, Object> b = body(ex);
                List<String> who = new ArrayList<>();
                for (Object o : Codec.list(b, "present")) {
                    who.add(String.valueOf(o));
                }
                store.update(r -> r.setAttendance(meetingId(q), who));
            }
            case "POST /api/resolution" -> {
                Map<String, Object> b = body(ex);
                store.update(r -> r.addResolution(meetingId(q), Codec.str(b, "text"),
                        Meeting.Resolution.Kind.parse(Codec.str(b, "kind"))));
            }
            case "DELETE /api/resolution" -> store.update(r -> r.removeLastResolution(meetingId(q)));
            case "PUT /api/vote" -> {
                Map<String, Object> b = body(ex);
                String v = Codec.str(b, "vote");
                int n = Codec.integer(new HashMap<>(q), "n", 0);
                store.update(r -> {
                    if (Codec.str(b, "voter").isBlank()) {
                        r.voteRest(meetingId(q), n, Meeting.Vote.parse(v));
                    } else {
                        r.vote(meetingId(q), n, Codec.str(b, "voter"), v.isBlank() ? null : Meeting.Vote.parse(v));
                    }
                });
            }
            case "GET /api/register.html", "GET /api/register.csv" -> {
                Registers.Sheet s = store.read(r -> sheet(r, q, today));
                if (path.endsWith(".csv")) {
                    ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + s.file() + ".csv\"");
                    send(ex, 200, "text/csv; charset=utf-8", Registers.csv(s));
                } else {
                    send(ex, 200, "text/html; charset=utf-8", Registers.html(s, today));
                }
                return;
            }
            default -> {
                sendError(ex, 404, "no such endpoint: " + key);
                return;
            }
        }
        sendJson(ex, 200, state());
    }

    private static Registers.Sheet sheet(Registry r, Map<String, String> q, LocalDate today) {
        String kind = q.getOrDefault("kind", "");
        return switch (kind) {
            case "attendance" -> Registers.attendance(r, r.meeting(meetingId(q)));
            case "voting" -> Registers.voting(r, r.meeting(meetingId(q)));
            default -> Registers.build(kind, r, today);
        };
    }

    private static int meetingId(Map<String, String> q) {
        return Codec.integer(new HashMap<>(q), "id", 0);
    }

    private static LocalDate required(LocalDate d, String what) {
        if (d == null) {
            throw new IllegalArgumentException(what + " is required");
        }
        return d;
    }

    private Map<String, Object> state() {
        LocalDate today = today();
        return store.read(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("today", today.toString());
            m.put("dataFile", store.path().toString());
            m.put("company", Codec.company(r.company()));
            Checker.Summary s = Checker.summary(r, today);
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("activeMembers", s.activeMembers());
            sm.put("ceasedMembers", s.ceasedMembers());
            sm.put("individuals", s.individuals());
            sm.put("institutions", s.institutions());
            sm.put("women", s.women());
            sm.put("womenPercent", s.womenPercent().toPlainString());
            sm.put("smallMarginalPercent", s.smallMarginalPercent().toPlainString());
            Map<String, Object> classes = new LinkedHashMap<>();
            for (FarmerClass c : FarmerClass.values()) {
                classes.put(c.label(), s.classes().get(c));
            }
            sm.put("classes", classes);
            sm.put("issued", s.issued());
            sm.put("paidUp", Text.rupees(s.paidUpPaise()));
            sm.put("directorsInOffice", s.directorsInOffice());
            sm.put("nextDistinctive", r.nextDistinctive());
            m.put("summary", sm);
            List<Object> fs = new ArrayList<>();
            for (Finding f : Checker.check(r, today)) {
                fs.add(Map.of("severity", f.severity().name(), "source", f.source().label(), "message", f.message()));
            }
            m.put("findings", fs);
            m.put("members", Codec.memberRows(r, today));
            List<Object> ledger = new ArrayList<>();
            for (ShareEvent e : r.events()) {
                Map<String, Object> em = Codec.event(e);
                em.put("amount", Text.rupees(e.amountPaise()));
                em.put("fromName", e.fromFolio().isEmpty() ? "" : r.member(e.fromFolio()).name());
                em.put("toName", r.member(e.toFolio()).name());
                ledger.add(em);
            }
            m.put("ledger", ledger);
            List<Object> ds = new ArrayList<>();
            for (Director d : r.directors()) {
                Map<String, Object> dm = Codec.director(d);
                dm.put("kindLabel", d.kind().label());
                dm.put("inOffice", d.inOffice(today));
                ds.add(dm);
            }
            m.put("directors", ds);
            List<Object> mts = new ArrayList<>();
            for (Meeting x : r.meetings()) {
                mts.add(Codec.meetingView(r, x));
            }
            m.put("meetings", mts);
            m.put("registers", Registers.kinds());
            return m;
        });
    }

    // A page on another site could otherwise POST to this loopback port from the owner's browser.
    private static boolean sameOrigin(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin == null) {
            return true;
        }
        return host != null && (origin.equals("http://" + host) || origin.equals("https://" + host));
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY) {
                    throw new IllegalArgumentException("request body too large");
                }
            }
            String s = out.toString(StandardCharsets.UTF_8);
            return s.isBlank() ? new HashMap<>() : Json.parseObject(s);
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return q;
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            String v = eq < 0 ? "" : part.substring(eq + 1);
            q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "error" : message));
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        send(ex, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        var h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        h.set("X-Frame-Options", "DENY");
        boolean head = "HEAD".equals(ex.getRequestMethod());
        ex.sendResponseHeaders(status, head ? -1 : body.length);
        if (!head) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
