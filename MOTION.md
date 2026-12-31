# SOT precision motion

Motion clarifies a real measurement, hierarchy, navigation or interaction. Never animate a fabricated measurement on the way to a new sensor reading. Animate glyph presentation or geometry, keep actual semantic text immediately correct. Use stable tabular numeric layout; roll only changed digits for real updates, with fixed unit, interrupted-motion handling and no invented intermediate numbers exposed to TalkBack. For unknown reading/large jumps, use a short reveal or immediate change instead of rolling through values.

## Native vocabulary
Existing implementation: MotionPolicy.kt, SpringMotion.kt, ElasticSeekBar.kt, GlassNavigation.kt, ChargingFramePolicy.kt, ChargingFrameCadence.kt, ChargingVisual.kt.
- Small state feedback 100–180 ms; metric reveal 180–240 ms; ordinary transitions 220–340 ms. Prefer decelerating curves; avoid springs for repeated telemetry. Current shared ease (0.2, 0.8, 0.2, 1) is the default; carefully justify alternatives.
- Elastic deformation belongs to user gestures: follow touch position/velocity, keep native accessible SeekBar target, settle 250–380 ms, cancel when detached/focus lost or gesture interrupted. Use no exaggerated overshoot for values.
- Charge completion and source changes are tied to actual Android observations. Six intentional charging styles are retained. Decorative energy in an opt-in showcase is independent of electrical rate. Reduce or stop under low power, thermal stress, reduced motion, paused/hidden activity. No continuous animation when unplugged/idle or in a launcher.
- Frame pacing follows actual device mode and a bounded budget. Display mode requests are not guarantees. CPU render diagnostics are not presented-frame measurements. Shader effects require supported hardware, a clear Canvas fallback and lifecycle cleanup.
- Prefer a precise state transition over gratuitous bounce. Honor system Back/gesture behavior; future predictive-back integration must be tested on eligible Android versions. Do not introduce JS, WebView, Lottie or shader dependency solely to duplicate effects already achievable with native APIs.

Validate 60 Hz and highest available refresh rate on both target devices with frame timing, jank, thermal, idle and active energy measurements and reduced-motion/battery-saver cases. Do not claim 120/144 Hz sustained rendering without measured evidence.
