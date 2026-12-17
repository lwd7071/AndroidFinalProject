package vn.edu.lwd7071.androidfinalproject.model;

/** User-controlled privacy preferences persisted at users/{uid}/settings/privacy. */
public record PrivacySettings(
        boolean showOnlineStatus,
        boolean sendReadReceipts,
        boolean discoverableByName,
        String groupInvitePolicy) {

    public static final String GROUP_EVERYONE = "EVERYONE";
    public static final String GROUP_CONTACTS_ONLY = "CONTACTS_ONLY";

    public static PrivacySettings defaults() {
        return new PrivacySettings(true, true, true, GROUP_EVERYONE);
    }

    public static PrivacySettings of(
            boolean showOnlineStatus,
            boolean sendReadReceipts,
            boolean discoverableByName,
            String groupInvitePolicy) {
        String policy = GROUP_CONTACTS_ONLY.equals(groupInvitePolicy)
                ? GROUP_CONTACTS_ONLY : GROUP_EVERYONE;
        return new PrivacySettings(showOnlineStatus, sendReadReceipts, discoverableByName, policy);
    }
}
