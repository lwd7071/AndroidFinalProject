# Convo product context

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

People using Convo on Android phones and tablets to find contacts and exchange direct or group messages.

## Product Purpose

Convo provides an inbox, contact lookup, direct and group chat, and account profiles. The main task is to find a conversation, read it, and reply without losing the current room or draft.

## Operating Context

The app has English and Vietnamese resources, light and dark themes, and phone and tablet layouts. Inbox and chat use local data and Firebase-backed flows; some group screens also support the `demoInbox` build.

## Capabilities and Constraints

- Android XML Views, View Binding, and Material 3 DayNight are the current UI stack.
- The phone uses bottom navigation; tablet Inbox and Chat use two panes.
- Offline Inbox and contacts retain cached content. Chat drafts and selected conversations survive Activity recreation.
- The existing UI specification and behavior contracts are in `docs/UI_SPEC.md` and `docs/CONTRACTS.md`.

## Brand Commitments

- The app name is Convo.
- UI copy is available in English and Vietnamese.

## Evidence on Hand

- Existing phone and tablet captures are in `screenshots/`, including `phase-2-tv3-chat/` and `tv3-acceptance-2026-12-07/`.

## Product Principles

- Keep conversations easy to scan and reach.
- Preserve the user's context during navigation and rotation.
- Make offline and error states understandable.

## Accessibility & Inclusion

- The UI specification requires Vietnamese text to remain legible at font scale 1.3 and in landscape orientation.
- Both light and dark themes are required.
