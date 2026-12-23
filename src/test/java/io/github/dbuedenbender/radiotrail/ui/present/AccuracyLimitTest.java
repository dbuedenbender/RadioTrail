package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AccuracyLimitTest {

    @Test
    void roundsAndLimitsStoredValues() {
        assertEquals(10, AccuracyLimit.of(10));
        assertEquals(11, AccuracyLimit.of(10.6));
        assertEquals(AccuracyLimit.MIN, AccuracyLimit.of(0));
        assertEquals(AccuracyLimit.MAX, AccuracyLimit.of(1e9));
    }

    @Test
    void keepsThePreviousValueForUnusableInput() {
        assertEquals(25, AccuracyLimit.parse(" 25 ", 10));
        assertEquals(10, AccuracyLimit.parse("", 10));
        assertEquals(10, AccuracyLimit.parse("abc", 10));
        assertEquals(10, AccuracyLimit.parse("99999999999999999999", 10));
    }

    @Test
    void limitsEnteredValues() {
        assertEquals(AccuracyLimit.MIN, AccuracyLimit.parse("0", 10));
        assertEquals(AccuracyLimit.MAX, AccuracyLimit.parse("99999", 10));
    }
}
