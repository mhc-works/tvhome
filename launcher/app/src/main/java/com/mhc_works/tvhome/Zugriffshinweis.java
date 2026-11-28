package com.mhc_works.tvhome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Zugriffshinweis: a note on Home that an access a switched-on function needs is missing, and where a press leads.
 * This is the start check's pure decision; MainActivity reads the inputs through {@link Grants} on start and on
 * return to Home (never in the background) and only renders the result.
 */
final class Zugriffshinweis {
    /**
     * The accesses checked, in the order Home asks for them. A new access is one more value.
     * BANNER is the viewer's consent to the key service reading the Live TV banner ({@link KeyConsent}).
     */
    enum Access { HOME_CHOICE, KEY_SERVICES, NOTIFICATIONS, USAGE, CHANNELS, BANNER }

    /**
     * Where a press on the hint leads: the TV's settings page for the access, the launcher's Permissions page, the
     * consent before the accessibility page ({@link KeyConsent}), the platform's permission dialog, or nowhere, since
     * this TV has no page for it.
     */
    enum Target { PAGE, PERMISSIONS, CONSENT, DIALOG, UNAVAILABLE }

    final Access access;
    final Target target;

    private Zugriffshinweis(Access access, Target target) {
        this.access = access;
        this.target = target;
    }

    /**
     * @param needed    the accesses that a switched-on function needs
     * @param granted   the accesses the TV has given
     * @param pages     the accesses the TV has a settings page for
     * @param dismissed the accesses whose hint the viewer chose not to see again
     * @param bannerReader whether {@link InputKeyService}, the one service that reads the banner, is on
     * @return the hints Home shows, in {@link Access} order
     */
    static List<Zugriffshinweis> decide(Set<Access> needed, Set<Access> granted, Set<Access> pages,
                                        Set<Access> dismissed, boolean bannerReader) {
        List<Zugriffshinweis> out = new ArrayList<>();
        for (Access a : Access.values()) {
            // Without a Home-choice page the key services take the Home button: granted, nothing is missing.
            if (a == Access.HOME_CHOICE && !pages.contains(a) && granted.contains(Access.KEY_SERVICES)) continue;
            // With the reading service off, the key services' own consent names the banner: one dialog, not two.
            if (a == Access.BANNER && !bannerReader) continue;
            if (needed.contains(a) && !granted.contains(a) && !dismissed.contains(a)) {
                out.add(new Zugriffshinweis(a, target(a, pages.contains(a))));
            }
        }
        return out;
    }

    /**
     * The accesses the switched-on functions need. The Home choice, the key services and the notifications (the
     * header bell, which has no switch) are always needed; usage access only for Recent apps; the channel list for
     * the rows that read the TV provider and for the TV tab; the banner consent while the profile reads the banner.
     *
     * @param rowsShown the {@link HomeRows} ids switched on
     * @param tvTab     whether Home has a TV tab (the TV has a TV input service)
     * @param banner    whether the profile has live_tv_banner on
     */
    static Set<Access> needed(Collection<String> rowsShown, boolean tvTab, boolean banner) {
        Set<Access> out = EnumSet.of(Access.HOME_CHOICE, Access.KEY_SERVICES, Access.NOTIFICATIONS);
        if (banner) out.add(Access.BANNER);
        if (rowsShown.contains(HomeRows.RECENT_APPS)) out.add(Access.USAGE);
        if (tvTab || rowsShown.contains(HomeRows.CONTINUE_WATCHING) || rowsShown.contains(HomeRows.RECOMMENDATIONS)
                || rowsShown.contains(HomeRows.RECENT_TV)) {
            out.add(Access.CHANNELS);
        }
        return out;
    }

    /** The dismissals to keep: one ends once its access is granted, so the hint comes back if it is lost. */
    static Set<Access> stillDismissed(Set<Access> dismissed, Set<Access> granted) {
        Set<Access> out = EnumSet.noneOf(Access.class);
        out.addAll(dismissed);
        out.removeAll(granted);
        return out;
    }

    /**
     * The key services' and the banner's hints go through the consent: no way leads straight to the accessibility
     * page. The Home choice without a page goes to Permissions, whose key services row also goes through the consent.
     */
    private static Target target(Access a, boolean page) {
        if (a == Access.BANNER) return Target.CONSENT;
        if (a == Access.CHANNELS) return Target.DIALOG;
        if (a == Access.HOME_CHOICE && !page) return Target.PERMISSIONS;
        if (!page) return Target.UNAVAILABLE;
        return a == Access.KEY_SERVICES ? Target.CONSENT : Target.PAGE;
    }
}
