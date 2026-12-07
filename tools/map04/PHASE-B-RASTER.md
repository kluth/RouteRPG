# MAP-04 Phase B: prove pending offline raster rendering

**Design only.** The instrumented pack reload in `31e0c290f61aedf8c56456abd9f585886d02f742` is separate. This document adds no test execution, product change, rendering proof or release claim.

## Preconditions: stop rather than test without isolation

- Use the exact paired debug app and instrumentation APKs in a disposable, isolated Android emulator. Require guest outbound isolation throughout (including IPv6, DNS, HTTP(S), network proxies, and emulator host aliases); validate isolation with the runner's positive loopback control and no-egress checks. A disconnected MapLibre flag is not an egress barrier. No real device, existing app data, production install, public tiles, or credentials.
- Start the exact loopback fixture and restrict reverse to its owned listener. Run native Phase A under the same known installation: A genuinely complete, B native request observed then cancellation invoked before releasing the held response, no subsequent app progress/completion, route and metadata SHA-256 unchanged. Capture fixture counters including no `4/1/12` hit before stop; if missing or nonzero, abort as inconclusive. Record A's native region ID and distinct Phase A process. Only after stopping the host fixture and removing its reverse mapping, force-stop the debug target without clearing data, verify isolation is still effective, and begin Phase B in a new process.
- Keep the existing Phase B `NavController.loadPack` positive (fresh PID, same native A complete, truly stored route/metadata hashes). For the raster increment, use only exact cached fixture URI `http://127.0.0.1:18404/style.json`, with default-deny application network and `MapLibre.setConnected(false)` throughout. Verify the fixture is unreachable after teardown; never turn the network on to make the read succeed. A loading error, timeout, wrong geometry, missing layer, or inconclusive evidence is a failed/incomplete test, not a pass.

## Fixture and pixel contract

In the eventual implementation, prepend a bottom `background` layer to the loopback style, color `#26313D` (38,49,61), beneath the original `fixture` raster layer, still with zero fade and a single z4 source. Use that exact style in **both** Phase A and Phase B; do not programmatically introduce it in Phase B or reuse Phase A from the older style. The native A/B fixture remains (z4/x4/y6, z4/x11/y6). C is a separate unrequested control (z4/x1/y12), outside their regions; require clean original cache and the counter evidence above. For A/C, center the camera at zoom 4 with bearing and tilt 0, and project the fractional 1/4,3/4 source-pixel points (64/192 in a 256×256 tile):

| Probe | Latitude | Longitude | Expected RGB |
| --- | ---: | ---: | --- |
| A Center | 31.952162238 | -78.750000000 | camera only |
| A NW | 36.597889133 | -84.375000000 | 210/40/35 |
| A NE | 36.597889133 | -73.125000000 | 70/170/45 |
| A SW | 27.059125784 | -84.375000000 | 42/75/186 |
| A SE | 27.059125784 | -73.125000000 | 235/181/35 |
| C Center | -70.612614238 | -146.250000000 | camera only |
| C NW | -68.656554985 | -151.875000000 | 38/49/61 |
| C NE | -68.656554985 | -140.625000000 | 38/49/61 |
| C SW | -72.395705707 | -151.875000000 | 38/49/61 |
| C SE | -72.395705707 | -140.625000000 | 38/49/61 |

For each probe, round the projected bitmap pixel once, require four distinct 5×5 patches wholly in the interior, and require at least 20/25 pixels per patch to be opaque (alpha ≥250) with each expected RGB channel within 16. A succeeds only if all four colors match in the **same** capture. C succeeds only if all four patches affirmatively match the specified background, not if the surface is merely empty/black or shows no A colors. C may be rendered in a separate fresh activity before A; each target gets an independent instance/initial camera. No app-provided synthetic A bitmap, fake pixel source, arbitrary screenshots, or HTTP counters substituted for surface pixels.

## Capture actual surface, not readiness flags

1. The debug-only fixture activity uses an explicit initial camera via `MapLibreMapOptions.camera(...).textureMode(false)` and the target's actual `MapView`, with unchanged fixture URL. Use an explicit same-package in-process instrumented launch and verify resumed/non-destroyed, style-load success, expected source and layer, window layout and camera. Do not initialize a second renderer/source or use an offscreen snapshotter as a substitute.
2. On the UI thread, track a monotonic generation per camera/size/lifecycle change and a render callback counter. Arm only after style, target camera and dimensions are confirmed; require a new `MapView.addOnDidFinishRenderingFrameListener` callback with that generation. Recheck camera/generation/shape before starting capture and after the callback. A `fully=false` callback is not reason by itself to fail: uncached neighbors can be absent, and the pixel conditions prove the particular tile.
3. At API ≥26 (project min SDK), allocate ARGB_8888 bitmap sized to the actual fixture renderer; require default render view to be a `SurfaceView` with expected size and fit geometry. The projection is already map-local in physical screen pixels; no additional density multiplication. Use `PixelCopy.request(surfaceView, bitmap, completion, mainHandler)`. Keep one request in flight, reject stale callbacks after generation changes, remove listeners and discard bitmaps on close. A bounded retry for source-not-ready or an initial unmatched frame uses `MapLibreMap.triggerRepaint()` and waits for a new frame rather than blocking UI. Treat terminal copy failures and timeout as failed; record camera, source, copy status, sample summaries and render counter.
4. **Frame-token limit:** PixelCopy samples the most recently queued surface buffer, not the exact frame carrying a Java callback token. Keep the camera and style fixed after generation arm, use independent activity instances for A/C, and require projected content rather than treating token, callback, MapLibre cache status, or bitmap dimensions as proof. Do not call `MapLibreMap.snapshot()` from idle listener; the pinned source warns about recursive execution.

## What results mean

A four-color pass proves cached synthetic A drawn by the actual SDK surface off-egress; known-background C is the uncached negative. B is **diagnostic only** at the raster layer: the deliberately late response may still enter ambient cache or a native region, so neither seeing nor missing purple proves app ownership/cancellation. The Phase A no-B-progress/completion assertion remains decisive; seeing B must never be treated as B pack READY. The route and MapLibre IDs coexist and are tied by fixture evidence and geometry, not a production foreign key. This verifies neither the production downloader (different zooms, style and enrichment) nor real device/vehicle behavior nor a signed product artifact.

Pinned APIs: [MapView](https://github.com/maplibre/maplibre-native/blob/android-v11.8.0/platform/android/MapLibreAndroid/src/main/java/org/maplibre/android/maps/MapView.java), [MapLibreMapOptions](https://github.com/maplibre/maplibre-native/blob/android-v11.8.0/platform/android/MapLibreAndroid/src/main/java/org/maplibre/android/maps/MapLibreMapOptions.java), [MapLibreMap](https://github.com/maplibre/maplibre-native/blob/android-v11.8.0/platform/android/MapLibreAndroid/src/main/java/org/maplibre/android/maps/MapLibreMap.java), [Projection](https://github.com/maplibre/maplibre-native/blob/android-v11.8.0/platform/android/MapLibreAndroid/src/main/java/org/maplibre/android/maps/Projection.java), [NativeMapView](https://github.com/maplibre/maplibre-native/blob/android-v11.8.0/platform/android/MapLibreAndroid/src/main/java/org/maplibre/android/maps/NativeMapView.java), [Android PixelCopy](https://developer.android.com/reference/android/view/PixelCopy).
