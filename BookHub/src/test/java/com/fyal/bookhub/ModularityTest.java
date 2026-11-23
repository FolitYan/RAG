package com.fyal.bookhub;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {

    @Test
    void verifyModules() {
        ApplicationModules.of(BookhubApplication.class).verify();
    }
}
