package com.campusfind.util;

import com.campusfind.model.CampusLocation;
import com.campusfind.model.Claim;
import com.campusfind.model.ClaimStatus;
import com.campusfind.model.FoundItem;
import com.campusfind.model.Item;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.LostItem;
import com.campusfind.repository.FileClaimRepository;
import com.campusfind.repository.FileItemRepository;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Seeds realistic college campus demo items & one pending proof claim on first launch.
 */
public final class SeedDataLoader {
    private static final String DEMO_PASSKEY = "1234";

    private SeedDataLoader() {}

    public static void seedIfEmpty(FileItemRepository itemRepo, FileClaimRepository claimRepo) {
        if (!itemRepo.isEmpty()) {
            return;
        }

        // --- 1. LOST item (owned by demo student USR-1001, matches FND-102!) ---
        LostItem l1 = new LostItem();
        l1.setId(itemRepo.nextId("LST"));
        l1.setTitle("Casio fx-991EX Scientific Calculator");
        l1.setCategory(ItemCategory.STATIONERY);
        l1.setLocation(CampusLocation.LIBRARY);
        l1.setLocationDetail("2nd Floor, Silent Reading Hall, near window seats");
        l1.setEventDate(LocalDate.now().minusDays(2).toString());
        l1.setDescription("Black Casio fx-991EX ClassWiz calculator inside a grey slide cover. Has my initials on the back edge.");
        l1.setOwnerUserId("USR-1001");
        l1.setReporterName("Ayush Kumar");
        l1.setReporterRollNo("23CS015");
        l1.setReporterDepartment("Computer Science & Engineering");
        l1.setReporterEmail("student@campus.edu");
        l1.setReporterPhone("+91 98765 00015");
        l1.setRewardNote("Coffee treat at the canteen if found!");
        applyPasskey(l1);
        l1.setCreatedAt(Instant.now().minusSeconds(172800).toString());
        itemRepo.save(l1);

        // --- 2. FOUND item (smart matches LST-101!) ---
        FoundItem f1 = new FoundItem();
        f1.setId(itemRepo.nextId("FND"));
        f1.setTitle("Black Casio Scientific Calculator");
        f1.setCategory(ItemCategory.STATIONERY);
        f1.setLocation(CampusLocation.LIBRARY);
        f1.setLocationDetail("Found on Desk #14, 2nd Floor Reading Hall");
        f1.setEventDate(LocalDate.now().minusDays(1).toString());
        f1.setDescription("Black Casio ClassWiz calculator with grey slide cover left on a study table after afternoon exam prep.");
        f1.setVerificationQuestion("What initials or sticker are marked on the back of the slide cover?");
        f1.setPickupLocation("Central Library Issue Desk");
        f1.setOwnerUserId("USR-1002");
        f1.setReporterName("Priya Singh");
        f1.setReporterRollNo("23EC019");
        f1.setReporterDepartment("Electronics & Communication");
        f1.setReporterEmail("priya.singh@campus.edu");
        f1.setReporterPhone("+91 98765 22019");
        applyPasskey(f1);
        f1.setCreatedAt(Instant.now().minusSeconds(86400).toString());
        itemRepo.save(f1);

        // --- 3. FOUND item owned by demo student USR-1001 with a PENDING claim to review! ---
        FoundItem f2 = new FoundItem();
        f2.setId(itemRepo.nextId("FND"));
        f2.setTitle("Boat Airdopes Wireless Earbuds");
        f2.setCategory(ItemCategory.ELECTRONICS);
        f2.setLocation(CampusLocation.AUDITORIUM);
        f2.setLocationDetail("Row F, seat 12 after coding seminar");
        f2.setEventDate(LocalDate.now().minusDays(1).toString());
        f2.setDescription("Matte navy blue Boat Airdopes charging case with both earbuds inside.");
        f2.setVerificationQuestion("What small scratch or sticker is inside the lid, and what is the Bluetooth device name?");
        f2.setPickupLocation("Student Help Desk (Admin Block)");
        f2.setStatus(ItemStatus.CLAIM_PENDING);
        f2.setOwnerUserId("USR-1001");
        f2.setReporterName("Ayush Kumar");
        f2.setReporterRollNo("23CS015");
        f2.setReporterDepartment("Computer Science & Engineering");
        f2.setReporterEmail("student@campus.edu");
        f2.setReporterPhone("+91 98765 00015");
        applyPasskey(f2);
        f2.setCreatedAt(Instant.now().minusSeconds(64800).toString());
        itemRepo.save(f2);

        if (claimRepo.isEmpty()) {
            Claim c1 = new Claim();
            c1.setId(claimRepo.nextId());
            c1.setItemId(f2.getId());
            c1.setItemTitle(f2.getTitle());
            c1.setClaimantUserId("USR-1003");
            c1.setClaimantName("Karan Patel");
            c1.setClaimantRollNo("24CS105");
            c1.setClaimantDepartment("Computer Science & Engineering");
            c1.setClaimantEmail("karan.patel@campus.edu");
            c1.setClaimantPhone("+91 98765 44105");
            c1.setProofAnswer("It pairs as 'Karan-Airdopes' on Bluetooth, and has a small diagonal scratch near the left magnet inside the lid.");
            c1.setStatus(ClaimStatus.PENDING);
            c1.setCreatedAt(Instant.now().minusSeconds(21600).toString());
            claimRepo.save(c1);
        }

        // --- 4. LOST item ---
        LostItem l2 = new LostItem();
        l2.setId(itemRepo.nextId("LST"));
        l2.setTitle("HP 65W Blue-Pin Laptop Charger");
        l2.setCategory(ItemCategory.ELECTRONICS);
        l2.setLocation(CampusLocation.LAB_BLOCK);
        l2.setLocationDetail("Java Programming Lab 2, Row 3");
        l2.setEventDate(LocalDate.now().minusDays(3).toString());
        l2.setDescription("Original HP 65W laptop adapter with white tape wrapped near the adapter plug.");
        l2.setOwnerUserId("USR-1004");
        l2.setReporterName("Sneha Kumari");
        l2.setReporterRollNo("23CS061");
        l2.setReporterDepartment("Computer Science & Engineering");
        l2.setReporterEmail("sneha.k@campus.edu");
        l2.setReporterPhone("+91 98765 55061");
        l2.setRewardNote("Urgently needed for practical exams!");
        applyPasskey(l2);
        l2.setCreatedAt(Instant.now().minusSeconds(259200).toString());
        itemRepo.save(l2);

        // --- 5. FOUND item ---
        FoundItem f3 = new FoundItem();
        f3.setId(itemRepo.nextId("FND"));
        f3.setTitle("Steel Blue Milton Water Bottle");
        f3.setCategory(ItemCategory.BOTTLES_BAGS);
        f3.setLocation(CampusLocation.CANTEEN);
        f3.setLocationDetail("Corner bench near juice counter");
        f3.setEventDate(LocalDate.now().toString());
        f3.setDescription("1L stainless steel insulated blue bottle with a black sports cap.");
        f3.setVerificationQuestion("What sticker or dent does the bottom of the bottle have?");
        f3.setPickupLocation("Canteen Counter Manager");
        f3.setOwnerUserId("USR-1005");
        f3.setReporterName("Ankit Raj");
        f3.setReporterRollNo("24EE027");
        f3.setReporterDepartment("Electrical Engineering");
        f3.setReporterEmail("ankit.raj@campus.edu");
        f3.setReporterPhone("+91 98765 66027");
        applyPasskey(f3);
        f3.setCreatedAt(Instant.now().minusSeconds(7200).toString());
        itemRepo.save(f3);

        // --- 6. RETURNED item ---
        FoundItem f4 = new FoundItem();
        f4.setId(itemRepo.nextId("FND"));
        f4.setTitle("College Bus Pass & Keychain");
        f4.setCategory(ItemCategory.ID_CARDS);
        f4.setLocation(CampusLocation.MAIN_GATE);
        f4.setLocationDetail("Near Security Booth #1");
        f4.setEventDate(LocalDate.now().minusDays(4).toString());
        f4.setDescription("Laminated campus bus pass attached to a silver ring with two brass keys.");
        f4.setVerificationQuestion("What is the route number on the bus pass?");
        f4.setPickupLocation("Main Gate Security Office");
        f4.setStatus(ItemStatus.RETURNED);
        f4.setOwnerUserId("USR-1006");
        f4.setReporterName("Deepak Kumar");
        f4.setReporterRollNo("22CE014");
        f4.setReporterDepartment("Civil Engineering");
        f4.setReporterEmail("deepak.k@campus.edu");
        f4.setReporterPhone("+91 98765 77014");
        applyPasskey(f4);
        f4.setCreatedAt(Instant.now().minusSeconds(345600).toString());
        itemRepo.save(f4);
    }

    private static void applyPasskey(Item item) {
        String salt = SecurityUtil.generateSalt();
        item.setPasskeySalt(salt);
        item.setPasskeyHash(SecurityUtil.hashWithSalt(DEMO_PASSKEY, salt));
    }
}
