package com.kami.qqbot.BilibiliRelated;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CompactNumberFormatterTest {

    @Test
    void formatsCompactCountsAndMissingValues() {
        assertEquals("—", CompactNumberFormatter.format(-1));
        assertEquals("800", CompactNumberFormatter.format(800));
        assertEquals("6.8k", CompactNumberFormatter.format(6800));
        assertEquals("1.0w", CompactNumberFormatter.format(9999));
        assertEquals("25.0w", CompactNumberFormatter.format(250_000));
        assertEquals("99.9w", CompactNumberFormatter.format(999_000));
        assertEquals("1.0m", CompactNumberFormatter.format(999_999));
        assertEquals("100m", CompactNumberFormatter.format(100_000_000));
    }
}
