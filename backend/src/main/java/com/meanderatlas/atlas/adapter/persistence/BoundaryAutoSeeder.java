package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.application.SeedRegionBoundaries;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.boundaries-auto-seed",
        havingValue = "true",
        matchIfMissing = true)
class BoundaryAutoSeeder implements ApplicationRunner {

    private final SeedRegionBoundaries seedRegionBoundaries;

    BoundaryAutoSeeder(SeedRegionBoundaries seedRegionBoundaries) {
        this.seedRegionBoundaries = seedRegionBoundaries;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedRegionBoundaries.execute(false);
    }
}
