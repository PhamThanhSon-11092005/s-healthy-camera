package com.app_theo_doi_suc_khoe.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CareFeatures {
    private final boolean institutionalCareEnabled;

    public CareFeatures(@Value("${app.features.institutional-care-enabled:false}") boolean institutionalCareEnabled) {
        this.institutionalCareEnabled = institutionalCareEnabled;
    }

    public boolean institutionalCareEnabled() {
        return institutionalCareEnabled;
    }
}
