package com.chronicles.service;

import java.time.Instant;

/**
 * Representação de um objeto armazenado no storage para fins de reconciliação e inspeção.
 */
public record StoredObject(String key, long size, Instant lastModified) {
}
