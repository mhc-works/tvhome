package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HeaderLabelTest {
    @Test public void centredUnderTheIcon() {
        assertEquals(450, HeaderLabel.left(500, 100, 1920, 24));
    }

    @Test public void staysInsideTheLeftEdge() {
        assertEquals(24, HeaderLabel.left(40, 100, 1920, 24));
    }

    @Test public void staysInsideTheRightEdge() {
        assertEquals(1920 - 24 - 100, HeaderLabel.left(1900, 100, 1920, 24));
    }
}
