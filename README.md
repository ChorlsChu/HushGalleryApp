# Hush

Keep it yours.

A vault for the photos you should never have taken: the photo of a written-down password list, a passport page, an ID card, a bank statement, a PIN on a sticky note.

## Why this exists

Most people do not keep sensitive information in a password manager. They photograph it. That photo then sits in the same grid as everything else, one scroll away from the funny picture of the cat.

The dangerous moment is not the gallery, it is the picker. You open a chat app, tap attach, and it shows you your recent photos — including the one of your passport — and you are one slip of the thumb away from sending it. And once sent, it cannot be taken back.

Hush's answer is simple: put those photos in a folder the rest of the phone does not index. They stay on the device, in their normal location on disk, and they disappear from gallery apps and from the photo pickers inside other apps.

## What it does

- **Hide a folder.** Pick any folder and Hush marks it as hidden. Its albums vanish from gallery apps and from anything that reads the system media index. Unhide it and they come back.
- **Browse what is hidden.** A Hidden tab shows the folders Hush has hidden, so you can get to those photos without unhiding anything.
- **Browse what is still visible.** A Gallery tab shows albums that other apps can still see, using the same folder-based albums the system does, so you can check what a picker would show you.
- **Long-press to select, then move.** Long-press any photo or video to start multi-selection, pick more, then use *Move to…* to move them into another album — a hidden one, so a single risky shot gets out of the visible grid in one step.
- **Sort and size the grid.** Name, date modified or date created, ascending or descending; album cards resize with a two-finger pinch.

## How the hiding actually works

Android does not have a per-file "secret" flag. What it has is a convention: a folder containing a file named `.nomedia` is skipped by the media scanner, so nothing inside it is written to `MediaStore` — the index that every gallery app, and the system photo picker, reads from.

Hush writes two markers into a folder it hides:

| File | Written by | Meaning |
| --- | --- | --- |
| `.nomedia` | Hush, and other apps | "Do not index this folder" |
| `.HiddenMedia` | Hush only | "Hush hid this folder" |

Both are needed. `.nomedia` alone is a common convention that plenty of apps and people use, so seeing it does not tell us the folder is ours. `.HiddenMedia` is the marker only this app writes, which is how the Hidden tab knows which folders to show. A folder with `.nomedia` but no `.HiddenMedia` is treated as hidden by someone else and is left alone; a folder with `.HiddenMedia` but no `.nomedia` is a hide that got interrupted, and Hush offers to repair it.

Because `MediaStore` caches what it indexed, removing a marker is not enough to make images appear again and adding one is not enough to make them disappear. After every hide, unhide and move, Hush asks the system media scanner to re-scan the affected files, so other apps see the change instead of holding on to a stale thumbnail. This is also why the app re-scans when a visible album is opened: that is the only reliable way to reflect what another app did outside Hush.

On an SD card, a plain file write is often denied even with *All files access* granted. When that happens Hush asks for a Storage Access Framework folder grant and writes the markers through it, because a persisted grant is the one thing Android honours on every volume. Writes and deletes are retried through the grant every time — the app never assumes last time's permission still applies.

## What this is not

This is worth being blunt about, because a privacy tool that oversells itself is worse than none.

- **It is not encryption, and it is not a lock.** The files are ordinary files in their ordinary locations. Anyone who opens a file manager, plugs the phone into a computer over MTP, or reads the card with a card reader sees them in the clear. Hush hides photos from *media apps*; it does not protect them from someone holding the phone.
- **It is not a secret vault UI.** Hush has no PIN, no pattern lock, no fake gallery screen. Anyone who opens Hush sees the Hidden tab.
- **The system file picker ignores `.nomedia`.** Gallery apps and the photo picker stop showing the files, but the Files app browsing by folder still lists them, and so does any app that shows you folders rather than photos. Hiding works against photo pickers, not against folder browsing.
- **Apps with *All files access* can still walk the disk.** A handful of file managers, backup tools and desktop-sync apps have that permission. `.nomedia` hides from the index; it does not hide from the filesystem.
- **A photo that was already sent is already sent.** Nothing here recalls it.
- **Old thumbnails can linger.** Hush triggers a re-scan after every change, but a media app that cached a thumbnail before may keep showing it until its own cache expires.

If what you need is protection from someone who has your unlocked phone, this is the wrong tool — use Android's encrypted private space or a real encrypted container. If what you need is "my passport photo must not appear in the WhatsApp attach sheet", this is exactly the right tool.

## Privacy

The app is offline by design. `INTERNET` and `ACCESS_NETWORK_STATE` are declared and then removed again with `tools:node="remove"`, so a library that pulls them in cannot quietly open a socket; without the permission the app cannot reach the network at all. There is no account, no analytics, no crash reporting, no sync. `allowBackup` is off, so the photos are not copied to Google's servers by the automatic backup either.

Banner ads exist as a disabled placeholder (`AdConfig.ENABLED = false`); nothing is drawn and no space is reserved. Turning them on requires adding the internet permission back deliberately, which is documented in `ui/ads/BannerAd.kt`.

## Building

Requirements: JDK 17+ and the Android SDK (compile SDK 36). Open the project in Android Studio, or from a terminal:

```sh
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. `minSdk` is 26. The release build is signed with the debug key on purpose so it installs as an update over a debug build; swap in a real keystore before publishing anywhere.

Only source is kept in this repository. Build output, APKs, signing keys and `.freebuff/` workspace state are excluded via `.gitignore` — never commit a keystore or an API key.

## Layout

```
app/src/main/java/com/nomedia/gallery/
  NomediaApp.kt          navigation, route saving, dialog wiring
  GalleryViewModel.kt    all screen state, scanning, hide/unhide, moves
  data/
    NomediaScanner.kt    marker discovery, album building, hide/unhide
    GalleryScanner.kt    MediaStore-backed scan of what is still visible
    TreeAccess.kt        SAF folder grants for volumes plain writes cannot touch
    MediaMover.kt        same-volume rename, cross-volume copy-verify-delete
    MediaRescan.kt       media scanner notifications
  ui/                    Compose screens, cards, viewer, picker, dialogs
```

## Status

Working and usable, but not yet exercised on a physical device from this repository's build process: hiding and unhiding (internal and SD card), the long-press multi-select move, and whether other gallery apps pick up the change after the re-scan all need a real-device pass.
