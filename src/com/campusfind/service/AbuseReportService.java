package com.campusfind.service;

import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.ValidationException;
import com.campusfind.model.AbuseReport;
import com.campusfind.model.Item;
import com.campusfind.model.User;
import com.campusfind.repository.FileAbuseReportRepository;
import com.campusfind.util.SimpleJson;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Allows students to report suspicious, spam, or abusive listings for Admin review.
 */
public class AbuseReportService {
    private final FileAbuseReportRepository abuseRepo;
    private final ItemService itemService;

    public AbuseReportService(FileAbuseReportRepository abuseRepo, ItemService itemService) {
        this.abuseRepo = abuseRepo;
        this.itemService = itemService;
        for (AbuseReport report : abuseRepo.findAll()) {
            if ("HIDDEN".equals(report.getStatus())) itemService.setHidden(report.getItemId(), true);
        }
    }

    public synchronized AbuseReport submit(String itemId, Map<String, Object> body, User reporter) {
        Item item = itemService.getById(itemId);
        String reason = SimpleJson.str(body, "reason");
        if (reason.isEmpty()) {
            throw new ValidationException("Please select a reason for reporting this listing.");
        }
        String details = SimpleJson.str(body, "details");
        if (reason.length() > 300 || details.length() > 600)
            throw new ValidationException("Shorten the reason or details before submitting.");
        if ("Other".equalsIgnoreCase(reason) && details.isBlank())
            throw new ValidationException("Please explain what is wrong with this post.");
        AbuseReport report = new AbuseReport();
        report.setId(abuseRepo.nextId());
        report.setItemId(item.getId());
        report.setItemTitle(item.getTitle());
        report.setReporterUserId(reporter.getId());
        report.setReporterName(reporter.getFullName() + " (" + reporter.getRollNo() + ")");
        report.setReason(reason);
        report.setDetails(details);
        report.setStatus("OPEN");
        report.setCreatedAt(Instant.now().toString());
        return abuseRepo.save(report);
    }

    public List<AbuseReport> listAll() {
        return abuseRepo.findAll();
    }

    public AbuseReport get(String id) {
        return abuseRepo.findById(id)
                .orElseThrow(() -> new ItemNotFoundException("Complaint not found."));
    }

    public synchronized AbuseReport updateStatus(String reportId, String status) {
        AbuseReport report = get(reportId);
        String before = report.getStatus();
        boolean restore = "RESTORED".equals(status);
        if (!java.util.Set.of("REVIEWED", "DISMISSED", "HIDDEN", "RESTORED").contains(status))
            throw new ValidationException("Choose a valid complaint decision.");
        if (!(restore ? "HIDDEN" : "OPEN").equals(before))
            throw new ValidationException("This complaint changed. Refresh the review center.");
        if ("HIDDEN".equals(status)) {
            Item item = itemService.getById(report.getItemId());
            if (item.getStatus() == com.campusfind.model.ItemStatus.CLAIM_PENDING)
                throw new ValidationException("Resolve active ownership claims first.");
        }
        report.setStatus(status);
        try {
            abuseRepo.save(report);
        } catch (RuntimeException failure) {
            report.setStatus(before);
            throw failure;
        }
        if (restore || "HIDDEN".equals(status))
            itemService.setHidden(report.getItemId(), !restore);
        return report;
    }
}
