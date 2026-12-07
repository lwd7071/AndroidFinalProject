# Convo app design system

The Android app uses Material Views and the system sans-serif font. The same component hierarchy and dp/sp tokens apply to both themes.

- Use 12–16 dp gutters and a 4 dp spacing rhythm. Keep actionable controls at least 48 dp tall. Variable text wraps or truncates according to the content, and font scaling stays enabled.
- The phone shell constrains the toolbar above the flexible navigation host. The floating tab bar is anchored separately above the system inset. Inbox and Profile reserve space at the end of their scrollable content so the last item can clear the bar. Tablet navigation has its own row to keep the chat pane's composer clear.
- The top toolbar has a 48 dp minimum height and a 22 sp title. Navigation is 86% of the safe width on phones, 58 dp tall with 20 dp icons and 11 sp labels. The selected tab uses an accent tint and the surface is mostly opaque.
- Inbox keeps search and filters above the flexible list. Search has a 44 dp visible surface within a 48 dp target, and filter pills have a 32 dp surface within a 48 dp target. Rows are at least 60 dp tall with 42 dp avatars, 16 sp titles and a flexible single-line preview. Times and badges align at the end of each row. Compose is an icon action with a 48 dp target.
- Profile uses a 72 dp centered avatar and a 22 sp name. Settings actions share grouped surfaces with 18 dp corners, 52 dp minimum rows and 28 dp icon containers. Sign-out remains a distinct action.
- Use neutral light and dark canvases, layered surfaces and blue selection. Normal text and action labels need 4.5:1 contrast against their actual surface. Use the darker accessible blue text token for light-theme selection and dark ink on the blue compose button.
