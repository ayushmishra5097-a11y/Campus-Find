package com.campusfind.server;

import com.campusfind.config.AppConfig;
import com.campusfind.exception.CampusFindException;
import com.campusfind.model.AbuseReport;
import com.campusfind.model.CampusLocation;
import com.campusfind.model.Claim;
import com.campusfind.model.ClaimStatus;
import com.campusfind.model.Item;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.MatchSuggestion;
import com.campusfind.model.Notification;
import com.campusfind.model.User;
import com.campusfind.service.AbuseReportService;
import com.campusfind.service.AuthService;
import com.campusfind.service.ClaimService;
import com.campusfind.service.ItemService;
import com.campusfind.service.MatchingService;
import com.campusfind.service.NotificationService;
import com.campusfind.service.StorageService;
import com.campusfind.util.SimpleJson;
import com.campusfind.util.AdminActivityLog;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RESTful API Controller with security headers, cookie + Bearer auth,
 * Origin CSRF check, paginated search, handover confirmation, notifications,
 * student identity approval, abuse reports, and authorized private file serving.
 */
public class ApiHandler implements HttpHandler {
    private static final int MAX_BODY_BYTES = 12 * 1024 * 1024;
    private static final String SESSION_COOKIE = "cf_session";

    private final AppConfig config;
    private final AuthService authService;
    private final ItemService itemService;
    private final ClaimService claimService;
    private final MatchingService matchingService;
    private final NotificationService notificationService;
    private final AbuseReportService abuseService;
    private final StorageService storageService;
    private final AdminActivityLog activity;

    public ApiHandler(AppConfig config,
                      AuthService authService,
                      ItemService itemService,
                      ClaimService claimService,
                      MatchingService matchingService,
                      NotificationService notificationService,
                      AbuseReportService abuseService,
                      StorageService storageService) {
        this.config = config;
        this.activity = new AdminActivityLog(config.getDataDir());
        this.authService = authService;
        this.itemService = itemService;
        this.claimService = claimService;
        this.matchingService = matchingService;
        this.notificationService = notificationService;
        this.abuseService = abuseService;
        this.storageService = storageService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        addSecurityHeaders(exchange);
        try {
            String method = exchange.getRequestMethod().toUpperCase();
            String path = exchange.getRequestURI().getPath();
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            String token = extractSessionToken(exchange);

            // Lightweight CSRF Origin check on mutating requests using cookie auth
            if (isMutating(method) && !isValidOrigin(exchange)) {
                sendJson(exchange, 403, Map.of("error", "Cross-origin request blocked."));
                return;
            }

            // ==================== PUBLIC ====================
            if ("GET".equals(method) && "/api/meta".equals(path)) {
                sendJson(exchange, 200, buildMetaResponse());
                return;
            }
            if ("GET".equals(method) && "/api/stats".equals(path)) {
                sendJson(exchange, 200, itemService.getStats(
                        claimService.countPendingClaims(),
                        authService.countVerifiedStudents()
                ));
                return;
            }

            // ==================== AUTH ====================
            if ("POST".equals(method) && "/api/auth/send-otp".equals(path)) {
                Map<String, Object> body = readJsonObject(exchange);
                sendJson(exchange, 200, authService.sendEmailOtp(SimpleJson.str(body, "email")));
                return;
            }
            if ("POST".equals(method) && "/api/auth/verify-otp".equals(path)) {
                Map<String, Object> body = readJsonObject(exchange);
                sendJson(exchange, 200, authService.verifyEmailOtp(
                        SimpleJson.str(body, "challenge"),
                        SimpleJson.str(body, "code")
                ));
                return;
            }
            if ("POST".equals(method) && "/api/auth/register".equals(path)) {
                Map<String, Object> body = readJsonObject(exchange);
                Map<String, Object> res = authService.registerStudent(body);
                setSessionCookie(exchange, String.valueOf(res.remove("token")));
                sendJson(exchange, 201, res);
                return;
            }
            if ("POST".equals(method) && "/api/auth/login".equals(path)) {
                Map<String, Object> body = readJsonObject(exchange);
                String clientIp = exchange.getRemoteAddress() != null
                        ? exchange.getRemoteAddress().getAddress().getHostAddress() : "local";
                Map<String, Object> res = authService.login(
                        SimpleJson.str(body, "email"),
                        SimpleJson.str(body, "password"),
                        clientIp
                );
                sendJson(exchange, 200, res);
                return;
            }
            if ("POST".equals(method) && "/api/auth/resend-login".equals(path)) {
                sendJson(exchange, 200, authService.resendLogin(SimpleJson.str(readJsonObject(exchange), "challenge")));
                return;
            }
            if ("POST".equals(method) && "/api/auth/forgot-password".equals(path)) {
                sendJson(exchange, 200, authService.forgotPassword(SimpleJson.str(readJsonObject(exchange), "email")));
                return;
            }
            if ("POST".equals(method) && "/api/auth/reset-password".equals(path)) {
                Map<String,Object> body = readJsonObject(exchange);
                authService.resetPassword(SimpleJson.str(body,"challenge"), SimpleJson.str(body,"code"), SimpleJson.str(body,"password"));
                sendJson(exchange, 200, Map.of("message", "Password updated. Sign in with your new password."));
                return;
            }
            if ("POST".equals(method) && "/api/auth/verify-login".equals(path)) {
                Map<String,Object> body = readJsonObject(exchange);
                Map<String,Object> res = authService.verifyLogin(SimpleJson.str(body,"challenge"), SimpleJson.str(body,"code"));
                setSessionCookie(exchange, String.valueOf(res.remove("token")));
                sendJson(exchange, 200, res);
                return;
            }
            if ("POST".equals(method) && "/api/auth/logout".equals(path)) {
                authService.logout(token);
                clearSessionCookie(exchange);
                sendJson(exchange, 200, Map.of("message", "Signed out safely."));
                return;
            }
            if ("GET".equals(method) && "/api/auth/me".equals(path)) {
                User user = authService.requireUser(token);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("user", authService.sessionView(user));
                res.put("unreadNotifications", notificationService.countUnread(user.getId()));
                sendJson(exchange, 200, res);
                return;
            }
            if ("PUT".equals(method) && "/api/profile".equals(path)) {
                User user = authService.requireUser(token);
                Map<String, Object> body = readJsonObject(exchange);
                User updated = authService.updateProfile(user, body);
                sendJson(exchange, 200, Map.of("user", authService.sessionView(updated), "message", "Profile updated."));
                return;
            }

            // ==================== PRIVATE AUTHORIZED FILES ====================
            if ("GET".equals(method) && path.startsWith("/api/files/private/")) {
                User user = authService.requireUser(token);
                if (!claimService.canUserAccessPrivateFile(path, user)) {
                    sendJson(exchange, 403, Map.of("error", "You do not have permission to view this private file."));
                    return;
                }
                servePrivateFile(exchange, path);
                return;
            }

            // ==================== NOTIFICATIONS ====================
            if ("GET".equals(method) && "/api/notifications".equals(path)) {
                User user = authService.requireUser(token);
                List<Map<String, Object>> list = notificationService.getForUser(user.getId()).stream()
                        .map(this::notificationView)
                        .toList();
                sendJson(exchange, 200, Map.of(
                        "notifications", list,
                        "unreadCount", notificationService.countUnread(user.getId())
                ));
                return;
            }
            if ("POST".equals(method) && "/api/notifications/read-all".equals(path)) {
                User user = authService.requireUser(token);
                int count = notificationService.markAllRead(user.getId());
                sendJson(exchange, 200, Map.of("updated", count, "message", "All notifications marked as read."));
                return;
            }
            if ("POST".equals(method) && path.startsWith("/api/notifications/") && path.endsWith("/read")) {
                User user = authService.requireUser(token);
                String id = path.substring("/api/notifications/".length(), path.length() - "/read".length());
                Notification n = notificationService.markRead(id, user);
                sendJson(exchange, 200, Map.of("notification", notificationView(n)));
                return;
            }

            // ==================== MATCHES & MY REPORTS ====================
            if ("GET".equals(method) && "/api/matches".equals(path)) {
                authService.requireUser(token);
                List<Map<String, Object>> list = matchingService.findTopMatches(MatchingService.MIN_SCORE).stream()
                        .map(MatchSuggestion::toMap)
                        .toList();
                sendJson(exchange, 200, Map.of("matches", list));
                return;
            }

            if ("GET".equals(method) && "/api/my/activity".equals(path)) {
                User user = authService.requireUser(token);
                List<Map<String, Object>> myItems = itemService.findByOwner(user.getId()).stream()
                        .map(i -> i.toPublicMap(true))
                        .toList();
                var linked = myItems.stream().map(i -> i.get("recoveredVia"))
                        .collect(java.util.stream.Collectors.toSet());
                List<Map<String, Object>> myClaims = claimService.getClaimsSubmittedBy(user.getId()).stream()
                        .map(c -> {
                            var view = claimView(c, user);
                            view.put("linked", linked.contains(c.getItemId()));
                            return view;
                        })
                        .toList();
                List<Map<String, Object>> incomingClaims = !user.isIdentityVerified() ? List.of() : claimService.getClaimsOnItemsOwnedBy(user.getId()).stream()
                        .map(c -> claimView(c, user))
                        .toList();

                Map<String, Object> res = new LinkedHashMap<>();
                res.put("user", authService.sessionView(user));
                res.put("myItems", myItems);
                res.put("myClaims", myClaims);
                res.put("incomingClaims", incomingClaims);
                sendJson(exchange, 200, res);
                return;
            }

            // ==================== ITEMS (PAGINATED SEARCH & CREATE) ====================
            if ("/api/items".equals(path)) {
                User user = authService.requireUser(token);
                if ("GET".equals(method)) {
                    int page = parseIntOr(query.get("page"), 1);
                    int size = parseIntOr(query.get("size"), 12);
                    Map<String, Object> paged = itemService.searchItemsPaginated(
                            query.get("type"),
                            query.get("status"),
                            query.get("category"),
                            query.get("location"),
                            query.get("q"),
                            query.get("sort"),
                            page,
                            size,
                            user
                    );
                    sendJson(exchange, 200, paged);
                    return;
                }
                if ("POST".equals(method)) {
                    Map<String, Object> body = readJsonObject(exchange);
                    Item created = itemService.createItem(body, user);
                    sendJson(exchange, 201, Map.of(
                            "item", created.toPublicMap(true),
                            "message", "Report published successfully!"
                    ));
                    return;
                }
            }

            if (path.startsWith("/api/items/")) {
                User user = authService.requireUser(token);
                String remainder = path.substring("/api/items/".length());
                String[] parts = remainder.split("/");
                String itemId = parts[0];

                if (parts.length == 1) {
                    if ("GET".equals(method)) {
                        Item item = itemService.getById(itemId);
                        boolean authorized = itemService.isOwnerOrAdmin(item, user);
                        List<Map<String, Object>> claims = claimService.getClaimsForItem(itemId).stream()
                                .filter(c -> (authorized && user.isIdentityVerified()) || user.getId().equals(c.getClaimantUserId()))
                                .map(c -> claimView(c, user))
                                .toList();
                        boolean approvedClaimant = user.isIdentityVerified() && claims.stream()
                                .filter(c -> Boolean.TRUE.equals(c.get("participantsVerified")))
                                .anyMatch(c -> user.getId().equals(String.valueOf(c.get("claimantUserId")))
                                        && ("AWAITING_HANDOVER".equals(c.get("status")) || "APPROVED".equals(c.get("status"))));
                        List<Map<String, Object>> matches = matchingService.findMatchesForItem(item).stream()
                                .map(MatchSuggestion::toMap)
                                .toList();

                        Map<String, Object> payload = new LinkedHashMap<>();
                        Map<String, Object> details = item.toPublicMap(authorized || approvedClaimant);
                        if (!authorized) {
                            details.remove("privateDetails");
                            details.remove("recoveredVia");
                        }
                        payload.put("item", details);
                        payload.put("awaitingPickup", claimService.getClaimsForItem(itemId).stream()
                                .anyMatch(c -> c.getStatus() == ClaimStatus.AWAITING_HANDOVER));
                        payload.put("canClaim", user.isIdentityVerified());
                        payload.put("authorized", authorized);
                        payload.put("isOwner", user.getId().equals(item.getOwnerUserId()));
                        payload.put("claims", claims);
                        payload.put("matches", matches);
                        sendJson(exchange, 200, payload);
                        return;
                    }
                    if ("PUT".equals(method)) {
                        Map<String, Object> body = readJsonObject(exchange);
                        Item updated = logged(user, "Edited report", itemId, reason(body),
                                () -> itemService.updateItem(itemId, body, user));
                        sendJson(exchange, 200, Map.of(
                                "item", updated.toPublicMap(true),
                                "message", "Report updated successfully."
                        ));
                        return;
                    }
                    if ("DELETE".equals(method)) {
                        String reason = user.isAdmin() ? reason(readJsonObject(exchange)) : "";
                        logged(user, "Deleted report", itemId, reason, () -> {
                            itemService.deleteItem(itemId, user);
                            return null;
                        });
                        sendJson(exchange, 200, Map.of("message", "Item deleted successfully."));
                        return;
                    }
                }

                if (parts.length == 2 && "claims".equals(parts[1]) && "POST".equals(method)) {
                    Map<String, Object> body = readJsonObject(exchange);
                    Claim claim = claimService.submitClaim(itemId, body, user);
                    sendJson(exchange, 201, Map.of(
                            "claim", claimView(claim, user),
                            "message", "Ownership proof submitted! You will be notified once reviewed."
                    ));
                    return;
                }

                if (parts.length == 2 && "report-abuse".equals(parts[1]) && "POST".equals(method)) {
                    Map<String, Object> body = readJsonObject(exchange);
                    AbuseReport report = abuseService.submit(itemId, body, user);
                    sendJson(exchange, 201, Map.of(
                            "report", report.toMap(),
                            "message", "Thank you. Campus Admin has received your report."
                    ));
                    return;
                }
            }

            // ==================== CLAIMS WORKFLOW ====================
            if (path.startsWith("/api/claims/") && "POST".equals(method)) {
                User user = authService.requireUser(token);
                String[] parts = path.substring("/api/claims/".length()).split("/");
                if (parts.length == 2) {
                    String claimId = parts[0];
                    String action = parts[1];
                    Map<String, Object> body = readJsonObject(exchange);

                    if ("close-lost".equals(action)) {
                        claimService.closeRecoveredReport(claimId, SimpleJson.str(body, "lostId"), user);
                        sendJson(exchange, 200, Map.of("message", "Lost report closed."));
                        return;
                    }
                    if ("add-evidence".equals(action)) {
                        Claim updated = claimService.addMoreEvidence(claimId, body, user);
                        sendJson(exchange, 200, Map.of(
                                "claim", claimView(updated, user),
                                "message", "Additional evidence submitted for review."
                        ));
                        return;
                    }
                    if ("confirm-handover".equals(action)) {
                        Claim updated = logged(user, "Confirmed handover", claimId, "In-person return with handover code check",
                                () -> claimService.confirmHandover(claimId, user, SimpleJson.str(body, "code")));
                        sendJson(exchange, 200, Map.of(
                                "claim", claimView(updated, user),
                                "message", "Handover confirmed! Item is now marked as RETURNED."
                        ));
                        return;
                    }
                    if ("approve".equals(action) || "reject".equals(action) || "request-info".equals(action)) {
                        String label = switch (action) {
                            case "approve" -> "Approved claim";
                            case "reject" -> "Rejected claim";
                            default -> "Requested more information";
                        };
                        Claim updated = logged(user, label, claimId, reason(body),
                                () -> claimService.reviewClaim(claimId, user, action, SimpleJson.str(body, "note")));
                        String msg = switch (action) {
                            case "approve" -> "Proof approved! Share handover confirmation when the owner picks up the item.";
                            case "request-info" -> "Requested additional evidence from the claimant.";
                            default -> "Claim rejected.";
                        };
                        sendJson(exchange, 200, Map.of("claim", claimView(updated, user), "message", msg));
                        return;
                    }
                }
            }

            // ==================== ADMIN ENDPOINTS ====================
            if (path.startsWith("/api/admin/")) {
                User admin = authService.requireAdmin(token);
                if ("GET".equals(method) && "/api/admin/activity".equals(path)) {
                    authService.requireOwner(token);
                    sendJson(exchange, 200, activity.page(parseIntOr(query.get("page"), 1), query.getOrDefault("q","")));
                    return;
                }
                if ("GET".equals(method) && "/api/admin/claims".equals(path)) {
                    List<Map<String, Object>> list = claimService.getAllClaims().stream()
                            .map(c -> {
                                var view = claimView(c, admin);
                                view.put("claimantVerified", authService.isVerifiedParticipant(c.getClaimantUserId()));
                                view.put("demoClaim", "USR-1003".equals(c.getClaimantUserId())
                                        && "karan.patel@campus.edu".equalsIgnoreCase(c.getClaimantEmail()));
                                return reviewView(view, c.getItemId());
                            })
                            .toList();
                    sendJson(exchange, 200, Map.of("claims", list));
                    return;
                }
                if ("GET".equals(method) && "/api/admin/students".equals(path)) {
                    sendJson(exchange, 200, authService.managementView(token,
                            query.getOrDefault("q", ""), query.getOrDefault("filter", "ALL"), parseIntOr(query.get("page"), 1)));
                    return;
                }
                if ("POST".equals(method) && "/api/admin/access".equals(path)) {
                    Map<String,Object> body = readJsonObject(exchange);
                    String id = SimpleJson.str(body,"userId");
                    String target = authService.accountLabel(token, id);
                    String action = SimpleJson.str(body,"action");
                    String label = switch (action) {
                        case "grant" -> "Granted admin access";
                        case "revoke" -> "Removed admin access";
                        default -> throw new IllegalArgumentException("Unknown role action.");
                    };
                    logged(admin, label, target, reason(body), () -> {
                        authService.changeAdminAccess(token, id, action);
                        return null;
                    });
                    sendJson(exchange, 200, Map.of("message", "Access updated. The user must sign in again."));
                    return;
                }
                if ("POST".equals(method) && path.startsWith("/api/admin/students/")) {
                    String[] parts = path.substring("/api/admin/students/".length()).split("/");
                    if (parts.length == 2 && "unverify".equals(parts[1])) {
                        String explanation = SimpleJson.str(readJsonObject(exchange), "reason");
                        logged(admin, "Removed student verification", parts[0], explanation, () -> {
                            authService.unverifyStudent(token, parts[0]);
                            return null;
                        });
                        sendJson(exchange, 200, Map.of("message", "Student returned to pending review."));
                        return;
                    }
                    if (parts.length == 2 && ("approve".equals(parts[1]) || "reject".equals(parts[1]))) {
                        Map<String, Object> body = readJsonObject(exchange);
                        boolean approve = "approve".equals(parts[1]);
                        boolean owner = Boolean.TRUE.equals(authService.sessionView(admin).get("canManageUsers"));
                        String feedback = approve ? SimpleJson.str(body, "note") : reason(body);
                        if (!approve && !owner && SimpleJson.str(body, "reviewedId").isBlank())
                            throw new com.campusfind.exception.UnauthorizedException("Review an uploaded college ID first.");
                        String target = owner ? authService.accountLabel(token, parts[0]) : parts[0];
                        User updated = logged(admin, approve ? "Verified student" : "Rejected verification",
                                target, reason(body), () -> authService.reviewStudentIdentity(
                                        token, parts[0], approve, feedback,
                                        SimpleJson.str(body, "reviewedId")));
                        sendJson(exchange, 200, Map.of(
                                "student", owner ? updated.toPublicMap() : Map.of("id", updated.getId(), "identityStatus", updated.getIdentityStatus().name()),
                                "message", approve ? "Student verification status updated." : "ID rejected. The student has been notified."
                        ));
                        return;
                    }
                }
                if ("GET".equals(method) && "/api/admin/abuse-reports".equals(path)) {
                    List<Map<String, Object>> list = abuseService.listAll().stream()
                            .map(r -> reviewView(r.toMap(), r.getItemId()))
                            .toList();
                    sendJson(exchange, 200, Map.of("reports", list));
                    return;
                }
                if ("POST".equals(method) && path.startsWith("/api/admin/abuse-reports/")) {
                    String[] parts = path.substring("/api/admin/abuse-reports/".length()).split("/");
                    if (parts.length == 2 && "status".equals(parts[1])) {
                        Map<String, Object> body = readJsonObject(exchange);
                        String status = SimpleJson.str(body, "status").toUpperCase(java.util.Locale.ROOT);
                        var report = abuseService.get(parts[0]);
                        String label = switch (status) {
                            case "DISMISSED" -> "Dismissed complaint";
                            case "HIDDEN" -> "Hid listing";
                            case "RESTORED" -> "Restored listing";
                            default -> "Reviewed flag";
                        };
                        String target = parts[0] + " · " + report.getItemId();
                        AbuseReport updated = logged(admin, label, target, reason(body), () -> {
                            synchronized (claimService) {
                                if ("HIDDEN".equals(status) && claimService.getClaimsForItem(report.getItemId())
                                        .stream().anyMatch(c -> c.getStatus().isActive()))
                                    throw new CampusFindException("Resolve active ownership claims first.", 409);
                                return abuseService.updateStatus(parts[0], status);
                            }
                        });
                        sendJson(exchange, 200, Map.of("report", updated.toMap(), "message", "Abuse report updated."));
                        return;
                    }
                }
            }

            sendJson(exchange, 404, Map.of("error", "API endpoint not found: " + method + " " + path));

        } catch (ItemService.DuplicateReport duplicate) {
            sendJson(exchange, 409, Map.of("error", duplicate.getMessage(),
                    "duplicateId", duplicate.reportId, "exact", duplicate.exact));
        } catch (CampusFindException e) {
            sendJson(exchange, e.getStatusCode(), Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, Map.of("error", "Invalid request data: " + e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(exchange, 500, Map.of("error", "Internal server error."));
        }
    }

    // Admin-only context. Use an allowlist so contact data and private proof stay out of listings.
    private Map<String,Object> reviewView(Map<String,Object> view, String id) {
        itemService.forModeration(id).ifPresent(item -> {
            view.put("itemTitle", item.getTitle());
            view.put("location", item.getLocation().getDisplayName());
            view.put("category", item.getCategory().name());
            view.put("categoryName", item.getCategory().getDisplayName());
            view.put("imagePath", item.getImagePath());
            view.put("description", item.getDescription());
            view.put("eventDate", item.getEventDate());
            view.put("itemStatus", item.getStatus().name());
            view.put("itemType", item.getItemType());
            view.put("postedBy", item.getReporterName());
            view.put("posterVerified", authService.isVerifiedParticipant(item.getOwnerUserId()));
            view.put("demoListing", switch (String.valueOf(item.getOwnerUserId())) {
                case "USR-1001" -> "student@campus.edu".equalsIgnoreCase(item.getReporterEmail());
                case "USR-1002" -> "priya.singh@campus.edu".equalsIgnoreCase(item.getReporterEmail());
                case "USR-1004" -> "sneha.k@campus.edu".equalsIgnoreCase(item.getReporterEmail());
                case "USR-1005" -> "ankit.raj@campus.edu".equalsIgnoreCase(item.getReporterEmail());
                case "USR-1006" -> "deepak.k@campus.edu".equalsIgnoreCase(item.getReporterEmail());
                default -> false;
            });
        });
        return view;
    }

    private String reason(Map<String,Object> body) {
        String reason = SimpleJson.str(body, "reason");
        return reason.isBlank() ? SimpleJson.str(body, "note") : reason;
    }

    private <T> T logged(User actor, String action, String target, String reason, java.util.function.Supplier<T> work) {
        if (!actor.isAdmin()) return work.get();
        boolean owner = Boolean.TRUE.equals(authService.sessionView(actor).get("canManageUsers"));
        return activity.perform(actor, owner, action, target, reason, work);
    }

    private Map<String, Object> notificationView(Notification notification) {
        var view = notification.toMap();
        // Older notifications included a code in plain text. Display codes only on eligible claims.
        if ("HANDOVER".equals(notification.getType()) && notification.getTitle() != null
                && notification.getTitle().toLowerCase(java.util.Locale.ROOT).contains("handover code")) {
            view.put("title", "Claim approved");
            view.put("message", "Check the current handover status in My Activity.");
        }
        return view;
    }

    // Storage retains the complete claim. Only the claimant and reviewers receive a view.
    private Map<String, Object> claimView(Claim claim, User viewer) {
        var view = claim.toPublicMap(true);
        boolean mine = viewer.getId().equals(claim.getClaimantUserId());
        boolean waiting = claim.getStatus() == ClaimStatus.AWAITING_HANDOVER;
        boolean ready = viewer.isIdentityVerified() && claimService.participantsVerified(claim);
        view.put("participantsVerified", ready);
        if (!ready || !mine || !waiting) view.remove("handoverCode");
        if (!ready || (!waiting && claim.getStatus() != ClaimStatus.APPROVED)) {
            view.remove("claimantEmail");
            view.remove("claimantPhone");
        }
        view.put("mine", mine);
        return view;
    }

    private void servePrivateFile(HttpExchange exchange, String path) throws IOException {
        Path file = storageService.resolveLocalFile(path);
        if (file == null || !Files.exists(file) || Files.isDirectory(file)) {
            sendJson(exchange, 404, Map.of("error", "File not found."));
            return;
        }
        String name = file.getFileName().toString().toLowerCase();
        String ct = name.endsWith(".png") ? "image/png"
                : name.endsWith(".webp") ? "image/webp"
                : name.endsWith(".gif") ? "image/gif"
                : "image/jpeg";
        byte[] bytes = Files.readAllBytes(file);
        exchange.getResponseHeaders().set("Content-Type", ct);
        exchange.getResponseHeaders().set("Cache-Control", "private, no-store");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().close();
    }

    private Map<String, Object> buildMetaResponse() {
        List<Map<String, String>> categories = Arrays.stream(ItemCategory.values())
                .map(c -> Map.of("value", c.name(), "label", c.getDisplayName()))
                .toList();
        List<Map<String, String>> locations = Arrays.stream(CampusLocation.values())
                .map(l -> Map.of("value", l.name(), "label", l.getDisplayName()))
                .toList();
        List<Map<String, String>> statuses = Arrays.stream(ItemStatus.values())
                .map(s -> Map.of("value", s.name(), "label", s.getLabel()))
                .toList();

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("categories", categories);
        meta.put("locations", locations);
        meta.put("statuses", statuses);
        meta.put("env", config.getEnv());
        meta.put("demoMode", config.shouldSeedDemoData());
        return meta;
    }

    private void addSecurityHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
        exchange.getResponseHeaders().set("X-Robots-Tag", "noindex, nofollow");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; " +
                "form-action 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
                "img-src 'self' data: https://res.cloudinary.com; connect-src 'self'");
        exchange.getResponseHeaders().set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        if (config.isProd()) {
            exchange.getResponseHeaders().set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
    }

    private boolean isMutating(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method) || "PATCH".equals(method);
    }

    private boolean isValidOrigin(HttpExchange exchange) {
        // Bearer tokens are not auto-attached by browsers so CSRF doesn't apply
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) return true;
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null || origin.isBlank()) return true;
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (isSameOrigin(origin, config.getPublicBaseUrl())) return true;
        return host != null && (isSameOrigin(origin, "http://" + host)
                || isSameOrigin(origin, "https://" + host));
    }

    private boolean isSameOrigin(String origin, String expectedOrigin) {
        try {
            URI actual = URI.create(origin);
            URI expected = URI.create(expectedOrigin);
            if (actual.getScheme() == null || actual.getHost() == null
                    || expected.getScheme() == null || expected.getHost() == null
                    || actual.getUserInfo() != null || expected.getUserInfo() != null
                    || (actual.getRawPath() != null && !actual.getRawPath().isEmpty())
                    || actual.getRawQuery() != null || actual.getRawFragment() != null) {
                return false;
            }
            return actual.getScheme().equalsIgnoreCase(expected.getScheme())
                    && actual.getHost().equalsIgnoreCase(expected.getHost())
                    && effectivePort(actual) == effectivePort(expected);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private int effectivePort(URI uri) {
        if (uri.getPort() >= 0) return uri.getPort();
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private String extractSessionToken(HttpExchange exchange) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring("Bearer ".length()).trim();
        }
        String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader != null) {
            for (String part : cookieHeader.split(";")) {
                String p = part.trim();
                if (p.startsWith(SESSION_COOKIE + "=")) {
                    return p.substring((SESSION_COOKIE + "=").length()).trim();
                }
            }
        }
        return "";
    }

    private void setSessionCookie(HttpExchange exchange, String token) {
        StringBuilder sb = new StringBuilder();
        sb.append(SESSION_COOKIE).append("=").append(token)
                .append("; Path=/; HttpOnly; SameSite=Lax; Max-Age=86400");
        if (config.isCookieSecure()) {
            sb.append("; Secure");
        }
        exchange.getResponseHeaders().add("Set-Cookie", sb.toString());
    }

    private void clearSessionCookie(HttpExchange exchange) {
        exchange.getResponseHeaders().add("Set-Cookie",
                SESSION_COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
    }

    private Map<String, Object> readJsonObject(HttpExchange exchange) throws IOException {
        byte[] bytes;
        try (InputStream is = exchange.getRequestBody()) {
            bytes = is.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (bytes.length > MAX_BODY_BYTES) {
            throw new com.campusfind.exception.ValidationException("Request payload too large (max 5 MB image).");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.isBlank()) return new LinkedHashMap<>();
        return SimpleJson.parseObject(text);
    }

    private Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return map;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private int parseIntOr(String val, int fallback) {
        if (val == null || val.isBlank()) return fallback;
        try { return Integer.parseInt(val.trim()); }
        catch (NumberFormatException e) { return fallback; }
    }

    private void sendJson(HttpExchange exchange, int statusCode, Object data) throws IOException {
        byte[] bytes = SimpleJson.stringify(data).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().close();
    }
}
