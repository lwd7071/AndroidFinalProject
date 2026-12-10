package vn.edu.lwd7071.androidfinalproject.ui.chat;

import vn.edu.lwd7071.androidfinalproject.R;

/** Local Phase 3 specimens for the opt-in demo build. */
enum DemoAttachment {
    PHOTO(R.string.chat_demo_photo, R.string.chat_attachment_photo, R.drawable.demo_chat_photo),
    FILE(R.string.chat_demo_file, R.string.chat_attachment_file, 0),
    MISSING_PHOTO(R.string.chat_demo_missing_photo, R.string.chat_attachment_unavailable, 0);

    final int title;
    final int detail;
    final int image;

    DemoAttachment(int title, int detail, int image) {
        this.title = title;
        this.detail = detail;
        this.image = image;
    }
}
