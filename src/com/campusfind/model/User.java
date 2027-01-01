package com.campusfind.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents a verified college student (or Campus Admin) account in CampusFind.
 *
 * Core Java concepts:
 *  - Encapsulation (private fields, getters/setters)
 *  - Security hygiene: toPublicMap() NEVER exposes passwordHash or passwordSalt!
 *  - Role-Based Access Control (STUDENT vs ADMIN)
 */
public class User {
    public static final String ROLE_STUDENT = "STUDENT";
    public static final String ROLE_ADMIN = "ADMIN";

    private String id;
    private String fullName;
    private String email;
    private boolean emailVerified;
    private String googleSubject = ""; // Google's stable account identifier, never returned to the browser
    public String getGoogleSubject() { return googleSubject; }
    public void setGoogleSubject(String subject) { googleSubject = subject; }
    private IdentityStatus identityStatus; // PENDING_REVIEW, VERIFIED, REJECTED
    private String identityNote;
    private String rollNo;          // University / College Registration or Roll No
    private String department;      // e.g., Computer Science & Engineering
    private String semester;        // e.g., 5th Semester
    private String collegeName;     // e.g., GEC Jamui
    private String phone;
    private String idCardProofPath; // Optional uploaded Student ID card image
    private String role;            // STUDENT or ADMIN
    private String passwordHash;    // SHA-256 + salt hash
    private String passwordSalt;
    private String createdAt;

    public User() {
        this.role = ROLE_STUDENT;
        this.emailVerified = false;
        this.identityStatus = IdentityStatus.PENDING_REVIEW;
    }

    public boolean isIdentityVerified() {
        return identityStatus == IdentityStatus.VERIFIED || isAdmin();
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equalsIgnoreCase(role);
    }

    /**
     * Safe representation returned to the frontend (never includes passwordHash/salt).
     */
    public Map<String, Object> toPublicMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("fullName", fullName != null ? fullName : "");
        map.put("email", email != null ? email : "");
        map.put("emailVerified", emailVerified);
        map.put("identityStatus", identityStatus != null ? identityStatus.name() : IdentityStatus.PENDING_REVIEW.name());
        map.put("identityStatusLabel", identityStatus != null ? identityStatus.getLabel() : IdentityStatus.PENDING_REVIEW.getLabel());
        map.put("identityNote", identityNote != null ? identityNote : "");
        map.put("rollNo", rollNo != null ? rollNo : "");
        map.put("department", department != null ? department : "");
        map.put("semester", semester != null ? semester : "");
        map.put("collegeName", collegeName != null ? collegeName : "");
        map.put("phone", phone != null ? phone : "");
        map.put("idCardProofPath", idCardProofPath != null ? idCardProofPath : "");
        map.put("role", role != null ? role : ROLE_STUDENT);
        map.put("createdAt", createdAt != null ? createdAt : "");
        return map;
    }

    /**
     * Full representation persisted in data/users.json.
     */
    public Map<String, Object> toStorageMap() {
        Map<String, Object> map = toPublicMap();
        if (!googleSubject.isBlank()) map.put("googleSubject", googleSubject);
        map.put("passwordHash", passwordHash != null ? passwordHash : "");
        map.put("passwordSalt", passwordSalt != null ? passwordSalt : "");
        return map;
    }

    // --- Getters & Setters ---
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }

    public IdentityStatus getIdentityStatus() { return identityStatus; }
    public void setIdentityStatus(IdentityStatus identityStatus) { this.identityStatus = identityStatus != null ? identityStatus : IdentityStatus.PENDING_REVIEW; }

    public String getIdentityNote() { return identityNote; }
    public void setIdentityNote(String identityNote) { this.identityNote = identityNote; }

    public String getRollNo() { return rollNo; }
    public void setRollNo(String rollNo) { this.rollNo = rollNo; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getSemester() { return semester; }
    public void setSemester(String semester) { this.semester = semester; }

    public String getCollegeName() { return collegeName; }
    public void setCollegeName(String collegeName) { this.collegeName = collegeName; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getIdCardProofPath() { return idCardProofPath; }
    public void setIdCardProofPath(String idCardProofPath) { this.idCardProofPath = idCardProofPath; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role != null ? role : ROLE_STUDENT; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getPasswordSalt() { return passwordSalt; }
    public void setPasswordSalt(String passwordSalt) { this.passwordSalt = passwordSalt; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
