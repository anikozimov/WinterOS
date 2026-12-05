# WinterOS 1.0 – Test checklist (Galaxy A31 / any Android 8+)

**Install and permissions**
- [ ] App opens; icon is the snowflake; first launch shows the "Overlay permission needed" card.
- [ ] Tap Start without permission → system overlay screen opens → grant → return → snow starts by itself.
- [ ] Android 13+: notification permission prompt appears once; deny it → snow still starts and a toast explains.

**Overlay**
- [ ] Snow appears over the launcher and other apps; taps and scrolling go through to them.
- [ ] Rotate to landscape: snow fills the full screen, no gaps.
- [ ] Notification shows Pause and Stop; Pause fades snow out, Resume fades it in; Stop removes snow and notification.
- [ ] Pause/Stop from the notification updates the buttons if the app is open.
- [ ] Start/Stop 10 times quickly: never two notifications, never doubled snow.
- [ ] Turn the screen off and on: snow continues; (optional) check Settings › Battery that usage is low while off.

**Settings (each must visibly change the snow in the preview and in the overlay)**
- [ ] All five modes look different (streaks in Blizzard, dark vignette in Night, sparkles in Magical).
- [ ] Density, Speed, Wind intensity sliders; Wind direction Left/Variable/Right.
- [ ] Motion effects: tilt drifts snow; shake swirls it. Switch off → no reaction.
- [ ] Performance mode: visibly fewer flakes, 30 FPS. Battery saving: fewer again, motion switch disabled.
- [ ] Settings screen: theme System/Light/Dark, language English/O'zbek (both screens update), reset button.
- [ ] Force-close the app and reopen: every setting is restored.

**Robustness**
- [ ] Revoke overlay permission in system settings while snow runs: snow stops cleanly, app shows permission card.
- [ ] Swipe the app from recents while snow runs: snow keeps running; reopening shows "Snow is falling".
- [ ] Android Battery Saver on: notification stays, flake count drops (Automatic optimization on).
