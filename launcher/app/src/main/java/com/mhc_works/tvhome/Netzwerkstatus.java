package com.mhc_works.tvhome;

/**
 * Netzwerkstatus: the network state turned into what the top bar shows. A pure model; the view only renders it.
 * The icon is Wi-Fi (with a strength of 1 to 4), LAN, or Android's Wi-Fi-off glyph when there is no network.
 * The VPN key shows whenever a VPN is connected, focused or not. There is no Wi-Fi name: Android hides it without a
 * location right, and the launcher asks for none (docs/adr/0009-no-wifi-name.md).
 */
final class Netzwerkstatus {
    enum Icon { WIFI, LAN, WIFI_OFF }

    final Icon icon;
    /** 1 to 4 for {@link Icon#WIFI}, otherwise 0. */
    final int level;
    final boolean vpnKey;

    private Netzwerkstatus(Icon icon, int level, boolean vpnKey) {
        this.icon = icon;
        this.level = level;
        this.vpnKey = vpnKey;
    }

    /**
     * @param lan    a cable network with internet is up (wins over Wi-Fi)
     * @param online any network with internet is up (also cellular, tethering)
     * @param vpn    a VPN is connected
     */
    static Netzwerkstatus of(boolean lan, boolean online, int level, boolean vpn) {
        if (!online) return new Netzwerkstatus(Icon.WIFI_OFF, 0, vpn);
        if (lan) return new Netzwerkstatus(Icon.LAN, 0, vpn);
        return new Netzwerkstatus(Icon.WIFI, Math.max(1, Math.min(4, level)), vpn);
    }
}
