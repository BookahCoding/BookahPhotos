# Smoothness review: 25 December 2026 (1.0.7)

Chris asked for a deep review and an app that feels smoother and more responsive. Steady scrolling was already fine on his phone (0.0% slow frames), so the work went to the viewer, the first seconds after the start, heart taps, the fast scroller and memory.

## Implemented

- **Viewer:** dragging a photo down moves layers instead of rebuilding the screen; the black behind it fades as you pull; double-tap zoom glides; a phone photo no longer goes black while its sharp version loads; the film strip uses the grid's own small pictures; swiping down after swiping sideways closes at the photo on screen, not the first one.
- **Start and hearts:** Collections, the index counts and the cached lists are worked out off the screen thread; the search model (about 158 MB file) is read when Search opens, not at every start; a library of only the phone's photos no longer flashes by before the real one.
- **Grid:** the reader's place is kept when a new photo arrives; the fast scroller follows the newest finger position only; pictures already on the phone appear without a fade; the phone-photo cache is limited by size (96 MB).
- **New photos:** pictures taken while the app was in the background are noticed when it comes back.
- **Memory player:** the next picture is fetched early and shares the viewer's cache; no black screen between pictures.

## Verified

| Check | Before | After |
|---|---|---|
| Screen rebuilds for 40 finger moves in the viewer | 40 | 0 |
| Placeholder decoding, on the PC, same pixels | 51 us | 35 to 38 us |
| Photo taken while the app was away (whole-app test) | missed | shown |
| Reader's place after a new photo | lost | kept |
| Swipe down after a sideways swipe | wrong photo | right photo |

All 157 unit tests and the emulator suites pass: viewer 32, library 35, collections 66, search 13, map 6, app 7 (this suite runs on the emulator with `-PallAbis=1`; `WholeAppTest` starts the real app with generated photos and refuses to run where somebody is signed in). The minified build starts and shows the sign-in page and the map.

## Not verified

- Anything on Chris's phone, including how it feels. No before and after was measured for start-up time or for Collections.
- The real index, the real search model loading when Search opens, real Nextcloud pictures.
- The two fast-scroller tests could not run on the old code (it had no test tags), so they show that the new one works, not that the old one failed.
- Still on the screen thread: working out memories and duplicates after a library change, the source filter's subset, and a small index read when a favourite, album or delete is sent.

## Ideas, not built (Chris chooses)

1. Say so when a favourite cannot be saved (a refused one is dropped silently today).
2. Pause video when leaving the app and offer a retry after a network failure.
3. Sharper pictures in the viewer (1024 px previews on a 1220 px wide screen); costs more download.
4. Filters in Search: person, date, place, photo or video.
5. Pinch that follows the fingers between grid sizes.
6. Side-by-side comparison for possible duplicates.
