# Mobile v7.19 — Android Auto audio and handoff

This is an incremental mobile-only change from the permanently signed v7.18
baseline. Application ID remains `com.sokytube.mobile`; versionCode is 2478.
No Android Auto video surface, rear-passenger video, TV or Tizen changes are
introduced. The shared video model/state controller accepts a one-shot mobile
handoff marker; ordinary video selections leave it unset.

## Behaviour
- A connected browser alone never starts audio. Explicit Play or the exact
  current media ID starts/resumes the saved non-incognito item.
- Pause during stream resolution cancels the request and invalidates already
  queued results; repeated Play doesn't spawn another lookup. Empty or failed
  resolution permits a fresh attempt.
- Restore saved position after ExoPlayer prepares, not before. Live audio uses
  its default live position. Only a usable timeline may checkpoint position.
- The headless audio player respects system audio focus, and route-loss/noisy
  events pause the current media rather than starting it on the phone speaker.
- Both standard transport seek and custom rewind/forward actions use 10 seconds.
  Previous/Next remain on the phone playlist; headless single-item audio shows
  only supported transport controls. Stop releases the headless decoder and
  leaves a resumable checkpoint.
- Notification updates follow session playback/metadata callbacks. Tapping the
  phone notification while headless audio owns playback hands the current item,
  checkpoint and play/pause intent back to the phone. There is one active audio
  decoder/session owner; no background Activity launch occurs on car Play.
- Release uses the pinned repository signing certificate and existing signing
  validation; no private credential is present in this branch.

## Physical acceptance checklist
1. Start a video on the phone; verify Android Auto lists Now Playing. Pause and
   lock the phone for an extended period; reconnect and tap Play. Verify no
   unlock, no UI launch and near-last checkpoint (8-second periodic allowance).
2. During cold buffering tap Pause immediately, wait until the network resolves,
   verify silence, then Play. Repeat Play and Stop/Play under weak network.
3. Verify car seek ±10 seconds at beginning/end and on non-seekable live media.
   Test steering-wheel Play/Pause/Previous/Next with the phone playlist attached.
4. With audio playing, disconnect Bluetooth/USB or headphones. If Android
   emits AUDIO_BECOMING_NOISY, expect Pause; reconnect alone must not autoplay.
   Verify navigation prompt/call focus, stream recovery and handset handoff.
5. Tap the playback notification from service-owned audio while playing and
   paused. Verify the same item/position and pause intent; no concurrent audio.
   Network buffering during a decoder handoff is possible.
6. Regress phone-only playback, full-screen rotation, PiP expand/dismiss,
   screen-off audio, SponsorBlock, News manual refresh, language/quality and
   settings/account persistence. Verify Android package and certificate.

The JVM tests exercise command generations, seek and checkpoint rules. Host,
OEM, route, audio-focus timing, and physical screen behaviour require device/car
testing. No universal zero-gap or performance measurement is claimed.
