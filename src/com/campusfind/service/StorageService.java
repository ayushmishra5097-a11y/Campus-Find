package com.campusfind.service;

import java.nio.file.Path;

/**
 * Abstraction for storing uploaded images and private evidence.
 *
 * Implementations:
 *  - LocalStorageService (development / single-container volume)
 *  - CloudinaryStorageService (Cloudinary public photos and PostgreSQL private evidence)
 */
public interface StorageService {
    String savePublicItemImage(String dataUrl);
    String savePrivateEvidence(String dataUrl);
    Path resolveLocalFile(String relativePath);
    boolean isPrivatePath(String path);
}
