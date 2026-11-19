package com.chronicles.media;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MediaUrlBuilder {

    private final String publicBaseUrl;

    public MediaUrlBuilder(@Value("${media.public-base-url:http://localhost:9000/chronicles}") String publicBaseUrl) {
        if (publicBaseUrl != null && publicBaseUrl.endsWith("/")) {
            this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        } else {
            this.publicBaseUrl = publicBaseUrl;
        }
    }

    public String publicUrl(String key) {
        return publicBaseUrl + "/" + key;
    }

    public String publicUrlOrNull(String key) {
        if (key == null || !MediaAssetService.STORAGE_KEY_PATTERN.matcher(key).matches()) {
            return null;
        }
        return publicUrl(key);
    }
}
