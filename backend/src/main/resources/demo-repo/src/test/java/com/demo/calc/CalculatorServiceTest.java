package com.demo.calc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CalculatorServiceTest {

    private final CalculatorService service = new CalculatorService();

    @Test
    void addsNumbers() {
        assertEquals(7.0, service.add(3.0, 4.0), 0.0001);
    }

    @Test
    void dividesNumbersAndGuardsZero() {
        assertEquals(2.5, service.divide(5.0, 2.0), 0.0001);
        assertThrows(IllegalArgumentException.class, () -> service.divide(5.0, 0.0));
    }

    // AUTODEV_TEST_EXTENSION_POINT
}
