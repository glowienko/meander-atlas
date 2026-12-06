package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.application.SeedCities;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.cities-auto-seed", havingValue = "true", matchIfMissing = true)
class CityAutoSeeder implements ApplicationRunner {

    private final SeedCities seedCities;

    CityAutoSeeder(SeedCities seedCities) {
        this.seedCities = seedCities;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedCities.execute();
    }
}
