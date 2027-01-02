package com.campusfind.service;

import com.campusfind.exception.InvalidClaimException;
import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.UnauthorizedException;
import com.campusfind.exception.ValidationException;
import com.campusfind.model.Claim;
import com.campusfind.model.ClaimStatus;
import com.campusfind.model.Item;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.LostItem;
import com.campusfind.model.User;
import com.campusfind.repository.FileClaimRepository;
import com.campusfind.repository.FileItemRepository;
import com.campusfind.util.SecurityUtil;
import com.campusfind.util.SimpleJson;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Handles the secure multi-step ownership claim & physical handover workflow:
 *  1. Claimant submits proof (+ optional private proof image) -> status PENDING.
 *     Duplicate active claims by the same student on the same item are blocked!
 *  2. Finder/Admin can:
 *     - Request additional evidence -> MORE_INFO_REQUESTED (claimant replies with evidence)
 *     - Reject -> REJECTED
 *     - Approve proof -> AWAITING_HANDOVER + generates 6-digit handover confirmation code
 *       (Item is NOT marked RETURNED yet until physical handover is confirmed!)
 *  3. Finder/Admin confirms physical handover with the 6-digit code -> Claim APPROVED, Item RETURNED.
 */
public class ClaimService {
    private final AuthService authService;
    private final FileClaimRepository claimRepo;
    private final FileItemRepository itemRepo;
    private final ItemService itemService;
    private final StorageService storageService;
    private final NotificationService notificationService;

    public ClaimService(FileClaimRepository claimRepo,
                        FileItemRepository itemRepo,
                        ItemService itemService,
                        StorageService storageService,
                        NotificationService notificationService, AuthService authService) {
        this.authService = authService;
        this.claimRepo = claimRepo;
        this.itemRepo = itemRepo;
        this.itemService = itemService;
        this.storageService = storageService;
        this.notificationService = notificationService;
    }

    private static void requireVerified(User user) {
        if (!user.isIdentityVerified()) {
            throw new UnauthorizedException("College ID approval is required. Open My Activity to check your status.");
        }
    }

    // Check live account state, including claims created before verification was required.
    public boolean participantsVerified(Claim claim) {
        return authService.isVerifiedParticipant(claim.getClaimantUserId())
                && itemRepo.findById(claim.getItemId())
                        .map(item -> authService.isVerifiedParticipant(item.getOwnerUserId())).orElse(false);
    }

    private void requireVerifiedParticipants(Claim claim) {
        if (!participantsVerified(claim)) {
            throw new UnauthorizedException("The claimant and reporter must both be verified before approval or handover.");
        }
    }

    public synchronized Claim submitClaim(String itemId, Map<String, Object> body, User claimant) {
        requireVerified(claimant);
        Item item = itemService.getById(itemId);

        if (claimRepo.findByItemId(itemId).stream().anyMatch(c -> c.getStatus() == ClaimStatus.AWAITING_HANDOVER)) {
            throw new InvalidClaimException("This item is awaiting handover.");
        }
        if (item.getStatus() == ItemStatus.RETURNED) {
            throw new InvalidClaimException("This item has already been returned to its owner.");
        }
        if (claimant.getId().equals(item.getOwnerUserId())) {
            throw new InvalidClaimException("You cannot submit a claim on your own post.");
        }

        // Duplicate active claim prevention (Audit U3)
        boolean hasActive = claimRepo.findByItemId(itemId).stream()
                .anyMatch(c -> claimant.getId().equals(c.getClaimantUserId()) && c.getStatus().isActive());
        if (hasActive) {
            throw new InvalidClaimException("You already have an active claim on this item. Check My Reports for updates.");
        }

        String proofAnswer = requireNonBlank(SimpleJson.str(body, "proofAnswer"), "Ownership proof");
        if (proofAnswer.length() < 5) {
            throw new ValidationException("Please provide a slightly clearer ownership proof (at least 5 characters).");
        }

        // Save proof image in PRIVATE storage (never publicly accessible!)
        String proofImageDataUrl = SimpleJson.str(body, "proofImageDataUrl");
        String savedProofImage = proofImageDataUrl.isEmpty() ? "" : storageService.savePrivateEvidence(proofImageDataUrl);

        Claim claim = new Claim();
        claim.setId(claimRepo.nextId());
        claim.setItemId(item.getId());
        claim.setItemTitle(item.getTitle());
        claim.setClaimantUserId(claimant.getId());
        claim.setClaimantName(claimant.getFullName());
        claim.setClaimantRollNo(claimant.getRollNo());
        claim.setClaimantDepartment(claimant.getDepartment());
        claim.setClaimantEmail(claimant.getEmail());
        claim.setClaimantPhone(claimant.getPhone());
        claim.setProofAnswer(proofAnswer);
        claim.setProofImagePath(savedProofImage);
        claim.setStatus(ClaimStatus.PENDING);
        claim.setCreatedAt(Instant.now().toString());
        claimRepo.save(claim);

        item.setStatus(ItemStatus.CLAIM_PENDING);
        itemRepo.save(item);

        notificationService.notifyUser(
                item.getOwnerUserId(),
                "CLAIM",
                "New Ownership Claim",
                claimant.getFullName() + " (" + claimant.getRollNo() + ") submitted proof for '" + item.getTitle() + "'.",
                item.getId()
        );
        return claim;
    }

    public synchronized Claim addMoreEvidence(String claimId, Map<String, Object> body, User claimant) {
        requireVerified(claimant);
        Claim claim = claimRepo.findById(claimId)
                .orElseThrow(() -> new ItemNotFoundException("Claim not found: " + claimId));
        if (!claimant.getId().equals(claim.getClaimantUserId())) {
            throw new UnauthorizedException("Only the claimant can add evidence to this claim.");
        }
        if (claim.getStatus() != ClaimStatus.MORE_INFO_REQUESTED && claim.getStatus() != ClaimStatus.PENDING) {
            throw new InvalidClaimException("Additional evidence is not needed for this claim status.");
        }
        String extra = requireNonBlank(SimpleJson.str(body, "evidence"), "Additional evidence");
        String img = SimpleJson.str(body, "proofImageDataUrl");
        if (!img.isEmpty()) {
            claim.setProofImagePath(storageService.savePrivateEvidence(img));
        }
        claim.setAdditionalEvidence(extra);
        claim.setStatus(ClaimStatus.PENDING);
        claimRepo.save(claim);

        Item item = itemService.getById(claim.getItemId());
        notificationService.notifyUser(
                item.getOwnerUserId(),
                "CLAIM",
                "Additional Evidence Submitted",
                claimant.getFullName() + " updated their claim proof for '" + item.getTitle() + "'.",
                item.getId()
        );
        return claim;
    }

    public synchronized Claim reviewClaim(String claimId, User reviewer, String action, String note) {
        requireVerified(reviewer);
        Claim claim = claimRepo.findById(claimId)
                .orElseThrow(() -> new ItemNotFoundException("Claim not found: " + claimId));
        Item item = itemService.getById(claim.getItemId());
        itemService.verifyAuthorized(item, reviewer);
        if ("approve".equalsIgnoreCase(action)) requireVerifiedParticipants(claim);

        if (reviewer.getId().equals(claim.getClaimantUserId())) {
            throw new UnauthorizedException("A different reviewer must review your claim.");
        }
        if ("approve".equals(action) && claimRepo.findByItemId(item.getId()).stream()
                .anyMatch(c -> c.getStatus() == ClaimStatus.AWAITING_HANDOVER)) {
            throw new InvalidClaimException("Another claim is already awaiting handover.");
        }
        if (claim.getStatus() != ClaimStatus.PENDING && claim.getStatus() != ClaimStatus.MORE_INFO_REQUESTED) {
            throw new InvalidClaimException("This claim cannot be reviewed in status: " + claim.getStatus().getLabel());
        }

        String now = Instant.now().toString();
        claim.setReviewedAt(now);
        claim.setReviewerNote(note != null ? note.trim() : "");

        switch (action.toLowerCase()) {
            case "request-info" -> {
                claim.setStatus(ClaimStatus.MORE_INFO_REQUESTED);
                claimRepo.save(claim);
                notificationService.notifyUser(
                        claim.getClaimantUserId(),
                        "CLAIM",
                        "More Evidence Requested",
                        "The finder asked for more details about '" + item.getTitle() + "'. " + (note != null ? note : ""),
                        item.getId()
                );
            }
            case "approve" -> {
                // Two-step handover: DO NOT mark item RETURNED yet! Generate a 6-digit handover code.
                String handoverCode = SecurityUtil.generateNumericCode(6);
                claim.setStatus(ClaimStatus.AWAITING_HANDOVER);
                claim.setHandoverCode(handoverCode);
                claimRepo.save(claim);

                notificationService.notifyUser(
                        claim.getClaimantUserId(),
                        "HANDOVER",
                        "Claim approved",
                        "Open My Activity for the handover code for '" + item.getTitle() + "'. Share it only in person.",
                        item.getId()
                );
            }
            case "reject" -> {
                claim.setStatus(ClaimStatus.REJECTED);
                claimRepo.save(claim);
                reconcileItemStatus(item);
                notificationService.notifyUser(
                        claim.getClaimantUserId(),
                        "CLAIM",
                        "Claim Rejected",
                        "Your claim for '" + item.getTitle() + "' was rejected. " + (note != null ? note : ""),
                        item.getId()
                );
            }
            default -> throw new ValidationException("Unknown review action: " + action);
        }
        return claim;
    }

    /**
     * Final step: Finder/Admin enters the 6-digit handover code provided by the claimant
     * at physical pickup. Only now is the item marked RETURNED!
     */
    public synchronized Claim confirmHandover(String claimId, User confirmer, String code) {
        requireVerified(confirmer);
        Claim claim = claimRepo.findById(claimId)
                .orElseThrow(() -> new ItemNotFoundException("Claim not found: " + claimId));
        Item item = itemService.getById(claim.getItemId());
        itemService.verifyAuthorized(item, confirmer);
        requireVerifiedParticipants(claim);

        if (confirmer.getId().equals(claim.getClaimantUserId())) {
            throw new UnauthorizedException("Ask the reporter or another admin to confirm.");
        }
        if (claim.getStatus() != ClaimStatus.AWAITING_HANDOVER) {
            throw new InvalidClaimException("Claim is not awaiting handover confirmation.");
        }
        if (code == null || !claim.getHandoverCode().equals(code.trim())) {
            throw new ValidationException("Incorrect 6-digit handover confirmation code.");
        }

        String now = Instant.now().toString();
        claim.setStatus(ClaimStatus.APPROVED);
        claim.setHandoverConfirmedAt(now);
        claim.setHandoverCode("");
        claimRepo.save(claim);

        // Auto-reject competing active claims
        for (Claim other : claimRepo.findByItemId(item.getId())) {
            if (!other.getId().equals(claim.getId()) && other.getStatus().isActive()) {
                other.setStatus(ClaimStatus.REJECTED);
                other.setReviewerNote("Item handed over to verified owner.");
                other.setReviewedAt(now);
                claimRepo.save(other);
            }
        }

        item.setStatus(ItemStatus.RETURNED);
        itemRepo.save(item);

        notificationService.notifyUser(
                claim.getClaimantUserId(),
                "HANDOVER",
                "Handover Confirmed!",
                "'" + item.getTitle() + "' is officially marked as returned. Thank you for using CampusFind!",
                item.getId()
        );
        return claim;
    }

    // A similarity score alone must never close a report.
    public synchronized void closeRecoveredReport(String claimId, String lostId, User user) {
        requireVerified(user);
        Claim claim = claimRepo.findById(claimId)
                .orElseThrow(() -> new ItemNotFoundException("Claim not found."));
        Item lost = itemService.getById(lostId);
        if (!user.getId().equals(claim.getClaimantUserId()) || !user.getId().equals(lost.getOwnerUserId())) {
            throw new UnauthorizedException("Choose your own lost report.");
        }
        if (claim.getStatus() != ClaimStatus.APPROVED ||
                !"FOUND".equals(itemService.getById(claim.getItemId()).getItemType()) ||
                !"LOST".equals(lost.getItemType()) || lost.getStatus() != ItemStatus.OPEN) {
            throw new InvalidClaimException("Choose an open lost report after a completed handover.");
        }
        boolean linked = itemService.findByOwner(user.getId()).stream()
                .anyMatch(i -> i instanceof LostItem l && claim.getItemId().equals(l.getRecoveredVia()));
        if (linked) throw new InvalidClaimException("This handover already has a linked report.");
        ((LostItem) lost).setRecoveredVia(claim.getItemId());
        lost.setStatus(ItemStatus.RETURNED);
        itemRepo.save(lost);
    }

    public List<Claim> getClaimsForItem(String itemId) {
        itemService.getById(itemId);
        return claimRepo.findByItemId(itemId);
    }

    public List<Claim> getClaimsSubmittedBy(String userId) {
        return claimRepo.findAll().stream()
                .filter(c -> userId != null && userId.equals(c.getClaimantUserId()))
                .toList();
    }

    /**
     * Performance fix (Audit C3): O(N + M) lookup using pre-computed Set of owned item IDs
     * instead of calling itemRepo.findById() inside a stream loop.
     */
    public List<Claim> getClaimsOnItemsOwnedBy(String ownerUserId) {
        Set<String> ownedIds = itemService.findByOwner(ownerUserId).stream()
                .map(Item::getId)
                .collect(Collectors.toSet());
        return claimRepo.findAll().stream()
                .filter(c -> ownedIds.contains(c.getItemId()))
                .toList();
    }

    public List<Claim> getAllClaims() {
        return claimRepo.findAll();
    }

    public boolean canUserAccessPrivateFile(String filePath, User user) {
        if (user == null) return false;
        if (authService.canViewId(user, filePath)) return true;
        if (user.isAdmin()) {
            return claimRepo.findAll().stream().anyMatch(c -> filePath.equals(c.getProofImagePath()));
        }
        if (!user.isIdentityVerified()) return false;
        // Claim proof image where user is claimant or item owner?
        Set<String> ownedItemIds = itemService.findByOwner(user.getId()).stream()
                .map(Item::getId)
                .collect(Collectors.toSet());
        return claimRepo.findAll().stream()
                .filter(c -> filePath.equals(c.getProofImagePath()))
                .anyMatch(c -> user.getId().equals(c.getClaimantUserId()) || ownedItemIds.contains(c.getItemId()));
    }

    public long countPendingClaims() {
        return claimRepo.findAll().stream()
                .filter(c -> c.getStatus().isActive())
                .count();
    }

    private void reconcileItemStatus(Item item) {
        boolean hasOtherActive = claimRepo.findByItemId(item.getId()).stream()
                .anyMatch(c -> c.getStatus().isActive());
        if (!hasOtherActive && item.getStatus() == ItemStatus.CLAIM_PENDING) {
            item.setStatus(ItemStatus.OPEN);
            itemRepo.save(item);
        }
    }

    private String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(fieldName + " is required.");
        }
        return value.trim();
    }
}
