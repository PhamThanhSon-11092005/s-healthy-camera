package com.app_theo_doi_suc_khoe.config;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CareFeaturesController {
    private final CareFeatures features;

    CareFeaturesController(CareFeatures features) {
        this.features = features;
    }

    record Settings(boolean institutionalCareEnabled) {}

    @GetMapping("/api/v1/care-features")
    Settings settings() {
        return new Settings(features.institutionalCareEnabled());
    }
}

