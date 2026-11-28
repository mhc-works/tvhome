package com.mhc_works.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NetzwerkstatusTest {
    @Test public void wifiShowsItsStrengthAndNoKey() {
        Netzwerkstatus s = Netzwerkstatus.of(false, true, 3, false);
        assertEquals(Netzwerkstatus.Icon.WIFI, s.icon);
        assertEquals(3, s.level);
        assertFalse(s.vpnKey);
    }

    @Test public void wifiWithVpnKeepsTheKey() {
        Netzwerkstatus s = Netzwerkstatus.of(false, true, 2, true);
        assertEquals(Netzwerkstatus.Icon.WIFI, s.icon);
        assertEquals(2, s.level);
        assertTrue(s.vpnKey);
    }

    @Test public void wifiStrengthIsClampedToOneToFour() {
        assertEquals(1, Netzwerkstatus.of(false, true, 0, false).level);
        assertEquals(4, Netzwerkstatus.of(false, true, 9, false).level);
    }

    @Test public void cableShowsLanEvenWhenWifiIsAlsoUp() {
        Netzwerkstatus s = Netzwerkstatus.of(true, true, 3, false);
        assertEquals(Netzwerkstatus.Icon.LAN, s.icon);
        assertFalse(s.vpnKey);
    }

    @Test public void lanWithVpn() {
        Netzwerkstatus s = Netzwerkstatus.of(true, true, 0, true);
        assertEquals(Netzwerkstatus.Icon.LAN, s.icon);
        assertTrue(s.vpnKey);
    }

    @Test public void offlineShowsWifiOff() {
        Netzwerkstatus s = Netzwerkstatus.of(false, false, 0, false);
        assertEquals(Netzwerkstatus.Icon.WIFI_OFF, s.icon);
        assertFalse(s.vpnKey);
    }

    @Test public void offlineWithVpnStillShowsTheKey() {
        Netzwerkstatus s = Netzwerkstatus.of(false, false, 0, true);
        assertEquals(Netzwerkstatus.Icon.WIFI_OFF, s.icon);
        assertTrue(s.vpnKey);
    }
}
