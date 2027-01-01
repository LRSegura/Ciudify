package com.ciudify.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BootstrapEnvironmentTest {
    @Test
    void runsOnTheRequiredJavaFeatureVersion() {
        assertEquals(25, Runtime.version().feature(),
                "Ciudify bootstrap requires Java 25");
    }
}
