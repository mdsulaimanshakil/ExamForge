package com.examforge.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.mock.env.MockEnvironment;

class CloudPlatformEnvironmentPostProcessorTest {

    private final CloudPlatformEnvironmentPostProcessor processor = new CloudPlatformEnvironmentPostProcessor();
    private final SpringApplication application = new SpringApplication();

    @Test
    void convertsRailwayPostgresUrlAndPublicDomainWhenStandardVarsAreAbsent() {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources()
                .addFirst(new MapPropertySource(
                        "mockEnv",
                        Map.of(
                                "DATABASE_URL",
                                "postgresql://postgres:p%40ss+word@postgres.railway.internal:5432/railway?sslmode=disable",
                                "RAILWAY_PUBLIC_DOMAIN",
                                "examforge-production.up.railway.app")));

        processor.postProcessEnvironment(env, application);

        assertThat(env.getProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://postgres.railway.internal:5432/railway?sslmode=disable");
        assertThat(env.getProperty("DB_USERNAME")).isEqualTo("postgres");
        assertThat(env.getProperty("DB_PASSWORD")).isEqualTo("p@ss+word");
        assertThat(env.getProperty("CORS_ALLOWED_ORIGINS")).isEqualTo("https://examforge-production.up.railway.app");
    }

    @Test
    void doesNotOverrideExplicitDbAndCorsSettings() {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources()
                .addFirst(new MapPropertySource(
                        "mockEnv",
                        Map.of(
                                "DATABASE_URL",
                                "postgres://ignored:ignored@other:5432/other",
                                "DB_URL",
                                "jdbc:postgresql://custom:5432/examforge",
                                "DB_USERNAME",
                                "custom_user",
                                "DB_PASSWORD",
                                "custom_pass",
                                "RAILWAY_PUBLIC_DOMAIN",
                                "ignored.up.railway.app",
                                "CORS_ALLOWED_ORIGINS",
                                "https://custom.example.com")));

        processor.postProcessEnvironment(env, application);

        assertThat(env.getProperty("DB_URL")).isEqualTo("jdbc:postgresql://custom:5432/examforge");
        assertThat(env.getProperty("DB_USERNAME")).isEqualTo("custom_user");
        assertThat(env.getProperty("DB_PASSWORD")).isEqualTo("custom_pass");
        assertThat(env.getProperty("CORS_ALLOWED_ORIGINS")).isEqualTo("https://custom.example.com");
    }

    @Test
    void skipsFallbacksUnderTestProfileAndIgnoresMalformedUrls() {
        MockEnvironment testEnv = new MockEnvironment();
        testEnv.setActiveProfiles("test");
        testEnv.setProperty("DATABASE_URL", "postgresql://u:p@host:5432/db");
        testEnv.setProperty("RAILWAY_PUBLIC_DOMAIN", "example.up.railway.app");

        processor.postProcessEnvironment(testEnv, application);

        assertThat(testEnv.getProperty("DB_URL")).isNull();
        assertThat(testEnv.getProperty("CORS_ALLOWED_ORIGINS")).isNull();
        assertThat(CloudPlatformEnvironmentPostProcessor.parsePostgresUrl("not-a-url"))
                .isNull();
        assertThat(CloudPlatformEnvironmentPostProcessor.parsePostgresUrl("mysql://u:p@host:3306/db"))
                .isNull();
    }

    @Test
    void springFactoriesLoadsProcessorAndProdYamlResolvesDatabaseUrlAndPgVars() throws IOException {
        List<String> factoryNames = SpringFactoriesLoader.loadFactoryNames(
                EnvironmentPostProcessor.class, getClass().getClassLoader());
        assertThat(factoryNames).contains(CloudPlatformEnvironmentPostProcessor.class.getName());

        List<PropertySource<?>> prodSources = new YamlPropertySourceLoader()
                .load("application-prod.yml", new ClassPathResource("application-prod.yml"));

        MockEnvironment databaseUrlEnv = new MockEnvironment();
        prodSources.forEach(databaseUrlEnv.getPropertySources()::addLast);
        databaseUrlEnv
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "mockEnv", Map.of("DATABASE_URL", "postgres://railway_user:secret@pg.internal:5432/railway")));
        processor.postProcessEnvironment(databaseUrlEnv, application);

        assertThat(databaseUrlEnv.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://pg.internal:5432/railway");
        assertThat(databaseUrlEnv.getProperty("spring.datasource.username")).isEqualTo("railway_user");
        assertThat(databaseUrlEnv.getProperty("spring.datasource.password")).isEqualTo("secret");

        MockEnvironment pgVarsEnv = new MockEnvironment();
        prodSources.forEach(pgVarsEnv.getPropertySources()::addLast);
        pgVarsEnv
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "mockEnv",
                        Map.of(
                                "PGHOST",
                                "pg.railway.internal",
                                "PGPORT",
                                "6543",
                                "PGDATABASE",
                                "examforge_prod",
                                "PGUSER",
                                "pguser",
                                "PGPASSWORD",
                                "pgpass")));
        processor.postProcessEnvironment(pgVarsEnv, application);

        assertThat(pgVarsEnv.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://pg.railway.internal:6543/examforge_prod");
        assertThat(pgVarsEnv.getProperty("spring.datasource.username")).isEqualTo("pguser");
        assertThat(pgVarsEnv.getProperty("spring.datasource.password")).isEqualTo("pgpass");
    }
}
