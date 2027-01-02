package com.campusfind;

import com.campusfind.model.LostItem;
import com.campusfind.model.FoundItem;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.CampusLocation;
import com.campusfind.exception.ValidationException;
import com.campusfind.service.LocalStorageService;
import com.campusfind.server.StaticFileHandler;
import com.campusfind.repository.FileItemRepository;
import com.campusfind.service.MatchingService;
import com.campusfind.util.PostgresJsonStore;
import com.campusfind.util.PostgresJsonStoreParsingTest;
import com.campusfind.util.SecurityUtil;
import com.campusfind.util.SimpleJson;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CampusFindTestMain {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        testPasswordHashing();
        testMatchingAlgorithm();
        testJsonRoundTrip();
        testImageContentValidation();
        testPostgresUrlNormalization();
        testStaticAssetDelivery();
        System.out.println("PASS: " + assertions + " CampusFind assertions");
    }

    private static void testPasswordHashing() {
        String salt = SecurityUtil.generateSalt();
        String hash = SecurityUtil.hashWithSalt("student123", salt);
        check(hash.startsWith("pbkdf2$"), "new password hashes must use PBKDF2");
        check(SecurityUtil.verify("student123", salt, hash), "correct password must verify");
        check(!SecurityUtil.verify("wrong-password", salt, hash), "wrong password must be rejected");
    }

    private static void testMatchingAlgorithm() throws Exception {
        Path temp = Files.createTempDirectory("campusfind-test");
        FileItemRepository repo = new FileItemRepository(temp.resolve("items.json"));
        MatchingService matching = new MatchingService(repo);

        LostItem lost = new LostItem();
        lost.setId("LST-TEST");
        lost.setTitle("Casio Scientific Calculator");
        lost.setDescription("Black calculator with initials AK");
        lost.setCategory(ItemCategory.STATIONERY);
        lost.setLocation(CampusLocation.LIBRARY);
        lost.setLocationDetail("Second floor");
        lost.setCreatedAt(Instant.now().toString());
        repo.save(lost);

        FoundItem found = new FoundItem();
        found.setId("FND-TEST");
        found.setTitle("Black Casio Calculator");
        found.setDescription("Casio calculator found with initials AK");
        found.setCategory(ItemCategory.STATIONERY);
        found.setLocation(CampusLocation.LIBRARY);
        found.setLocationDetail("Second floor");
        found.setVerificationQuestion("Initials?");
        found.setCreatedAt(Instant.now().toString());
        repo.save(found);

        int score = matching.findTopMatches(35).stream()
                .filter(m -> "LST-TEST".equals(m.toMap().get("lostItemId")))
                .findFirst()
                .orElseThrow()
                .getScore();
        check(score >= 70, "matching lost and found reports should produce a strong score");
        lost.setCategory(ItemCategory.ELECTRONICS);
        found.setCategory(ItemCategory.ELECTRONICS);
        lost.setTitle("Black Dell laptop");
        found.setTitle("Black Dell laptop charger");
        lost.setDescription("Black Dell device on library desk");
        found.setDescription(lost.getDescription());
        check(matching.findTopMatches(0).isEmpty(), "same brand, colour, place and category cannot override item type");
        found.setTitle("Earbuds");
        found.setLocation(CampusLocation.OTHER);
        found.setDescription("");
        check(matching.findMatchesForItem(lost).isEmpty(), "electronics alone is insufficient");
        found.setTitle("Laptop");
        check(matching.findTopMatches(0).isEmpty(), "type and category alone are insufficient");
        found.setTitle("Black laptop");
        check(matching.findTopMatches(0).size()==1, "type, colour and category qualify");
        FoundItem stronger = new FoundItem();
        stronger.setId("FND-STRONG");
        stronger.setTitle("Black Dell laptop");
        stronger.setCategory(ItemCategory.ELECTRONICS);
        stronger.setLocation(CampusLocation.LIBRARY);
        stronger.setDescription("Dell computer");
        stronger.setCreatedAt(Instant.now().toString());
        repo.save(stronger);
        var winners = matching.findTopMatches(0);
        check(winners.size()==1 && winners.getFirst().toMap().get("foundItemId").equals(stronger.getId()),
                "only the strongest qualifying pair is shown");
        check(matching.findMatchesForItem(found).isEmpty() && matching.findMatchesForItem(stronger).size()==1,
                "detail and overview agree");
        stronger.setTitle("Red Dell laptop");
        check(matching.findMatchesForItem(stronger).isEmpty(), "conflicting colours");
        stronger.setTitle("Black Dell laptop A123");
        lost.setTitle("Black Dell laptop A345");
        check(matching.findMatchesForItem(stronger).isEmpty(), "conflicting model numbers");
        lost.setStatus(com.campusfind.model.ItemStatus.RETURNED);
        check(matching.findTopMatches(0).isEmpty(), "returned reports are excluded");
    }

    private static void testJsonRoundTrip() {
        Map<String, Object> input = Map.of("title", "Wallet", "status", "OPEN");
        Map<String, Object> parsed = SimpleJson.parseObject(SimpleJson.stringify(input));
        check("Wallet".equals(SimpleJson.str(parsed, "title")), "SimpleJson must preserve string values");
        check("OPEN".equals(SimpleJson.str(parsed, "status")), "SimpleJson must preserve status values");
    }

    private static void testImageContentValidation() throws Exception {
        Path temp = Files.createTempDirectory("campusfind-image-test");
        LocalStorageService storage = new LocalStorageService(temp);
        boolean rejected = false;
        try {
            storage.savePrivateEvidence("data:image/png;base64,SGVsbG8=");
        } catch (ValidationException e) {
            rejected = true;
        } finally {
            Files.deleteIfExists(temp.resolve("private"));
            Files.deleteIfExists(temp.resolve("items"));
            Files.deleteIfExists(temp);
        }
        check(rejected, "image MIME declarations must not bypass binary signature validation");
    }

    private static void testPostgresUrlNormalization() {
        String neonUrl = "postgresql://user:dummy@ep-example.neon.tech/campus?sslmode=require&channel_binding=require";
        check(
                "jdbc:postgresql://ep-example.neon.tech:5432/campus?sslmode=require"
                        .equals(PostgresJsonStore.toJdbcUrl(neonUrl)),
                "Neon PostgreSQL URLs must produce a credential-free JDBC URL with the default port"
        );
        check(
                "jdbc:postgresql://db.example:6543/campus?sslmode=verify-full"
                        .equals(PostgresJsonStore.toJdbcUrl(
                                "jdbc:postgresql://user:dummy@db.example:6543/campus?sslmode=verify-full")),
                "existing stronger TLS mode must be retained"
        );
        assertions += PostgresJsonStoreParsingTest.run();

        boolean blankRejected = false;
        try {
            PostgresJsonStore.toJdbcUrl(" ");
        } catch (IllegalArgumentException e) {
            blankRejected = true;
        }
        check(blankRejected, "blank database URLs must be rejected before connecting");

        boolean insecureRejected = false;
        try {
            PostgresJsonStore.toJdbcUrl("postgresql://user:dummy@db.example/campus?sslmode=disable");
        } catch (IllegalArgumentException e) {
            insecureRejected = true;
        }
        check(insecureRejected, "database URLs without required TLS must be rejected");
    }

    private static void testStaticAssetDelivery() throws Exception {
        String publicUrl = "https://campusfind.example";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new StaticFileHandler(Path.of("public"), "/", true, publicUrl));
        server.start();
        try {
            HttpClient client = HttpClient.newHttpClient();
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            HttpResponse<String> page = client.send(
                    HttpRequest.newBuilder(base.resolve("/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            check(page.statusCode() == 200, "the landing page must be served successfully");
            check("no-cache".equals(page.headers().firstValue("Cache-Control").orElse("")),
                    "HTML must revalidate so it can select matching assets");
            check(page.body().contains(".hidden, [hidden] { display: none !important; }"),
                    "initial hidden states must remain protected if external CSS fails");
            check(page.body().contains(".tab-panel:not(.active) { display: none !important; }"),
                    "inactive and unauthorized panels must remain hidden without external CSS");

            String stylesUrl = versionedAssetUrl(page.body(), "styles.css");
            String appUrl = versionedAssetUrl(page.body(), "app.js");
            for (Map.Entry<String, String> asset : Map.of(
                    stylesUrl, "text/css",
                    appUrl, "application/javascript"
            ).entrySet()) {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(base.resolve(asset.getKey())).GET().build(),
                        HttpResponse.BodyHandlers.ofString()
                );
                check(response.statusCode() == 200, "versioned static assets must be served");
                check(response.headers().firstValue("Content-Type").orElse("").startsWith(asset.getValue()),
                        "versioned static assets must use the correct MIME type");
                check(response.headers().firstValue("Cache-Control").orElse("")
                                .equals("public, max-age=31536000, immutable"),
                        "content-hashed assets may be cached immutably");
            }

            HttpResponse<String> staleAsset = client.send(
                    HttpRequest.newBuilder(base.resolve("/styles.css?v=stale")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            check("no-cache".equals(staleAsset.headers().firstValue("Cache-Control").orElse("")),
                    "unmatched asset versions must not be cached immutably");
            HttpResponse<String> missingAsset = client.send(
                    HttpRequest.newBuilder(base.resolve("/missing.css")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            check(missingAsset.statusCode() == 404, "missing asset paths must not fall back to HTML");
            HttpResponse<String> route = client.send(
                    HttpRequest.newBuilder(base.resolve("/student/home")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            check(route.statusCode() == 200 && route.body().contains("<!DOCTYPE html>"),
                    "extensionless client routes must retain the HTML fallback");
        } finally {
            server.stop(0);
        }
    }

    private static String versionedAssetUrl(String html, String filename) {
        Matcher matcher = Pattern.compile("/" + Pattern.quote(filename) + "\\?v=([a-f0-9]{64})").matcher(html);
        if (!matcher.find()) {
            throw new AssertionError("HTML must include a SHA-256 asset version for " + filename);
        }
        return "/" + filename + "?v=" + matcher.group(1);
    }

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
}
