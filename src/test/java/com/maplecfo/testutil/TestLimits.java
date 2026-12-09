package com.maplecfo.testutil;

import com.maplecfo.automation.limits.BundledLimitsProvider;
import com.maplecfo.automation.limits.LimitsService;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Fixed contribution limits for tests (latest year 2026). The real src/main/resources/contribution_limits.json
 * is updated by the weekly limits bot (F15), so tests that depend on which years are known use this copy
 * instead; a data update can then never break the build.
 */
public final class TestLimits {

    /** Classpath location of the fixture (src/test/resources/fixtures/contribution_limits_2026.json). */
    public static final String RESOURCE = "/fixtures/contribution_limits_2026.json";

    private TestLimits() {
    }

    public static BundledLimitsProvider provider() {
        return new BundledLimitsProvider(RESOURCE);
    }

    public static LimitsService service() {
        return new LimitsService(java.util.List.of(provider()));
    }

    public static String json() {
        try (InputStream in = TestLimits.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("missing test fixture " + RESOURCE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
