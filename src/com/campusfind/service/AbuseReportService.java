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
    }

    public AbuseReport submit(String itemId, Map<String, Object> body, User reporter) {
        Item item = itemService.getById(itemId);
        String reason = SimpleJson.str(body, "reason");
        if (reason.isEmpty()) {
            throw new ValidationException("Please select a reason for reporting this listing.");
        }
        AbuseReport report = new AbuseReport();
        report.setId(abuseRepo.nextId());
        report.setItemId(item.getId());
        report.setItemTitle(item.getTitle());
        report.setReporterUserId(reporter.getId());
        report.setReporterName(reporter.getFullName() + " (" + reporter.getRollNo() + ")");
        report.setReason(reason);
        report.setDetails(SimpleJson.str(body, "details"));
        report.setStatus("OPEN");
        report.setCreatedAt(Instant.now().toString());
        return abuseRepo.save(report);
    }

    public List<AbuseReport> listAll() {
        return abuseRepo.findAll();
    }

    public AbuseReport updateStatus(String reportId, String status) {
        AbuseReport r = abuseRepo.findById(reportId)
                .orElseThrow(() -> new ItemNotFoundException("Abuse report not found: " + reportId));
        if (!"REVIEWED".equalsIgnoreCase(status) && !"DISMISSED".equalsIgnoreCase(status)) {
            throw new ValidationException("Status must be REVIEWED or DISMISSED.");
        }
        r.setStatus(status.toUpperCase());
        return abuseRepo.save(r);
    }
}
