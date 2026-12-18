# Soky Tube v7.20 combined mobile preview

This build continues v7.19 on the same branch, package and release signing identity.
It retains the Android Auto audio-only session, handoff and resume policies. The car
display does not render video; phone controls are separate from Android Auto.

## Phone improvements
- Distinct teal Soky palette, rounded thumbnail cards, adaptive navigation, selected
  tab highlighting and touch ripples.
- You > Appearance: Light, Dark, AMOLED black or Follow system, retained locally.
  Applies to the native mobile browse/feed, You, Discover, search, channel selector,
  settings list, watch details, comments and system bars. Legacy TV-derived
  dialogs retain their existing styling.
- Feed watched-progress only when the provider supplies percentWatched.
- Recent submitted device-local queries with a clear-history action; suggestions
  blend local matches and the existing provider's autocomplete.
- Double-tap seeks accumulate from the pending target and indicate the actual total,
  including when clamped at the beginning/end. Hold during playback for a temporary
  2x rate, then release to restore. Pinch for actual video zoom (100–200%);
  swipe up for landscape fullscreen, swipe down for existing system PiP.
- Settings: custom playback speed (0.25–3x), screen zoom, touch lock with explicit
  Unlock action, and sleep timer (10–90 min). The timer is process-local and
  pauses the existing media session; explicit service stop cancels it. It does
  not survive process death/reboot.
- Preserve SponsorBlock markers, scrub previews, quality/audio/caption menus,
  existing ad-skipping behavior and the existing single media session.

## Physical-device validation checklist
1. Install over v7.19; verify app data, account and settings remain intact.
2. Open a regular video: double-tap repeatedly near its end and start; hold and
   release while playing at 1.25x; cancel interrupted gestures.
3. Pinch in/out, rotate phone, swipe upward, swipe downward into PiP, expand PiP.
   Verify visible video continues rather than just audio.
4. Lock/unlock controls; verify taps and drag gestures are ignored while locked,
   system back remains accessible, and PiP does not show an unlock overlay.
5. Set a sleep timer and exercise foreground, screen locked, background audio,
   PiP and Android Auto audio; confirm playback pauses without opening a screen.
6. Change each appearance and reopen app, search, feed, You, channel picker and
   watch details; check readability, insets, focus and scrolling on phone/tablet.
7. Submit searches, exercise autosuggestions and clear recent history.
8. Test Android Auto audio handoff, play/pause, resume and seek after phone
   connection changes without displaying video on car screen.
9. Check ad skipping, captions, audio quality, subscriptions, comments and
   account selection for regressions.

This preview does not claim exact visual parity, physical-device verification,
or feature completeness. Full Shorts redesign, per-tab customization/scroll
restoration, in-feed preview playback, transcript/replay heatmaps, ambient mode,
casting and additional account/library features remain candidates for later
implementation after the combined preview is tested.
