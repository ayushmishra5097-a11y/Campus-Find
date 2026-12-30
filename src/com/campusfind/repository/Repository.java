package com.campusfind.repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic Repository interface defining standard CRUD operations.
 *
 * Core Java concepts:
 *  - Generics (`<T>`)
 *  - Interface-based Abstraction (services depend on this contract, not storage details!)
 *  - Optional<T> (null-safe lookups)
 */
public interface Repository<T> {
    T save(T entity);
    Optional<T> findById(String id);
    List<T> findAll();
    boolean deleteById(String id);
}
