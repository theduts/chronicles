package com.chronicles.service;

public interface FileStorageService {
    void put(String key, byte[] bytes, String contentType);
}
