package com.campusfind.service;

import com.campusfind.config.AppConfig;
import com.campusfind.exception.CampusFindException;
import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.UnauthorizedException;
import com.campusfind.exception.ValidationException;
import com.campusfind.model.IdentityStatus;
import com.campusfind.model.User;
import com.campusfind.repository.FileUserRepository;
import com.campusfind.util.JsonFileStore;
import com.campusfind.util.SecurityUtil;
import com.campusfind.util.SimpleJson;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.regex.Pattern;

/**
 * Handles student email OTP verification, separated college identity verification,
 * login rate limiting, PBKDF2 password hashing, session persistence, and RBAC.
 */
public class AuthService {
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final long OTP_TTL_MILLIS = 10 * 60 * 1000L;
    private static final int OTP_MAX_ATTEMPTS = 5;
    private static final long SESSION_TTL_MILLIS = 24 * 60 * 60 * 1000L;
    private static final Set<String> DEMO_ACCOUNT_EMAILS = Set.of(
            "student@campus.edu",
            "admin@campus.edu"
    );

    private record OtpEntry(String code, long expiresAtMillis, boolean verified, int attempts) {}
    private record SessionEntry(String userId, long expiresAtMillis) {}

    private final AppConfig config;
    private final FileUserRepository userRepo;
    private final StorageService storageService;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final Path sessionsFile;

    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();
    private final Map<String, SessionEntry> sessions = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> loginFailures = new ConcurrentHashMap<>();

    public AuthService(AppConfig config,
                       FileUserRepository userRepo,
                       StorageService storageService,
                       EmailService emailService,
                       NotificationService notificationService) {
        this.config = config;
        this.userRepo = userRepo;
        this.storageService = storageService;
        this.emailService = emailService;
        this.notificationService = notificationService;
        this.sessionsFile = config.getDataDir().resolve("sessions.json");
        loadSessions();
        ensureBootstrapAccounts();
    }

    public Map<String, Object> sendEmailOtp(String rawEmail) {
        String email = validateEmail(rawEmail);
        if (config.isProd() && !emailService.isLiveEmailEnabled()) {
            throw new CampusFindException("Student email verification is not configured.", 503);
        }
        if (userRepo.findByEmail(email).isPresent()) {
            throw new ValidationException("An account with this email already exists. Please sign in instead.");
        }
        String code = SecurityUtil.generateNumericCode(6);
        long expiresAt = System.currentTimeMillis() + OTP_TTL_MILLIS;
        otpStore.put(email, new OtpEntry(code, expiresAt, false, 0));

        try {
            emailService.sendOtpEmail(email, code, 10);
        } catch (RuntimeException e) {
            otpStore.remove(email);
            throw e;
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("email", email);
        res.put("expiresInMinutes", 10);
        res.put("institutional", isInstitutionalEmail(email));
        // Security (Audit S2): demoOtp is ONLY returned when APP_ENV=dev AND ALLOW_DEMO_OTP=true
        if (config.allowDemoOtp()) {
            res.put("demoOtp", code);
        }
        res.put("message", emailService.isLiveEmailEnabled()
                ? "Verification code sent to " + email + ". Please check your inbox."
                : "Verification code generated for " + email + " (valid for 10 minutes).");
        return res;
    }

    public Map<String, Object> verifyEmailOtp(String rawEmail, String rawCode) {
        String email = validateEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();
        OtpEntry entry = otpStore.get(email);

        if (entry == null) {
            throw new ValidationException("Please request a verification code first.");
        }
        if (System.currentTimeMillis() > entry.expiresAtMillis()) {
            otpStore.remove(email);
            throw new ValidationException("Verification code expired. Please request a new one.");
        }
        if (entry.attempts() >= OTP_MAX_ATTEMPTS) {
            otpStore.remove(email);
            throw new ValidationException("Too many incorrect attempts. Please request a new verification code.");
        }
        if (!entry.code().equals(code)) {
            otpStore.put(email, new OtpEntry(entry.code(), entry.expiresAtMillis(), false, entry.attempts() + 1));
            int remaining = OTP_MAX_ATTEMPTS - (entry.attempts() + 1);
            throw new ValidationException("Incorrect verification code (" + remaining + " attempts left).");
        }

        otpStore.put(email, new OtpEntry(entry.code(), entry.expiresAtMillis(), true, entry.attempts()));
        boolean institutional = isInstitutionalEmail(email);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("email", email);
        res.put("verified", true);
        res.put("institutional", institutional);
        res.put("message", institutional
                ? "Institutional email verified! Your student identity will be auto-verified."
                : "Email verified! Complete your college details (Admin can verify your student ID).");
        return res;
    }

    public Map<String, Object> registerStudent(Map<String, Object> body) {
        String email = validateEmail(SimpleJson.str(body, "email"));
        OtpEntry entry = otpStore.get(email);
        if (entry == null || !entry.verified() || System.currentTimeMillis() > entry.expiresAtMillis()) {
            throw new ValidationException("Please verify your email address with the 6-digit OTP first.");
        }
        if (userRepo.findByEmail(email).isPresent()) {
            throw new ValidationException("This email is already registered.");
        }

        String password = SimpleJson.str(body, "password");
        if (password.length() < 6) {
            throw new ValidationException("Password must be at least 6 characters long.");
        }

        String fullName = requireNonBlank(SimpleJson.str(body, "fullName"), "Full name");
        String rollNo = requireNonBlank(SimpleJson.str(body, "rollNo"), "Registration / Roll number");
        if (userRepo.findByRollNo(rollNo).isPresent()) {
            throw new ValidationException("Registration number '" + rollNo + "' is already registered.");
        }
        String department = requireNonBlank(SimpleJson.str(body, "department"), "Department / Branch");
        String semester = requireNonBlank(SimpleJson.str(body, "semester"), "Semester / Year");
        String collegeName = requireNonBlank(SimpleJson.str(body, "collegeName"), "College name");
        String phone = requireNonBlank(SimpleJson.str(body, "phone"), "Phone number");

        // Store ID card privately so anonymous users can NEVER access it!
        String idCardDataUrl = SimpleJson.str(body, "idCardDataUrl");
        String idCardPath = idCardDataUrl.isEmpty() ? "" : storageService.savePrivateEvidence(idCardDataUrl);

        // Separate email ownership verification from college student identity verification (Audit U4)
        boolean institutional = isInstitutionalEmail(email);
        IdentityStatus idStatus = institutional ? IdentityStatus.VERIFIED : IdentityStatus.PENDING_REVIEW;

        User user = new User();
        user.setId(userRepo.nextId());
        user.setFullName(fullName);
        user.setEmail(email);
        user.setEmailVerified(true);
        user.setIdentityStatus(idStatus);
        user.setIdentityNote(institutional
                ? "Auto-verified via institutional email domain."
                : "Pending Campus Admin review of college ID details.");
        user.setRollNo(rollNo.toUpperCase());
        user.setDepartment(department);
        user.setSemester(semester);
        user.setCollegeName(collegeName);
        user.setPhone(phone);
        user.setIdCardProofPath(idCardPath);
        user.setRole(User.ROLE_STUDENT);

        String salt = SecurityUtil.generateSalt();
        user.setPasswordSalt(salt);
        user.setPasswordHash(SecurityUtil.hashWithSalt(password, salt));
        user.setCreatedAt(Instant.now().toString());
        userRepo.save(user);

        otpStore.remove(email);
        String token = createSession(user);

        notificationService.notifyUser(
                user.getId(),
                "VERIFICATION",
                institutional ? "Welcome — Student Identity Verified!" : "Welcome — Account Created",
                institutional
                        ? "Your institutional email verified your student profile automatically. You can now report and claim items."
                        : "Your email is verified. Your college ID credentials are queued for Admin verification; you can browse and report items right away.",
                ""
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("user", user.toPublicMap());
        res.put("message", "Welcome to CampusFind, " + user.getFullName() + "!");
        return res;
    }

    public Map<String, Object> login(String rawEmail, String password, String clientIp) {
        String email = validateEmail(rawEmail);
        String rateKey = email + "|" + (clientIp != null ? clientIp : "local");
        checkRateLimit(rateKey);

        if (password == null || password.isBlank()) {
            throw new ValidationException("Password is required.");
        }
        if (isDisabledProductionDemoAccount(email)) {
            recordLoginFailure(rateKey);
            throw new UnauthorizedException("Invalid email or password.");
        }

        User user = userRepo.findByEmail(email).orElse(null);
        if (user == null || !SecurityUtil.verify(password, user.getPasswordSalt(), user.getPasswordHash())) {
            recordLoginFailure(rateKey);
            throw new UnauthorizedException("Invalid email or password.");
        }

        // Transparently upgrade legacy SHA-256 hash to PBKDF2WithHmacSHA256 on successful login!
        if (SecurityUtil.needsRehash(user.getPasswordHash())) {
            String newSalt = SecurityUtil.generateSalt();
            user.setPasswordSalt(newSalt);
            user.setPasswordHash(SecurityUtil.hashWithSalt(password, newSalt));
            userRepo.save(user);
        }

        loginFailures.remove(rateKey);
        String token = createSession(user);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("user", user.toPublicMap());
        res.put("message", "Signed in as " + user.getFullName() + ".");
        return res;
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            sessions.remove(token.trim());
            persistSessions();
        }
    }

    public Optional<User> getUserFromToken(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        SessionEntry entry = sessions.get(token.trim());
        if (entry == null) return Optional.empty();
        if (System.currentTimeMillis() > entry.expiresAtMillis()) {
            sessions.remove(token.trim());
            persistSessions();
            return Optional.empty();
        }
        return userRepo.findById(entry.userId());
    }

    public User requireUser(String token) {
        return getUserFromToken(token)
                .orElseThrow(() -> new CampusFindException("Please sign in to continue.", 401));
    }

    public User requireAdmin(String token) {
        User user = requireUser(token);
        if (!user.isAdmin()) {
            throw new UnauthorizedException("Campus Admin access required.");
        }
        return user;
    }

    public User updateProfile(User currentUser, Map<String, Object> body) {
        String phone = SimpleJson.str(body, "phone");
        if (!phone.isEmpty()) currentUser.setPhone(phone);
        String sem = SimpleJson.str(body, "semester");
        if (!sem.isEmpty()) currentUser.setSemester(sem);
        String dept = SimpleJson.str(body, "department");
        if (!dept.isEmpty()) currentUser.setDepartment(dept);

        String idCardDataUrl = SimpleJson.str(body, "idCardDataUrl");
        if (!idCardDataUrl.isEmpty()) {
            String path = storageService.savePrivateEvidence(idCardDataUrl);
            currentUser.setIdCardProofPath(path);
            if (currentUser.getIdentityStatus() == IdentityStatus.REJECTED) {
                currentUser.setIdentityStatus(IdentityStatus.PENDING_REVIEW);
                currentUser.setIdentityNote("Resubmitted college ID card for Admin review.");
            }
        }
        return userRepo.save(currentUser);
    }

    public List<User> listPendingIdentityUsers() {
        return userRepo.findAll().stream()
                .filter(u -> !u.isAdmin() && u.getIdentityStatus() == IdentityStatus.PENDING_REVIEW)
                .toList();
    }

    public List<User> listAllStudents() {
        return userRepo.findAll().stream()
                .filter(u -> !u.isAdmin())
                .toList();
    }

    public User reviewStudentIdentity(String userId, boolean approve, String note) {
        User student = userRepo.findById(userId)
                .orElseThrow(() -> new ItemNotFoundException("Student not found: " + userId));
        student.setIdentityStatus(approve ? IdentityStatus.VERIFIED : IdentityStatus.REJECTED);
        student.setIdentityNote(note != null ? note.trim() : "");
        userRepo.save(student);

        notificationService.notifyUser(
                student.getId(),
                "VERIFICATION",
                approve ? "College ID Verified" : "College ID Needs Attention",
                approve
                        ? "Campus Admin approved your college identity credentials."
                        : "Your college ID verification was declined. " + (note != null ? note : "Please update your ID photo in Profile."),
                ""
        );
        return student;
    }

    public long countRegisteredStudents() {
        return userRepo.findAll().stream().filter(u -> !u.isAdmin()).count();
    }

    public boolean isInstitutionalEmail(String email) {
        String lower = email == null ? "" : email.toLowerCase();
        return config.getInstitutionalDomains().stream().anyMatch(lower::endsWith);
    }

    private void checkRateLimit(String key) {
        long windowMs = config.getLoginWindowMinutes() * 60L * 1000L;
        long cutoff = System.currentTimeMillis() - windowMs;
        Deque<Long> deque = loginFailures.get(key);
        if (deque == null) return;
        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst() < cutoff) {
                deque.pollFirst();
            }
            if (deque.size() >= config.getMaxLoginAttempts()) {
                throw new CampusFindException(
                        "Too many failed login attempts. Please wait " + config.getLoginWindowMinutes() + " minutes and try again.",
                        429
                );
            }
        }
    }

    private void recordLoginFailure(String key) {
        Deque<Long> deque = loginFailures.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (deque) {
            deque.addLast(System.currentTimeMillis());
        }
    }

    private synchronized String createSession(User user) {
        String token = SecurityUtil.generateSessionToken();
        sessions.put(token, new SessionEntry(user.getId(), System.currentTimeMillis() + SESSION_TTL_MILLIS));
        persistSessions();
        return token;
    }

    private void loadSessions() {
        String content = JsonFileStore.readOrEmpty(sessionsFile);
        if (content.isBlank()) return;
        try {
            long now = System.currentTimeMillis();
            for (Object row : SimpleJson.parseArray(content)) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) rawMap;
                    String token = SimpleJson.str(m, "token");
                    String userId = SimpleJson.str(m, "userId");
                    Object exp = m.get("expiresAt");
                    long expiresAt = exp instanceof Number n ? n.longValue() : 0L;
                    if (!token.isEmpty() && !userId.isEmpty() && expiresAt > now) {
                        sessions.put(token, new SessionEntry(userId, expiresAt));
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Warning: could not restore sessions: " + e.getMessage());
        }
    }

    private void persistSessions() {
        long now = System.currentTimeMillis();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, SessionEntry> e : sessions.entrySet()) {
            if (e.getValue().expiresAtMillis() > now) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("token", e.getKey());
                row.put("userId", e.getValue().userId());
                row.put("expiresAt", e.getValue().expiresAtMillis());
                rows.add(row);
            }
        }
        JsonFileStore.writeListAtomic(sessionsFile, rows);
    }

    private String validateEmail(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase();
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new ValidationException("Please enter a valid email address.");
        }
        return email;
    }

    private String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(fieldName + " is required.");
        }
        return value.trim();
    }

    private boolean isDisabledProductionDemoAccount(String email) {
        return config.isProd()
                && DEMO_ACCOUNT_EMAILS.contains(email)
                && !email.equalsIgnoreCase(config.getAdminEmail().trim());
    }

    private int revokeSessionsForUser(String userId) {
        int previousSize = sessions.size();
        sessions.entrySet().removeIf(entry -> entry.getValue().userId().equals(userId));
        return previousSize - sessions.size();
    }

    /**
     * In DEV mode only: ensures demo accounts exist.
     * In PROD mode, the configured administrator credentials are authoritative.
     */
    private void ensureBootstrapAccounts() {
        if (config.isProd()) {
            String configuredEmail = config.getAdminEmail();
            String adminPassword = config.getAdminPassword();
            if (configuredEmail.isBlank() || adminPassword.isBlank()) {
                throw new IllegalStateException("Production requires ADMIN_EMAIL and ADMIN_PASSWORD.");
            }
            if (adminPassword.length() < 12) {
                throw new IllegalStateException("Production ADMIN_PASSWORD must be at least 12 characters.");
            }

            String adminEmail = validateEmail(configuredEmail);
            User admin = userRepo.findByEmail(adminEmail).orElse(null);
            boolean newAdmin = admin == null;
            if (newAdmin) {
                admin = new User();
                admin.setId(userRepo.nextId());
                admin.setFullName("Campus Admin");
                admin.setEmail(adminEmail);
                admin.setRollNo("ADMIN-01");
                admin.setDepartment("Administration");
                admin.setSemester("Staff");
                admin.setCollegeName("CampusFind");
                admin.setPhone("");
                admin.setCreatedAt(Instant.now().toString());
            }

            boolean passwordChanged = !SecurityUtil.verify(
                    adminPassword,
                    admin.getPasswordSalt(),
                    admin.getPasswordHash()
            );
            boolean accessChanged = !admin.isAdmin();
            boolean changed = newAdmin || passwordChanged || accessChanged
                    || !adminEmail.equalsIgnoreCase(admin.getEmail())
                    || !admin.isEmailVerified()
                    || admin.getIdentityStatus() != IdentityStatus.VERIFIED;
            if (passwordChanged) {
                String salt = SecurityUtil.generateSalt();
                admin.setPasswordSalt(salt);
                admin.setPasswordHash(SecurityUtil.hashWithSalt(adminPassword, salt));
            }
            admin.setEmail(adminEmail);
            admin.setEmailVerified(true);
            admin.setIdentityStatus(IdentityStatus.VERIFIED);
            admin.setRole(User.ROLE_ADMIN);
            if (changed) {
                userRepo.save(admin);
            }

            boolean sessionsChanged = false;
            if (!newAdmin && (passwordChanged || accessChanged)) {
                sessionsChanged |= revokeSessionsForUser(admin.getId()) > 0;
            }
            for (String demoEmail : DEMO_ACCOUNT_EMAILS) {
                if (!demoEmail.equalsIgnoreCase(adminEmail)) {
                    sessionsChanged |= userRepo.findByEmail(demoEmail)
                            .map(user -> revokeSessionsForUser(user.getId()) > 0)
                            .orElse(false);
                }
            }
            if (sessionsChanged) {
                persistSessions();
            }
            if (newAdmin) {
                System.out.println("[CampusFind PROD] Bootstrapped admin account from environment variables.");
            }
            return;
        }

        if (config.shouldSeedDemoData()) {
            if (userRepo.findByEmail("student@campus.edu").isEmpty()) {
                User student = new User();
                student.setId("USR-1001");
                student.setFullName("Ayush Kumar");
                student.setEmail("student@campus.edu");
                student.setEmailVerified(true);
                student.setIdentityStatus(IdentityStatus.VERIFIED);
                student.setIdentityNote("Demo verified student account.");
                student.setRollNo("23CS015");
                student.setDepartment("Computer Science & Engineering");
                student.setSemester("5th Semester");
                student.setCollegeName("GEC Jamui");
                student.setPhone("+91 98765 00015");
                student.setRole(User.ROLE_STUDENT);
                String sSalt = SecurityUtil.generateSalt();
                student.setPasswordSalt(sSalt);
                student.setPasswordHash(SecurityUtil.hashWithSalt("student123", sSalt));
                student.setCreatedAt(Instant.now().toString());
                userRepo.save(student);
            }
            if (userRepo.findByEmail("admin@campus.edu").isEmpty()) {
                User admin = new User();
                admin.setId("USR-1000");
                admin.setFullName("Campus Admin Desk");
                admin.setEmail("admin@campus.edu");
                admin.setEmailVerified(true);
                admin.setIdentityStatus(IdentityStatus.VERIFIED);
                admin.setRollNo("ADMIN-01");
                admin.setDepartment("Student Affairs Office");
                admin.setSemester("Staff");
                admin.setCollegeName("GEC Jamui");
                admin.setPhone("+91 98765 00001");
                admin.setRole(User.ROLE_ADMIN);
                String aSalt = SecurityUtil.generateSalt();
                admin.setPasswordSalt(aSalt);
                admin.setPasswordHash(SecurityUtil.hashWithSalt("admin123", aSalt));
                admin.setCreatedAt(Instant.now().toString());
                userRepo.save(admin);
            }
        }
    }
}
