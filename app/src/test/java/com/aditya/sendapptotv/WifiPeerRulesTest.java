package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;
public class WifiPeerRulesTest {
    @Test public void limitsDestinationsToLocalHosts() {
        assertTrue(WifiPeerRules.allowed("192.168.50.11","192.168.50.161",24));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","192.168.51.161",24));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","192.168.50.011",24));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","192.168.50.0",24));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","192.168.50.255",24));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","malicious.example",24));
        assertTrue(WifiPeerRules.allowed("192.168.50.10","192.168.50.11",31));
        assertFalse(WifiPeerRules.allowed("192.168.50.11","192.168.50.12",32));
    }
    @Test public void sanitizesAdvertisedNames() {
        assertEquals("Airtel IPTV",WifiPeerRules.name("Airtel\nIPTV"));
        assertEquals("Wi-Fi receiver",WifiPeerRules.name("\u202E"));
    }
}
