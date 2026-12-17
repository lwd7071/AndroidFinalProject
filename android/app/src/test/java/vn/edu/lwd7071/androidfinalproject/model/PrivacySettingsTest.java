package vn.edu.lwd7071.androidfinalproject.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PrivacySettingsTest {
    @Test
    public void defaultsEnableStandardVisibilityAndEveryoneGroupPolicy() {
        PrivacySettings defaults = PrivacySettings.defaults();
        assertTrue(defaults.showOnlineStatus());
        assertTrue(defaults.sendReadReceipts());
        assertTrue(defaults.discoverableByName());
        assertEquals(PrivacySettings.GROUP_EVERYONE, defaults.groupInvitePolicy());
    }

    @Test
    public void unknownGroupPolicyFallsBackToEveryone() {
        PrivacySettings parsed = PrivacySettings.of(false, false, false, "UNKNOWN_VALUE");
        assertFalse(parsed.showOnlineStatus());
        assertFalse(parsed.sendReadReceipts());
        assertFalse(parsed.discoverableByName());
        assertEquals(PrivacySettings.GROUP_EVERYONE, parsed.groupInvitePolicy());

        PrivacySettings contactsOnly = PrivacySettings.of(true, true, true, PrivacySettings.GROUP_CONTACTS_ONLY);
        assertEquals(PrivacySettings.GROUP_CONTACTS_ONLY, contactsOnly.groupInvitePolicy());
    }
}
