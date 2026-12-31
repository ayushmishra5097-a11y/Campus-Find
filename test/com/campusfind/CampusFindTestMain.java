package com.campusfind;

import com.campusfind.model.LostItem;
import com.campusfind.model.FoundItem;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.CampusLocation;
import com.campusfind.exception.ValidationException;
import com.campusfind.service.LocalStorageService;
import com.campusfind.repository.FileItemRepository;
import com.campusfind.service.MatchingService;
import com.campusfind.util.PostgresJsonStore;
import com.campusfind.util.PostgresJsonStoreParsingTest;
import com.campusfind.util.SecurityUtil;
import com.campusfind.util.SimpleJson;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

public class CampusFindTestMain {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        testPasswordHashing();
        testMatchingAlgorithm();
        testJsonRoundTrip();
        testImageContentValidation();
        testPostgresUrlNormalization();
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
        check(score >= 60, "matching lost and found reports should produce a strong score");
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

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
}
