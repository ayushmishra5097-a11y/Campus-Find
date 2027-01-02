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
        volatile String code, recipient, purpose;
        volatile int ttl;
        int sends, guidance;
        public boolean isLiveEmailEnabled() { return true; }
        public void sendNotificationEmail(String a, String b, String c) { guidance++; }
        public void sendOtpEmail(String email, String value, int ttl, String purpose) {
            recipient = email;
            this.purpose = purpose;
            this.ttl = ttl;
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
        boolean isolatedProd = config.isProd() && Boolean.getBoolean("test.roles")
                && config.getAdminEmail().equals("owner@example.org")
                && dir.equals(Path.of("data").toAbsolutePath());
        if ((config.isProd() && !isolatedProd) || Files.exists(dir) || System.getenv("DATABASE_URL")!=null)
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
            post("resend-login",Map.of("challenge",login.get("challenge")),429,false);
            post("resend-login",Map.of("challenge",signup.get("challenge")),400,false);
            var valid = Map.<String,Object>of("challenge",login.get("challenge"),"code",mail.code);
            post("verify-login",Map.of("challenge",login.get("challenge"),"code","wrong"),400,false);
            post("verify-login",valid,200,true);
            post("verify-login",valid,400,false);
            post("resend-login",valid,400,false);
            var empty = post("forgot-password",Map.of("email","unknown@example.org"),200,false);
            check(mail.guidance == 1 && users.findByEmail("unknown@example.org").isEmpty());
            post("reset-password",Map.of("challenge",empty.get("challenge"),"code",mail.code,"password","Should never work"),400,false);
            check(mail.sends==2);
            var reset = post("forgot-password",Map.of("email",email),200,false);
            check(reset.keySet().equals(empty.keySet()) && mail.sends == 3);
            post("resend-login",reset,400,false);
            post("forgot-password",Map.of("email",email),429,false);
            var change = Map.<String,Object>of("challenge",reset.get("challenge"),"code",mail.code,"password","New password 2");
            post("verify-login",change,400,false);
            post("reset-password",change,200,false);
            post("reset-password",change,400,false);
            check(auth.getUserFromToken(oldSession).isEmpty());
            post("login",Map.of("email",email,"password",pass),403,false);
            check(com.campusfind.util.SecurityUtil.verify("New password 2",account.getPasswordSalt(),account.getPasswordHash()));
            var fresh = post("login",Map.of("email",email,"password","New password 2"),200,false);
            post("verify-login",Map.of("challenge",fresh.get("challenge"),"code",mail.code),200,true);
            if (Boolean.getBoolean("test.resend")) {
                String second = "another@example.org";
                var pending = post("send-otp",Map.of("email",second),200,false);
                var verified = post("verify-otp",Map.of("challenge",pending.get("challenge"),"code",mail.code),200,false);
                post("register",Map.of("proof",verified.get("proof"),"password",pass,"rollNo","QA901",
                    "collegeName","QA","phone","0000000001","fullName","Tester 2","department","CS","semester","3"),201,true);
                var initial = post("login",Map.of("email",second,"password",pass),200,false);
                String initialCode = mail.code;
                Thread.sleep(30100);
                var resent = post("resend-login",Map.of("challenge",initial.get("challenge")),200,false);
                post("verify-login",Map.of("challenge",initial.get("challenge"),"code",initialCode),400,false);
                post("verify-login",Map.of("challenge",resent.get("challenge"),"code",mail.code),200,true);
            }
            var restored = new FileUserRepository(dir.resolve("users.json"));
            var saved = restored.findByEmail(" STUDENT@EXAMPLE.ORG ").orElseThrow();
            check(saved.isEmailVerified() && com.campusfind.util.SecurityUtil.verify("New password 2",saved.getPasswordSalt(),saved.getPasswordHash()));
            if (config.shouldSeedDemoData() || isolatedProd) testAdminAccess(config,auth,users,dir);
            System.out.println("PASS: "+checks+" auth checks");
        } finally { server.stop(0); }
    }
    private static Map<String,Object> adminRequest(String token, String path, Map<String,Object> body, int status) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(url.replace("/api/auth/", "/api/admin/")+path))
                .header("Cookie","cf_session="+token);
        if (body!=null) builder.header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(SimpleJson.stringify(body)));
        var response = client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
        if (response.statusCode()!=status) throw new AssertionError(path+" expected "+status+" got "+response.statusCode());
        check(!response.body().contains("passwordHash") && !response.body().contains("passwordSalt"));
        return SimpleJson.parseObject(response.body());
    }

    private static String signIn(AuthService auth, String email, String password) {
        var challenge = auth.login(email,password,"local");
        return (String)auth.verifyLogin((String)challenge.get("challenge"),mail.code).get("token");
    }

    private static void testAdminAccess(AppConfig config, AuthService auth, FileUserRepository users, Path dir) throws Exception {
        String ownerEmail = config.isProd() ? config.getAdminEmail() : "admin@campus.edu";
        String owner = signIn(auth,ownerEmail,config.isProd() ? config.getAdminPassword() : "admin123");
        String ownerId = users.findByEmail(ownerEmail).orElseThrow().getId();
        String email = "helper@example.org", pass = "Helper password 1";
        var start = auth.sendEmailOtp(email);
        var proof = auth.verifyEmailOtp((String)start.get("challenge"), mail.code);
        var result = auth.registerStudent(Map.of("proof",proof.get("proof"),"password",pass,"rollNo","QA902",
                "collegeName","QA","phone","0000000002","fullName","Helper","department","CS","semester","3"));
        String student = (String)result.get("token");
        var account = users.findByEmail(email).orElseThrow();
        String id = account.getId();
        var status = account.getIdentityStatus();
        Map<String,Object> grant = Map.of("userId",id,"action","grant","reason","Cover lost property desk");
        Map<String,Object> revoke = Map.of("userId",id,"action","revoke","reason","Shift ended");
        check(Boolean.TRUE.equals(adminRequest(owner,"students",null,200).get("canManageAdmins")));
        adminRequest("","access",grant,401);
        adminRequest(student,"access",grant,403);
        adminRequest(owner,"access",Map.of("userId",ownerId,"action","revoke","reason","Shift ended"),403);
        adminRequest(owner,"access",Map.of("userId",id,"action","SUPER_ADMIN"),400);
        adminRequest(owner,"access",Map.of("userId","missing","action","grant","reason","Cover lost property desk"),404);
        check(!account.isAdmin());
        adminRequest("", "activity", null, 401);
        adminRequest(student, "activity", null, 403);
        adminRequest(owner,"access",Map.of("userId",id,"action","grant"),400);
        check(!account.isAdmin());
        adminRequest(owner,"access",grant,200);
        var events = adminRequest(owner, "activity", null, 200);
        var event = (Map<?,?>)((java.util.List<?>)events.get("entries")).getFirst();
        check(ownerId.equals(event.get("actorId")) && "Super Admin".equals(event.get("role")));
        check("Completed".equals(event.get("status")) && "Cover lost property desk".equals(event.get("reason")));
        check(java.time.Instant.parse(event.get("at").toString()) != null);
        check(account.isAdmin() && auth.getUserFromToken(student).isEmpty());
        adminRequest(owner,"access",grant,409);
        check(new FileUserRepository(dir.resolve("users.json")).findById(id).orElseThrow().isAdmin());
        String helper = signIn(auth,email,pass);
        adminRequest(helper,"activity",null,403);
        adminRequest(helper,"students",null,403);
        String other = users.findByEmail("student@example.org").orElseThrow().getId();
        adminRequest(helper,"students/"+other+"/approve",Map.of("note","Checked"),403);
        adminRequest(helper,"students/"+other+"/reject",Map.of(),403);
        String approval = "students/"+other+"/approve";
        String card = "/api/files/private/synthetic.png";
        var checked = Map.<String,Object>of("reason","Checked the ID","reviewedId",card);
        adminRequest(helper,approval,checked,403);
        var candidate = users.findById(other).orElseThrow();
        String roll = candidate.getRollNo();
        candidate.setRollNo("");
        candidate.setIdCardProofPath(card);
        var queue = adminRequest(helper,"students?filter=ID_REVIEW",null,200).toString();
        check(queue.contains(card) && !queue.contains("phone") && !queue.contains("email"));
        check(auth.canViewId(auth.requireAdmin(helper),card));
        adminRequest(helper,approval,Map.of("reason","Review","reviewedId","previous"),409);
        String reject = "students/"+other+"/reject";
        adminRequest(helper,reject,Map.of("reviewedId",card,"reason","   "),400);
        adminRequest(owner,reject,Map.of("reviewedId",card),400);
        adminRequest(helper,reject,Map.of("reviewedId","previous","reason","Blurry"),409);
        String feedback = "The name is blurry. Please retake the photo in daylight.";
        adminRequest(helper,reject,Map.of("reviewedId",card,"reason",feedback),200);
        check(candidate.getIdentityStatus().name().equals("REJECTED") && feedback.equals(candidate.getIdentityNote()));
        check(!auth.canViewId(auth.requireAdmin(helper),card));
        adminRequest(helper,approval,checked,403);
        candidate.setIdentityStatus(com.campusfind.model.IdentityStatus.PENDING_REVIEW);
        candidate.setIdCardProofPath("/api/files/private/replacement.png");
        adminRequest(helper,reject,checked,409);
        var approved = adminRequest(helper,approval,Map.of("reviewedId",candidate.getIdCardProofPath(),"reason","Checked ID"),200);
        check(!approved.toString().contains("phone") && candidate.isIdentityVerified());
        check(!auth.canViewId(auth.requireAdmin(helper),card));
        adminRequest(owner,"students/"+other+"/unverify",Map.of("reason","Test pending review"),200);
        candidate.setRollNo(roll);
        candidate.setIdCardProofPath("");
        users.save(candidate);
        adminRequest(helper,"access",revoke,403);
        adminRequest(helper,"access",Map.of("userId",ownerId,"action","revoke","reason","Shift ended"),403);
        adminRequest(helper,"access",Map.of("userId",users.findByEmail("student@example.org").orElseThrow().getId(),"action","grant","reason","Cover lost property desk"),403);
        adminRequest(helper,"students/"+ownerId+"/reject",Map.of(),403);
        String undo = "students/" + other + "/unverify";
        var reason = Map.<String,Object>of("reason","Matched the wrong student");
        adminRequest(owner,"students/"+other+"/approve",Map.of("note","Confirmed with college"),200);
        var limited = adminRequest(helper,"students?filter=VERIFIED",null,200);
        check(Boolean.FALSE.equals(limited.get("canManageAdmins")));
        check(limited.toString().contains(other) && !limited.toString().contains("idCardProofPath")
                && !limited.toString().contains("email") && !limited.toString().contains("identityNote"));
        adminRequest(helper,"students?filter=ADMIN",null,403);
        adminRequest("",undo,reason,401);
        adminRequest(helper,"students/"+ownerId+"/unverify",reason,403);
        adminRequest(owner,"students/"+id+"/unverify",reason,403);
        adminRequest(helper,undo,Map.of(),400);
        check(auth.isVerifiedParticipant(other));
        adminRequest(helper,undo,reason,200);
        check(!auth.isVerifiedParticipant(other));
        var history = adminRequest(owner,"activity?q=wrong",null,200);
        check(history.toString().contains("Removed student verification") && history.toString().contains(id));
        adminRequest(helper,undo,reason,409);
        adminRequest(helper,"students/"+other+"/approve",reason,403);
        adminRequest(owner,"students/"+other+"/approve",Map.of("note","Identity confirmed again"),200);
        adminRequest(owner,undo,reason,200);
        check(!auth.isVerifiedParticipant(other));
        check(auth.requireAdmin(owner).getId().equals(ownerId));
        adminRequest(owner,"access",revoke,200);
        adminRequest(helper,"students",null,401);
        var restored = new FileUserRepository(dir.resolve("users.json"));
        var saved = restored.findById(id).orElseThrow();
        check(!saved.isAdmin() && saved.getIdentityStatus()==status);
        adminRequest(owner,"students/"+id+"/approve",Map.of(),400);
        adminRequest(owner,"students/"+id+"/approve",Map.of("note","Confirmed in person"),200);
        check(account.isIdentityVerified() && account.getIdentityNote().startsWith("Manual verification"));
        adminRequest(owner,"students/"+id+"/reject",Map.of("note","already verified"),409);
        var restart = new AuthService(config,restored,null,mail,new NotificationService(
                new FileNotificationRepository(dir.resolve("notifications.json"))));
        check(restart.getUserFromToken(helper).isEmpty() && restart.getUserFromToken(student).isEmpty());
        check(Boolean.TRUE.equals(restart.managementView(owner, "", "ALL", 1).get("canManageAdmins")));
        check(!restart.requireUser(signIn(restart,email,pass)).isAdmin());

        // Use the real reset endpoints with a captured test mailbox and a fresh password.
        int count = mail.sends;
        var challenge = post("forgot-password", Map.of("email", " " + ownerEmail.toUpperCase(java.util.Locale.ROOT) + " "), 200, false);
        String code = mail.code;
        check(ownerEmail.equals(mail.recipient) && "reset".equals(mail.purpose) && mail.sends == count+1);
        check(code.matches("[0-9]{6}") && mail.ttl == 10 && !challenge.containsKey("code"));
        post("forgot-password", Map.of("email",ownerEmail),429,false);
        String fresh = com.campusfind.util.SecurityUtil.generateSessionToken();
        var reset = Map.<String,Object>of("challenge",challenge.get("challenge"),"code",code,
                "email",email,"password",fresh);
        post("verify-login", reset, 400, false);
        post("reset-password", Map.of("challenge",challenge.get("challenge"),"code",code,"password","short"),400,false);
        post("reset-password", Map.of("challenge",challenge.get("challenge"),"code","incorrect","password",fresh),400,false);
        check(auth.requireAdmin(owner).getId().equals(ownerId));
        post("reset-password",reset,200,false);
        post("reset-password",reset,400,false);
        adminRequest(owner,"students",null,401);
        String oldPassword = config.isProd() ? config.getAdminPassword() : "admin123";
        post("login",Map.of("email",ownerEmail,"password",oldPassword),403,false);
        String newToken = signIn(auth,ownerEmail,fresh);
        check(Boolean.TRUE.equals(adminRequest(newToken,"students",null,200).get("canManageAdmins")));
        var disk = new FileUserRepository(dir.resolve("users.json"));
        var restarted = new AuthService(config,disk,null,mail,new NotificationService(
                new FileNotificationRepository(dir.resolve("notifications.json"))));
        check(restarted.getUserFromToken(owner).isEmpty());
        check(restarted.requireAdmin(newToken).getId().equals(ownerId));
        try {
            restarted.login(ownerEmail,oldPassword,"local");
            throw new AssertionError("Old owner password accepted after restart");
        } catch (com.campusfind.exception.UnauthorizedException expected) { check(true); }
        String afterRestart = signIn(restarted,ownerEmail,fresh);
        check(Boolean.TRUE.equals(restarted.managementView(afterRestart, "", "ALL", 1).get("canManageAdmins")));
        check(!restarted.requireUser(signIn(restarted,email,pass)).isAdmin());
        var retry = restarted.forgotPassword(ownerEmail);
        String validCode = mail.code;
        for (int i=0;i<6;i++) {
            try {
                restarted.resetPassword((String)retry.get("challenge"),i==5 ? validCode : "incorrect", fresh);
                throw new AssertionError("Reset accepted after invalid attempts");
            } catch (com.campusfind.exception.ValidationException expected) { check(true); }
        }
        check(restarted.requireAdmin(afterRestart).getId().equals(ownerId));

    }
    private static String authSession(Path dir) throws Exception {
        var row = (Map<?,?>)SimpleJson.parseArray(Files.readString(dir.resolve("sessions.json"))).get(0);
        return row.get("token").toString();
    }
}
