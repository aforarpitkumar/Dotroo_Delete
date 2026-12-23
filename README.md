# Dotroo Delete

Swipe-to-clean for your photos and videos on Android. Swipe left to stage a delete, right to keep, up for maybe.
Nothing is deleted until you confirm in the Review tray, and deletes go to the system Trash first.
Everything runs on-device; there is no account and no network use.

Built from the PRD "Dotroo Delete — Android App PRD" (Claude Docs). Original idea notes: `Dotroo Delete.txt`.

## Build and run

Requirements: JDK 17, Android SDK with platform 37 (compileSdk 37, minSdk 30, targetSdk 36).

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:installDebug          # build and install on the connected device/emulator
./gradlew :app:testDebugUnitTest     # 13 unit tests (queues, similarity grouping, formatting)
./gradlew :app:assembleRelease       # R8-shrunk, unsigned release APK (about 4.4 MB)
```

`local.properties` holds `sdk.dir`; it is git-ignored.

## What is in v1

- Swipe deck with drag physics, direction stamps, edge glow, fling and button paths, unlimited undo, haptics
  (semantic constants plus vibration primitives where supported), Reduce Motion, TalkBack custom actions.
- Queues: by month, Screenshots, Big videos, WhatsApp, other chat apps, Downloads, Similar shots, On this day,
  Quick 25, per folder, Everything. Decisions persist (Room), Maybe items return at the end of the queue.
- Storage dashboard: used/free, photos vs videos, "potentially recoverable", a friendly health score.
- Review tray, then one `MediaStore.createTrashRequest` per 500 items. Optional "delete forever", optional
  `MANAGE_MEDIA` to skip the system prompt. Trash ledger with restore and "free the space now".
- Activity tab: weekly goal ring, 8-week bars, milestones, recent sessions.
- Daily WorkManager check posting at most one weekly suggestion, one low-storage warning per 14 days and a trash reminder.
- Settings, light/dark themes, optional FLAG_SECURE ("hide previews in recent apps").

## Easy and Advanced modes

Chosen on the last setup page, switchable any time in Settings > Experience (`Settings.advancedMode`, DataStore).
- Easy: Home is free space, one "Start cleaning" button, up to three quick cleanups, and (only when relevant) the
  staged and recently-deleted shortcuts. Nav bar is Home, centre button, Settings. Deck has delete and keep only
  (swipe-up and the Maybe button are off). Settings shows mode, haptics, theme, one reminders switch and privacy basics.
- Advanced: the full app, as before.
- Installs that predate modes keep Advanced, so nobody loses features after updating.

## Design system (ui/theme/Theme.kt, ui/components/Common.kt, NavBar.kt)

Soft light UI: pale canvas, white 28-32dp cards with wide diffuse shadows (`softCard`), black pill primary buttons,
purple `brand` for rings and the selected tab, gradient squircle icon tiles (`GradientTile`), pill chips, and a
floating pill nav bar with a black centre button that starts the recommended cleanup. Dark mode mirrors it with
hairline borders instead of shadows. Colours live only in `DotrooColors`; screens never hard-code them.

## Swipe engine (ui/components/SwipeStack.kt)

- One pointer handler on the stack container (never restarts), so a finger landing as a card leaves is not lost.
- The drag writes the card offset synchronously; spring-back, grab-mid-spring, flings and undo all share that one value.
- Cards are keyed by queue index. A committed card keeps its composable and just switches role (TOP to LEAVING), so
  there is no image reload or video restart. Deck position is Compose snapshot state, so the next card is promoted in
  the same frame.
- Cost is tiered: the top card is full, the next is image-only, the one behind is a flat placeholder. One shared
  ExoPlayer starts only after a video card rests for 400 ms, and pauses when the app is backgrounded.

## Layout

```
app/src/main/java/com/dotroo/delete/
  data/      MediaStore reads, Room (decisions, sessions, trash ledger, hashes), DataStore settings, LibraryStore
  domain/    DeletionFlow (every trash/delete/restore, survives the app being killed), queue building, home stats, health score, on-device similar-photo hashing (dHash + sharpness)
  ui/        Compose screens, MainViewModel (library, review/trash ops), DeckViewModel (one session)
  ui/components/SwipeStack.kt   gesture + card physics
  util/      Haptics, formatting
  work/      notification channels and the daily worker
```

## Differences from the PRD

- Single Gradle module, hand-wired dependencies (no Hilt), and no `media_item` Room table: the library is read
  from MediaStore on launch and kept in memory. Faster to build; revisit if libraries over ~100K items feel slow.
- Not built yet: billing and paywall (Pro tier), Picker Mode for users who decline broad access (Android 14 partial
  access works through the system), sound effects, monthly recap share card, blurry/dark queue, widget.
- Play Console: broad `READ_MEDIA_*` access needs the permission declaration described in the PRD (section 3.4).

## Known to verify on more devices

- OEM gallery trash behaviour (Samsung, Xiaomi) and whether trashed items stay visible to the app.
  On a Pixel-style emulator (API 37) trash, restore and permanent delete all work and the ledger stays in sync.
- Whether deleting a backed-up photo also removes the cloud copy depends on the user's backup app.
