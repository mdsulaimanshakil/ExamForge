package com.examforge.common.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.Profiles;

/**
 * Bridges PaaS environment conventions (such as Railway's {@code DATABASE_URL} and {@code
 * RAILWAY_PUBLIC_DOMAIN}) into ExamForge's standard properties without overriding explicitly set
 * {@code DB_*}, {@code SPRING_DATASOURCE_*}, {@code PG*}, or {@code CORS_ALLOWED_ORIGINS} values.
 */
public class CloudPlatformEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "cloudPlatformFallbacks";

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.acceptsProfiles(Profiles.of("test"))) {
            return;
        }

        Map<String, Object> fallbacks = new LinkedHashMap<>();

        String databaseUrl = environment.getProperty("DATABASE_URL");
        if (hasText(databaseUrl)) {
            ParsedDatabaseUrl parsed = parsePostgresUrl(databaseUrl);
            if (parsed != null) {
                if (!hasAnyText(environment, "DB_URL", "SPRING_DATASOURCE_URL", "DB_HOST", "PGHOST")) {
                    fallbacks.put("DB_URL", parsed.jdbcUrl());
                }
                if (hasText(parsed.username())
                        && !hasAnyText(environment, "DB_USERNAME", "SPRING_DATASOURCE_USERNAME", "PGUSER")) {
                    fallbacks.put("DB_USERNAME", parsed.username());
                }
                if (hasText(parsed.password())
                        && !hasAnyText(environment, "DB_PASSWORD", "SPRING_DATASOURCE_PASSWORD", "PGPASSWORD")) {
                    fallbacks.put("DB_PASSWORD", parsed.password());
                }
            }
        }

        String railwayDomain = environment.getProperty("RAILWAY_PUBLIC_DOMAIN");
        if (hasText(railwayDomain) && !hasAnyText(environment, "CORS_ALLOWED_ORIGINS")) {
            String trimmed = railwayDomain.trim();
            String origin =
                    (trimmed.startsWith("https://") || trimmed.startsWith("http://")) ? trimmed : "https://" + trimmed;
            fallbacks.put("CORS_ALLOWED_ORIGINS", origin);
        }

        if (!fallbacks.isEmpty()) {
            environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, fallbacks));
        }
    }

    static ParsedDatabaseUrl parsePostgresUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("jdbc:postgresql://")) {
            return new ParsedDatabaseUrl(trimmed, null, null);
        }
        if (!trimmed.startsWith("postgres://") && !trimmed.startsWith("postgresql://")) {
            return null;
        }
        try {
            URI uri = URI.create(trimmed);
            String host = uri.getHost();
            String rawPath = uri.getRawPath();
            if (!hasText(host) || !hasText(rawPath) || "/".equals(rawPath)) {
                return null;
            }
            String database = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
            StringBuilder jdbcUrl = new StringBuilder("jdbc:postgresql://").append(host);
            if (uri.getPort() > 0) {
                jdbcUrl.append(':').append(uri.getPort());
            }
            jdbcUrl.append('/').append(database);
            if (hasText(uri.getRawQuery())) {
                jdbcUrl.append('?').append(uri.getRawQuery());
            }

            String username = null;
            String password = null;
            String rawUserInfo = uri.getRawUserInfo();
            if (hasText(rawUserInfo)) {
                int colonIndex = rawUserInfo.indexOf(':');
                if (colonIndex >= 0) {
                    username = percentDecode(rawUserInfo.substring(0, colonIndex));
                    password = percentDecode(rawUserInfo.substring(colonIndex + 1));
                } else {
                    username = percentDecode(rawUserInfo);
                }
            }
            return new ParsedDatabaseUrl(jdbcUrl.toString(), username, password);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String percentDecode(String raw) {
        return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static boolean hasAnyText(ConfigurableEnvironment environment, String... keys) {
        for (String key : keys) {
            if (hasText(environment.getProperty(key))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    record ParsedDatabaseUrl(String jdbcUrl, String username, String password) {}
}
