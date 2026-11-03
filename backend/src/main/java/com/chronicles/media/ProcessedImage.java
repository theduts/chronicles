package com.chronicles.media;

public record ProcessedImage(
    byte[] bytes,
    String contentType,
    String extension,
    int width,
    int height
) {}
