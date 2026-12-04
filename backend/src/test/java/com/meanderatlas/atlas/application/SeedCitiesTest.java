package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.atlas.domain.cities.City;
import com.meanderatlas.atlas.domain.cities.CityRepository;
import com.meanderatlas.atlas.domain.cities.CityTestData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionOperations;

class SeedCitiesTest {

    @Test
    void skipsWhenCitiesAlreadySeeded(@TempDir Path tempDir) throws IOException {
        CityTestData.writeCitiesTsv(tempDir);
        FakeCityRepository cityRepository = new FakeCityRepository();
        cityRepository.stored.add(CityTestData.KRAKOW);
        SeedCities useCase = seedCities(cityRepository, tempDir);

        useCase.execute();

        assertThat(cityRepository.stored).hasSize(1);
        assertThat(cityRepository.insertCalls).isZero();
    }

    @Test
    void noOpsWhenFileAbsent(@TempDir Path tempDir) {
        FakeCityRepository cityRepository = new FakeCityRepository();
        SeedCities useCase = seedCities(cityRepository, tempDir);

        useCase.execute();

        assertThat(cityRepository.stored).isEmpty();
        assertThat(cityRepository.insertCalls).isZero();
    }

    @Test
    void seedsFixtureCitiesIdempotently(@TempDir Path tempDir) throws IOException {
        CityTestData.writeCitiesTsv(tempDir);
        FakeCityRepository cityRepository = new FakeCityRepository();
        SeedCities useCase = seedCities(cityRepository, tempDir);

        useCase.execute();

        assertThat(cityRepository.stored)
                .containsExactly(
                        CityTestData.KRAKOW,
                        CityTestData.WARSAW,
                        CityTestData.PARIS_FR,
                        CityTestData.PARIS_TX,
                        CityTestData.SAMARKAND,
                        CityTestData.COPENHAGEN);
        assertThat(cityRepository.insertCalls).isEqualTo(1);

        useCase.execute();

        assertThat(cityRepository.stored).hasSize(6);
        assertThat(cityRepository.insertCalls).isEqualTo(1);
    }

    @Test
    void failsFastOnInvalidFile(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve(CityTestData.CITIES_FILE_NAME), CityTestData.wrongColumnCountTsv());
        SeedCities useCase = seedCities(new FakeCityRepository(), tempDir);

        assertThatThrownBy(useCase::execute)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid GeoNames cities file");
    }

    private static SeedCities seedCities(CityRepository cityRepository, Path tempDir) {
        return new SeedCities(
                cityRepository,
                tempDir.resolve(CityTestData.CITIES_FILE_NAME).toString(),
                TransactionOperations.withoutTransaction());
    }

    private static final class FakeCityRepository implements CityRepository {

        private final List<City> stored = new ArrayList<>();
        private int insertCalls;

        @Override
        public long count() {
            return stored.size();
        }

        @Override
        public int insertAll(List<City> cities) {
            insertCalls++;
            stored.addAll(cities);
            return cities.size();
        }
    }
}
