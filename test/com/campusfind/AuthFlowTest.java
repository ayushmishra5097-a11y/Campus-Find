package com.campusfind;

import com.campusfind.config.AppConfig;
import com.campusfind.repository.FileUserRepository;
import com.campusfind.repository.FileNotificationRepository;
import com.campusfind.service.*;
import com.campusfind.server.ApiHandler;
import com.campusfind.util.SimpleJson;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.Map;

/** Run from a temporary working directory without production environment variables. */
public class AuthFlowTest {
    static class FakeMail implements EmailService {
        volatile String code;
        int sends;
        public boolean isLiveEmailEnabled() { return true; }
        public void sendNotificationEmail(String a, String b, String c) {}
        public void sendOtpEmail(String email, String value, int ttl, String purpose) {
            code = value;
            sends++;
        }
    }
    static final FakeMail mail = new FakeMail();
    static final HttpClient client = HttpClient.newHttpClient();
    static String url;
    static int checks;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("Check " + (checks+1));
        checks++;
    }
    static Map<String,Object> post(String path, Map<String,Object> body, int expected, boolean cookie) throws Exception {
        var res = client.send(HttpRequest.newBuilder(URI.create(url+path))
            .header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(SimpleJson.stringify(body))).build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode()!=expected) throw new AssertionError(path+" status "+res.statusCode());
        check(res.headers().firstValue("Set-Cookie").isPresent()==cookie);
        check(!res.body().contains("demoOtp") && !res.body().contains("\"token\""));
        return SimpleJson.parseObject(res.body());
    }
    public static void main(String[] args) throws Exception {
        var config = AppConfig.load();
        Path dir = config.getDataDir();
        if (config.isProd() || Files.exists(dir) || System.getenv("DATABASE_URL")!=null)
            throw new IllegalStateException("Run in an empty temporary directory without DATABASE_URL.");
        Files.createDirectories(dir);
        var users = new FileUserRepository(dir.resolve("users.json"));
        var auth = new AuthService(config, users, null, mail,
            new NotificationService(new FileNotificationRepository(dir.resolve("notifications.json"))));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/",new ApiHandler(config,auth,null,null,null,null,null,null));
        url = "http://127.0.0.1:"+server.getAddress().getPort()+"/api/auth/";
        server.start();
        try {
            String email = "student@example.org", pass = "Test password 1";
            var signup = post("send-otp", Map.of("email",email),200,false);
            post("send-otp",Map.of("email",email),429,false);
            var verify = Map.<String,Object>of("challenge",signup.get("challenge"),"code",mail.code);
            var proof = post("verify-otp",verify,200,false);
            post("verify-otp",verify,400,false);
            post("register",Map.of("email",email),400,false);
            post("register",Map.of("proof",proof.get("proof"),"password",pass,"rollNo","QA900",
                "collegeName","QA","phone","0000000000","fullName","Tester","department","CS","semester","3"),201,true);
            var account = users.findByEmail(email).orElseThrow();
            String oldSession = authSession(dir);
            var login = post("login",Map.of("email",email,"password",pass),200,false);
            var valid = Map.<String,Object>of("challenge",login.get("challenge"),"code",mail.code);
            post("verify-login",Map.of("challenge",login.get("challenge"),"code","wrong"),400,false);
            post("verify-login",valid,200,true);
            post("verify-login",valid,400,false);
            post("forgot-password",Map.of("email","unknown@example.org"),200,false);
            check(mail.sends==2);
            var reset = post("forgot-password",Map.of("email",email),200,false);
            var change = Map.<String,Object>of("challenge",reset.get("challenge"),"code",mail.code,"password","New password 2");
            post("verify-login",change,400,false);
            post("reset-password",change,200,false);
            post("reset-password",change,400,false);
            check(auth.getUserFromToken(oldSession).isEmpty());
            post("login",Map.of("email",email,"password",pass),403,false);
            check(com.campusfind.util.SecurityUtil.verify("New password 2",account.getPasswordSalt(),account.getPasswordHash()));
            var fresh = post("login",Map.of("email",email,"password","New password 2"),200,false);
            post("verify-login",Map.of("challenge",fresh.get("challenge"),"code",mail.code),200,true);
            System.out.println("PASS: "+checks+" auth checks");
        } finally { server.stop(0); }
    }
    private static String authSession(Path dir) throws Exception {
        var row = (Map<?,?>)SimpleJson.parseArray(Files.readString(dir.resolve("sessions.json"))).get(0);
        return row.get("token").toString();
    }
}
