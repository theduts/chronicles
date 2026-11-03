package com.chronicles.service;

import java.util.List;

public interface FileStorageService {
    void put(String key, byte[] bytes, String contentType);
    void remove(String key);
    List<StoredObject> list();
}
