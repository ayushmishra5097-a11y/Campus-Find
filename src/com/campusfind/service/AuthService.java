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

    private record Challenge(String email, String purpose, String code, long expiry, int attempts) {}
    private final Map<String, Deque<Long>> resetRequests = new java.util.HashMap<>();
    private final Map<String, Long> nextSend = new ConcurrentHashMap<>();
    private final Deque<Long> sendTimes = new java.util.ArrayDeque<>();
    private record SessionEntry(String userId, long expiresAtMillis) {}

    private final AppConfig config;
    private final FileUserRepository userRepo;
    private final StorageService storageService;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final Path sessionsFile;
    // Owner authority is derived at startup, never from an editable role or request field.
    private final String ownerId;

    private final Map<String, Challenge> otpStore = new ConcurrentHashMap<>();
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
        String ownerEmail = config.isProd() ? config.getAdminEmail() : "admin@campus.edu";
        ownerId = userRepo.findByEmail(ownerEmail).filter(User::isAdmin).map(User::getId).orElse(null);
    }

    private synchronized void reserveSend(String email, String purpose) {
        long now = System.currentTimeMillis();
        otpStore.values().removeIf(c -> c.expiry() <= now);
        nextSend.values().removeIf(t -> t <= now);
        while (!sendTimes.isEmpty() && sendTimes.peekFirst() <= now - 60000) sendTimes.removeFirst();
        String key = purpose + ":" + ("signup".equals(purpose) ? registrationKey(email) : email);
        if (sendTimes.size() >= 30)
            throw new CampusFindException("Please wait a minute before requesting another code.", 429);
        long remaining = nextSend.getOrDefault(key, 0L) - now;
        if (remaining > 0)
            throw new CampusFindException("Please wait " + ((remaining+999)/1000) + " seconds before requesting another code.", 429);
        if ("reset".equals(purpose)) {
            long cutoff = now - 15 * 60_000L;
            resetRequests.values().removeIf(q -> q.peekLast() <= cutoff);
            Deque<Long> requests = resetRequests.computeIfAbsent(email, ignored -> new java.util.ArrayDeque<>());
            while (!requests.isEmpty() && requests.peekFirst() <= cutoff) requests.removeFirst();
            if (requests.size() >= 5)
                throw new CampusFindException("Too many reset requests. Try again in 15 minutes.", 429);
            requests.addLast(now);
        }
        nextSend.put(key, now + 30000);
        sendTimes.addLast(now);
    }

    private Map<String,Object> issue(String email, String purpose, String guidance) {
        return issue(email, purpose, guidance, null);
    }

    private Map<String,Object> issue(String email, String purpose, String guidance, String previousLogin) {
        if (!emailService.isLiveEmailEnabled())
            throw new CampusFindException("Email delivery is not configured. Contact CampusFind support.", 503);
        reserveSend(email, purpose);
        String id = SecurityUtil.generateSessionToken();
        if (guidance != null) {
            // Keep account status private. Only the mailbox owner sees the next step.
            emailService.sendNotificationEmail(email, "CampusFind account recovery",
                    "We received a password reset request. " + guidance
                    + " If you did not request this, ignore this message.");
        } else {
            String code = SecurityUtil.generateNumericCode(6);
            emailService.sendOtpEmail(email, code, 10, purpose);
            synchronized (this) {
                // A reset or a successful sign-in may have consumed this challenge during delivery.
                if (previousLogin != null && !otpStore.containsKey(previousLogin))
                    throw new ValidationException("Sign in again to request a new code.");
                otpStore.values().removeIf(c -> c.email().equals(email) && c.purpose().equals(purpose));
                otpStore.put(id, new Challenge(email, purpose, code, System.currentTimeMillis()+OTP_TTL_MILLIS, 0));
            }
        }
        return Map.of("challenge", id, "expiresInMinutes", 10, "retryAfter", 30);
    }

    private synchronized String consume(String id, String purpose, String code) {
        Challenge c = otpStore.get(id);
        if (c == null || !purpose.equals(c.purpose()) || c.expiry() <= System.currentTimeMillis())
            throw new ValidationException("Code expired or invalid. Request a new code.");
        otpStore.remove(id);
        if (!c.code().equals(code)) {
            int attempts = c.attempts()+1;
            if (attempts < OTP_MAX_ATTEMPTS)
                otpStore.put(id, new Challenge(c.email(), purpose, c.code(), c.expiry(), attempts));
            throw new ValidationException(attempts >= OTP_MAX_ATTEMPTS
                    ? "Too many attempts. Request a new code." : "Incorrect code. Try again.");
        }
        return c.email();
    }

    public Map<String,Object> sendEmailOtp(String rawEmail) {
        String email = validateEmail(rawEmail);
        requireUnusedInbox(email);
        return issue(email, "signup", null);
    }

    public synchronized Map<String,Object> verifyEmailOtp(String id, String code) {
        String email = consume(id, "signup", code);
        String proof = SecurityUtil.generateSessionToken();
        otpStore.put(proof, new Challenge(email, "registration", "", System.currentTimeMillis()+OTP_TTL_MILLIS, 0));
        return Map.of("email", email, "proof", proof, "message", "Email verified. Complete your student details.");
    }

    private boolean canRecover(User user, String email) {
        if (!user.isEmailVerified() || !email.equalsIgnoreCase(user.getEmail())
                || isDisabledProductionDemoAccount(email)) return false;
        if (!config.isProd()) return true;
        boolean configured = config.getAdminEmail().trim().equalsIgnoreCase(email);
        if (configured || user.getId().equals(ownerId)) return configured && isOwner(user);
        return true;
    }

    public Map<String,Object> forgotPassword(String rawEmail) {
        String email = validateEmail(rawEmail);
        User user = userRepo.findByEmail(email).orElse(null);
        String guidance = null;
        if (user == null) guidance = "There is no completed account for this address. Choose New Student and finish both registration steps, or use the email you registered with.";
        else if (!canRecover(user, email))
            guidance = "This account cannot use password recovery. Contact the campus administrator for account verification.";
        return issue(email, "reset", guidance);
    }

    public Map<String,Object> resendLogin(String id) {
        Challenge previous = otpStore.get(id);
        if (previous == null || !"login".equals(previous.purpose()) || previous.expiry() <= System.currentTimeMillis())
            throw new ValidationException("Sign in again to request a new code.");
        return issue(previous.email(), "login", null, id);
    }

    public synchronized void resetPassword(String id, String code, String password) {
        if (password == null || password.length() < 12 || password.isBlank() || password.length() > 256)
            throw new ValidationException("Use 12 to 256 characters for your new password.");
        String email = consume(id, "reset", code);
        User user = userRepo.findByEmail(email).filter(u -> canRecover(u, email))
                .orElseThrow(() -> new ValidationException("Request a new code."));
        String salt = SecurityUtil.generateSalt();
        String hash = SecurityUtil.hashWithSalt(password, salt);
        otpStore.values().removeIf(c -> email.equals(c.email()));
        revokeSessionsForUser(user.getId());
        try {
            // Never publish a new password until session revocation and the credential write are durable.
            persistSessions(true);
            userRepo.savePassword(user, salt, hash);
        } catch (RuntimeException ex) {
            throw new CampusFindException("Could not save your password. Request a new code and try again.", 503);
        }
        loginFailures.keySet().removeIf(k -> k.startsWith(email+"|"));
        nextSend.remove("login:" + email);
    }

    public synchronized Map<String, Object> registerStudent(Map<String, Object> body) {
        String proof = SimpleJson.str(body, "proof");
        Challenge grant = otpStore.get(proof);
        if (grant == null || !"registration".equals(grant.purpose()) || grant.expiry() <= System.currentTimeMillis())
            throw new ValidationException("Verify your email again.");
        String email = grant.email();
        // Recheck under the registration lock in case another signup just finished.
        requireUnusedInbox(email);

        String password = SimpleJson.str(body, "password");
        if (password.length() < 6) {
            throw new ValidationException("Password must be at least 6 characters long.");
        }

        String fullName = requireNonBlank(SimpleJson.str(body, "fullName"), "Full name");
        String rollNo = SimpleJson.str(body, "rollNo").trim();
        if (rollNo.isEmpty() && !Boolean.TRUE.equals(body.get("registrationPending")))
            throw new ValidationException("Enter your roll number or mark registration as pending.");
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
        User user = new User();
        user.setId(userRepo.nextId());
        user.setFullName(fullName);
        user.setEmail(email);
        user.setEmailVerified(true);
        user.setIdentityStatus(IdentityStatus.PENDING_REVIEW);
        user.setIdentityNote(idCardPath.isBlank() ? "Upload your ID in Profile Settings or ask the Super Admin for manual review."
                : "College ID submitted for admin review.");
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

        otpStore.remove(proof);
        String token = createSession(user);

        notificationService.notifyUser(
                user.getId(),
                "VERIFICATION",
                "Welcome to CampusFind",
                "You can browse and report items now. Claims and handovers require college ID approval. See My Activity.",
                ""
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("user", sessionView(user));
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
            throw new UnauthorizedException("Check your registered email and password. If you only verified your email, finish New Student registration.");
        }

        User user = userRepo.findByEmail(email).orElse(null);
        String checkedHash = user == null ? "" : user.getPasswordHash();
        if (user == null || !SecurityUtil.verify(password, user.getPasswordSalt(), checkedHash)) {
            recordLoginFailure(rateKey);
            throw new UnauthorizedException("Check your registered email and password. If you only verified your email, finish New Student registration.");
        }

        String originalHash = checkedHash;
        synchronized (this) {
            if (SecurityUtil.needsRehash(originalHash)) {
                User latest = userRepo.findByEmail(email).orElseThrow();
                if (!originalHash.equals(latest.getPasswordHash())) throw new UnauthorizedException("Sign in again.");
                String salt = SecurityUtil.generateSalt();
                latest.setPasswordSalt(salt);
                latest.setPasswordHash(SecurityUtil.hashWithSalt(password, salt));
                userRepo.save(latest);
                originalHash = latest.getPasswordHash();
            }
        }
        Map<String,Object> pending = issue(email, "login", null);
        synchronized (this) {
            User latest = userRepo.findByEmail(email).orElseThrow();
            if (!originalHash.equals(latest.getPasswordHash())) {
                otpStore.remove((String) pending.get("challenge"));
                throw new UnauthorizedException("Password changed. Sign in again.");
            }
            loginFailures.remove(rateKey);
        }
        return pending;
    }

    public synchronized Map<String,Object> verifyLogin(String id, String code) {
        String email = consume(id, "login", code);
        User user = userRepo.findByEmail(email).orElseThrow(() -> new UnauthorizedException("Sign in again."));
        String token = createSession(user);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("user", sessionView(user));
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

    private boolean isOwner(User user) {
        return ownerId != null && ownerId.equals(user.getId()) && user.isAdmin();
    }

    public Map<String,Object> sessionView(User user) {
        var view = user.toPublicMap();
        view.put("canManageUsers", isOwner(user));
        return view;
    }

    public String accountLabel(String token, String id) {
        requireOwner(token);
        return userRepo.findById(id).map(u -> u.getFullName() + " · " + u.getId()).orElse(id);
    }

    public void requireOwner(String token) {
        if (!isOwner(requireAdmin(token))) throw new UnauthorizedException("Super Admin access required.");
    }

    private boolean readyForIdReview(User student) {
        return User.ROLE_STUDENT.equals(student.getRole()) && student.isEmailVerified()
                && student.getIdentityStatus() == IdentityStatus.PENDING_REVIEW
                && !missing(student.getIdCardProofPath())
                && !isDisabledProductionDemoAccount(student.getEmail());
    }

    public boolean canViewId(User actor, String path) {
        if (path.equals(actor.getIdCardProofPath())) return true;
        if (!actor.isAdmin()) return false;
        return userRepo.findAll().stream().anyMatch(student ->
                path.equals(student.getIdCardProofPath()) && (isOwner(actor) || readyForIdReview(student)));
    }

    private Map<String,Object> reviewSummary(User student) {
        Map<String,Object> row = new LinkedHashMap<>();
        row.put("id", student.getId());
        row.put("fullName", student.getFullName());
        row.put("rollNo", student.getRollNo());
        row.put("department", student.getDepartment());
        row.put("identityStatus", student.getIdentityStatus().name());
        if (readyForIdReview(student)) {
            row.put("collegeName", student.getCollegeName());
            row.put("idCardProofPath", student.getIdCardProofPath());
        }
        return row;
    }

    private static boolean missing(String value) {
        return value == null || value.isBlank();
    }

    private static boolean matches(String value, String query) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT).contains(query);
    }

    public synchronized Map<String,Object> managementView(String token, String search, String filter, int page) {
        boolean owner = isOwner(requireAdmin(token));
        if (!owner && !"VERIFIED".equals(filter) && !"ID_REVIEW".equals(filter))
            throw new UnauthorizedException("Super Admin access required.");
        String term = search.trim().toLowerCase(java.util.Locale.ROOT);
        final int size = 12;
        var accounts = userRepo.findAll().stream()
                .filter(u -> !isOwner(u) && !isDisabledProductionDemoAccount(u.getEmail()))
                .filter(u -> term.isEmpty() || matches(u.getFullName(), term) || (owner && matches(u.getEmail(), term))
                        || matches(u.getRollNo(), term) || matches(u.getDepartment(), term))
                .filter(u -> switch (filter) {
                    case "ID_REVIEW" -> readyForIdReview(u);
                    case "ALL" -> true;
                    case "ADMIN" -> u.isAdmin();
                    case "MISSING" -> !u.isAdmin() && !u.isIdentityVerified()
                            && (missing(u.getIdCardProofPath()) || missing(u.getRollNo()));
                    default -> !u.isAdmin() && u.getIdentityStatus().name().equals(filter);
                })
                .toList();
        int pages = Math.max(1, (accounts.size() + size - 1) / size);
        int current = Math.min(pages, Math.max(1, page));
        var rows = accounts.stream().skip((long)(current - 1) * size).limit(size)
                .map(u -> owner ? u.toPublicMap() : reviewSummary(u)).toList();
        return Map.of("students", rows, "canManageAdmins", owner, "page", current,
                "totalPages", pages, "total", accounts.size());
    }

    public synchronized void changeAdminAccess(String token, String id, String action) {
        requireOwner(token);
        if (!"grant".equals(action) && !"revoke".equals(action))
            throw new ValidationException("Choose grant or revoke.");
        User target = userRepo.findById(id).orElseThrow(() -> new ItemNotFoundException("User not found."));
        if (isOwner(target) || isDisabledProductionDemoAccount(target.getEmail()))
            throw new UnauthorizedException("This account is protected.");
        boolean grant = "grant".equals(action);
        if (grant && !target.isEmailVerified()) throw new ValidationException("Verify the account email first.");
        if (grant == target.isAdmin()) throw new CampusFindException("Access already changed. Refresh the list.", 409);
        // No pre-change session or pending code should acquire elevated permissions.
        revokeSessionsForUser(id);
        otpStore.values().removeIf(c -> target.getEmail().equalsIgnoreCase(c.email()));
        try {
            persistSessions(true);
            userRepo.saveAdminAccess(target, grant);
        } catch (RuntimeException ex) {
            throw new CampusFindException("Could not save permissions. Refresh and check the account before retrying.", 503);
        }
    }

    public synchronized User updateProfile(User currentUser, Map<String, Object> body) {
        String roll = SimpleJson.str(body, "rollNo").trim();
        if (!roll.isEmpty()) {
            if (!missing(currentUser.getRollNo())) throw new ValidationException("Your roll number is already set.");
            if (userRepo.findByRollNo(roll).isPresent()) throw new ValidationException("Roll number already registered.");
        }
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
            if (!currentUser.isIdentityVerified()) {
                currentUser.setIdentityStatus(IdentityStatus.PENDING_REVIEW);
                currentUser.setIdentityNote("Resubmitted college ID card for Admin review.");
            }
        }
        if (!roll.isEmpty()) currentUser.setRollNo(roll.toUpperCase(java.util.Locale.ROOT));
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

    public synchronized void unverifyStudent(String token, String userId) {
        requireAdmin(token);
        User student = userRepo.findById(userId)
                .orElseThrow(() -> new ItemNotFoundException("Student not found."));
        if (!User.ROLE_STUDENT.equals(student.getRole()) || isDisabledProductionDemoAccount(student.getEmail()))
            throw new UnauthorizedException("Only student accounts can be unverified.");
        if (student.getIdentityStatus() != IdentityStatus.VERIFIED)
            throw new CampusFindException("This student is no longer verified. Refresh the list.", 409);

        String message = "Your student verification is pending a new review. "
                + "Your reports are saved. Claims and handovers are paused until approval.";
        student.setIdentityStatus(IdentityStatus.PENDING_REVIEW);
        student.setIdentityNote(message);
        userRepo.save(student);
        notificationService.notifyUser(userId, "VERIFICATION", "Student verification reset", message, "");
    }

    public synchronized User reviewStudentIdentity(String token, String userId, boolean approve,
                                                       String note, String reviewedId) {
        boolean owner = isOwner(requireAdmin(token));
        User student = userRepo.findById(userId)
                .orElseThrow(() -> new ItemNotFoundException("Student not found: " + userId));
        if (student.isAdmin() || isDisabledProductionDemoAccount(student.getEmail()))
            throw new UnauthorizedException("Only student accounts can be reviewed.");
        if (!owner && (!readyForIdReview(student) || missing(reviewedId)))
            throw new UnauthorizedException("A current college ID awaiting review is required.");
        if (!missing(reviewedId) && !reviewedId.equals(student.getIdCardProofPath()))
            throw new CampusFindException("The ID changed. Refresh the list and review the latest upload.", 409);
        if (student.isIdentityVerified()) throw new CampusFindException("This student is already verified.", 409);
        if (!approve && (missing(note) || note.strip().length() > 300))
            throw new ValidationException("Tell the student what needs to be corrected in 1 to 300 characters.");
        if (!approve && student.getIdentityStatus() == IdentityStatus.REJECTED)
            throw new CampusFindException("Wait for a new ID upload before rejecting again.", 409);
        if (approve && !student.isEmailVerified()) throw new ValidationException("Verify the account email first.");
        if (approve && missing(student.getIdCardProofPath())) {
            if (missing(note)) throw new ValidationException("Describe how you confirmed this student’s identity.");
            note = "Manual verification by Super Admin: " + note.trim();
        }
        student.setIdentityStatus(approve ? IdentityStatus.VERIFIED : IdentityStatus.REJECTED);
        student.setIdentityNote(note != null ? note.trim() : "");
        userRepo.save(student);

        notificationService.notifyUser(
                student.getId(),
                "VERIFICATION",
                approve ? "Student status verified" : "College ID Needs Attention",
                approve
                        ? "Your student status has been verified."
                        : "Reason: " + note.strip() + "\nOpen My Activity and choose Upload a new ID to resubmit.",
                ""
        );
        return student;
    }

    public long countVerifiedStudents() {
        return userRepo.findAll().stream().filter(u -> !u.isAdmin() && u.isIdentityVerified()).count();
    }

    public boolean isVerifiedParticipant(String userId) {
        return userId != null && userRepo.findById(userId).map(User::isIdentityVerified).orElse(false);
    }

    // Registration only. Never use this comparison key for authentication, recovery or delivery.
    private static String registrationKey(String address) {
        String email = address.trim().toLowerCase(java.util.Locale.ROOT);
        int at = email.lastIndexOf('@');
        if (at < 0) return email;
        String domain = email.substring(at + 1);
        if (!domain.equals("gmail.com") && !domain.equals("googlemail.com")) return email;
        String local = email.substring(0, at);
        int tag = local.indexOf('+');
        if (tag >= 0) local = local.substring(0, tag);
        return local.replace(".", "") + "@gmail.com";
    }

    private void requireUnusedInbox(String email) {
        String key = registrationKey(email);
        if (key.equals("@gmail.com")) throw new ValidationException("Enter a valid Gmail address.");
        boolean taken = userRepo.findByEmail(email).isPresent();
        if (!taken && key.endsWith("@gmail.com")) {
            taken = userRepo.findAll().stream().map(User::getEmail)
                    .filter(java.util.Objects::nonNull).anyMatch(existing -> key.equals(registrationKey(existing)));
        }
        if (taken) throw new ValidationException(
                "This inbox is already registered. Sign in or reset your password with your original address.");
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

    private void persistSessions() { persistSessions(false); }

    private synchronized void persistSessions(boolean strict) {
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
        String db = System.getenv("DATABASE_URL");
        if (strict && db != null && !db.isBlank()) {
            try {
                com.campusfind.util.PostgresJsonStore.write(db, "sessions", SimpleJson.stringify(rows));
            } catch (Exception ex) {
                throw new IllegalStateException("Could not revoke sessions.", ex);
            }
        } else {
            JsonFileStore.writeListAtomic(sessionsFile, rows);
        }
    }

    private String validateEmail(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(java.util.Locale.ROOT);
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
     * In PROD, ADMIN_EMAIL identifies the owner. ADMIN_PASSWORD only initializes a new account.
     */
    private void ensureBootstrapAccounts() {
        if (config.isProd()) {
            String configuredEmail = config.getAdminEmail();
            if (configuredEmail.isBlank()) throw new IllegalStateException("Production requires ADMIN_EMAIL.");
            String adminEmail = validateEmail(configuredEmail);
            User admin = userRepo.findByEmail(adminEmail).orElse(null);
            boolean newAdmin = admin == null;
            if (newAdmin) {
                String adminPassword = config.getAdminPassword();
                if (adminPassword.isBlank() || adminPassword.length() < 12)
                    throw new IllegalStateException("Initial ADMIN_PASSWORD must be at least 12 characters.");
                admin = new User();
                String salt = SecurityUtil.generateSalt();
                admin.setPasswordSalt(salt);
                admin.setPasswordHash(SecurityUtil.hashWithSalt(adminPassword, salt));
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

            // Never elevate a pre-existing student by silently adopting their password.
            if (!newAdmin && !admin.isAdmin())
                throw new IllegalStateException("Configured owner conflicts with a student account.");
            if (newAdmin) {
                admin.setEmailVerified(true);
                admin.setIdentityStatus(IdentityStatus.VERIFIED);
                admin.setRole(User.ROLE_ADMIN);
                userRepo.save(admin);
            }
            boolean sessionsChanged = false;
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
