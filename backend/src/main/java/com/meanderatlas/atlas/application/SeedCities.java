package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.domain.cities.City;
import com.meanderatlas.atlas.domain.cities.CityRepository;
import com.meanderatlas.atlas.domain.cities.GeonamesCitiesParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class SeedCities {

    private static final Logger LOG = LoggerFactory.getLogger(SeedCities.class);

    private final CityRepository cityRepository;
    private final Path citiesFile;
    private final TransactionOperations transactionOperations;

    public SeedCities(
            CityRepository cityRepository,
            @Value(
                            "${app.cities-file:${user.home}/meander-atlas-data/boundaries/geonames-cities15000.tsv}")
                    String citiesFile,
            TransactionOperations transactionOperations) {
        this.cityRepository = cityRepository;
        this.citiesFile = Path.of(citiesFile).toAbsolutePath().normalize();
        this.transactionOperations = transactionOperations;
    }

    public void execute() {
        if (cityRepository.count() > 0) {
            return;
        }
        if (!Files.isRegularFile(citiesFile)) {
            return;
        }
        List<City> cities = readCities();
        if (cities.isEmpty()) {
            return;
        }
        int inserted =
                Objects.requireNonNullElse(
                        transactionOperations.execute(_ -> cityRepository.insertAll(cities)), 0);
        LOG.info("Seeded {} GeoNames cities from {}", inserted, citiesFile);
    }

    private List<City> readCities() {
        try {
            return GeonamesCitiesParser.parseFile(citiesFile);
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Failed to read GeoNames cities file: " + citiesFile, ex);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid GeoNames cities file: " + citiesFile, ex);
        }
    }
}
