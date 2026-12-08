package openmsme.fpo.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerTest {

    @TempDir
    Path dir;

    private Server server;
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        Clock clock = Clock.fixed(Instant.parse("2025-02-01T06:00:00Z"), ZoneOffset.UTC);
        server = new Server(Store.open(dir.resolve("data.json")), clock, new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = "http://127.0.0.1:" + server.address().getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(base + path));
        r.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private Map<String, Object> ok(String method, String path, String body) throws Exception {
        HttpResponse<String> r = call(method, path, body);
        assertEquals(200, r.statusCode(), r.body());
        return Json.parseObject(r.body());
    }

    @Test
    void servesTheInterface() throws Exception {
        HttpResponse<String> r = call("GET", "/", null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("<title>FPO Member &amp; Shareholding Registry"));
        assertEquals(200, call("GET", "/assets/app.js", null).statusCode());
        assertEquals(404, call("GET", "/../pom.xml", null).statusCode());
        assertEquals(404, call("GET", "/nothing.html", null).statusCode());
    }

    @Test
    void fullRoundOfMembersSharesBoardAndAgm() throws Exception {
        ok("PUT", "/api/company", "{\"name\":\"Kaveri FPC Ltd\",\"incorporated\":\"2024-06-01\",\"faceValue\":\"100\","
                + "\"generalQuorum\":\"2\"}");
        for (String n : List.of("Lakshmi", "Ravi", "Geetha")) {
            ok("POST", "/api/member", "{\"name\":\"" + n + "\",\"admitted\":\"2024-06-01\",\"idType\":\"AADHAAR_LAST4\","
                    + "\"idRef\":\"4321\",\"gender\":\"F\"}");
        }
        ok("POST", "/api/land?folio=M0001", "{\"surveyNo\":\"12/1\",\"area\":\"1.5\",\"unit\":\"acre\",\"tenure\":\"OWNED\"}");
        ok("POST", "/api/allot", "{\"folio\":\"M0001\",\"date\":\"2024-06-10\",\"shares\":10,\"authority\":\"BR 1\"}");
        ok("POST", "/api/allot", "{\"folio\":\"M0002\",\"date\":\"2024-06-10\",\"shares\":10,\"authority\":\"BR 1\"}");
        Map<String, Object> s = ok("POST", "/api/transfer", "{\"from\":\"M0001\",\"to\":\"M0003\",\"date\":\"2024-07-01\","
                + "\"shares\":\"4\",\"consideration\":\"400\",\"authority\":\"BM 2\"}");
        Map<?, ?> summary = (Map<?, ?>) s.get("summary");
        assertEquals("20", summary.get("issued").toString());
        assertEquals("2,000.00", summary.get("paidUp"));
        Map<?, ?> m3 = (Map<?, ?>) ((List<?>) s.get("members")).get(2);
        assertEquals("1-4", m3.get("numbers"));
        Map<?, ?> m1 = (Map<?, ?>) ((List<?>) s.get("members")).get(0);
        assertEquals("0.607", m1.get("operatedHa"));
        assertEquals("Marginal", m1.get("class"));

        ok("POST", "/api/meeting", "{\"type\":\"AGM\",\"date\":\"2024-08-20\",\"venue\":\"Hall\"}");
        ok("PUT", "/api/attendance?id=1", "{\"present\":[\"M0001\",\"M0002\",\"M0003\"]}");
        ok("POST", "/api/resolution?id=1", "{\"text\":\"Adopt accounts\",\"kind\":\"ORDINARY\"}");
        ok("PUT", "/api/vote?id=1&n=1", "{\"voter\":\"M0002\",\"vote\":\"AGAINST\"}");
        Map<String, Object> after = ok("PUT", "/api/vote?id=1&n=1", "{\"vote\":\"FOR\"}");
        Map<?, ?> meeting = (Map<?, ?>) ((List<?>) after.get("meetings")).get(0);
        Map<?, ?> result = (Map<?, ?>) ((List<?>) meeting.get("results")).get(0);
        assertEquals("2", result.get("for").toString());
        assertEquals(Boolean.TRUE, result.get("passed"));

        HttpResponse<String> reg = call("GET", "/api/register.html?kind=members", null);
        assertEquals(200, reg.statusCode());
        assertTrue(reg.body().contains("Lakshmi") && reg.body().contains("5-10"));
        HttpResponse<String> csv = call("GET", "/api/register.csv?kind=voting&id=1", null);
        assertEquals(200, csv.statusCode());
        assertTrue(csv.headers().firstValue("Content-Disposition").orElse("").contains("voting-2024-08-20-agm.csv"));
        assertTrue(csv.body().contains("M0002,Ravi,against"));
        assertTrue(Files.readString(dir.resolve("data.json")).contains("\"BM 2\""));
    }

    @Test
    void refusedChangesExplainAndLeaveNothingBehind() throws Exception {
        ok("POST", "/api/member", "{\"name\":\"A\",\"admitted\":\"2024-06-01\"}");
        HttpResponse<String> r = call("POST", "/api/member", "{\"name\":\"\",\"admitted\":\"2024-06-01\"}");
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("member name is required"));
        r = call("POST", "/api/cease?folio=M0001", "{\"date\":\"2024-07-01\",\"reason\":\"\"}");
        assertEquals(400, r.statusCode());
        r = call("POST", "/api/transfer", "{\"from\":\"M0001\",\"to\":\"M0001\",\"date\":\"2024-07-01\",\"shares\":1,"
                + "\"authority\":\"x\"}");
        assertEquals(400, r.statusCode(), "transferor and transferee are the same member");
        Map<String, Object> s = ok("GET", "/api/state", null);
        assertEquals(1, ((List<?>) s.get("members")).size());
        Map<?, ?> m = (Map<?, ?>) ((List<?>) s.get("members")).get(0);
        assertEquals("", m.get("ceased"), "the refused cessation was rolled back");
        assertEquals(404, call("GET", "/api/nothing", null).statusCode());
        assertEquals(400, call("GET", "/api/register.html?kind=bogus", null).statusCode());
    }

    @Test
    void crossOriginWritesAreRefused() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/member"))
                .header("Origin", "https://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"X\",\"admitted\":\"2024-06-01\"}")).build();
        assertEquals(403, client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
    }
}
