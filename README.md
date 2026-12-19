# S5 Editor (Native Android)

A native Android mobile video editor built with **Kotlin**, **Jetpack Compose**, and **Material 3**, following a tactile dark grey gradient aesthetic (`#2A2A2E` to `#1A1A1E`) with glossy red accents and puffy 3D icons on flat surfaces.

## Key Features

- **Home & Project Management**: Create, sort, rename, duplicate, multi-select, and delete projects with offline local JSON persistence.
- **2-Mode Editing Workspace**:
  - **Normal Edit Mode (6 Bars)**: Top Bar (drawer, project & aspect ratio selectors, `1080p Export`), Canvas Bar, Red Beaded Splitter Bar, Control Bar (toggleable layout adjust `↑↓`, Undo/Redo up to 50 steps, Delete, Play/Pause, Split, Filter, Keyframe), Multi-Layer Timeline Bar, and Bottom Toolbar (`Media`, `Audio`, `REC`, `Text`, `Crop`, `Opacity`).
  - **Option Panel Mode (3 Bars)**: Locks the splitter at ~60/40 height, showing `[X] Tool Name [✓]` with live canvas previews.
- **Strict Object Selection & Gestures**:
  - One finger = Position X/Y only (never zoom/rotation).
  - Two fingers = Zoom + Rotation around center only (never position).
  - Three+ fingers = Ignored.
  - Clean selection outline with visible gap and 4 circular controls (Close, Edit, Flip, Resize).
- **Toggleable Layout Adjust (Splitter) Mode**: Tap `↑↓` to reveal the draggable white pill handle (`↕`) and green confirm checkmark (`✓`), scaling the canvas smoothly while keeping timeline tracks at a fixed height.
- **Unified Automatic Keyframe System**: One object = one TransformState = one Keyframe Track = one full-state snapshot per microsecond timestamp, with automatic recording on gesture edits and shortest-angle interpolation.
- **Cubic Bezier Curve Graph Editor**: Independent draggable handles, 360° direction indicators, presets (`Linear`, `Ease In`, `Ease Out`, `Ease In Out`, `Custom Curve`), and safeguarded Newton-Raphson + binary search `X(u) = t` solver driving actual keyframe playback.
- **Point-Based Speed Graph Editor**: Starts flat at `1.0x`, supports arbitrary intermediate points, smooth Monotone Cubic Hermite interpolation, presets, and cumulative integration `P(t) = ∫₀ᵗ v(x)dx / ∫₀¹ v(x)dx`.
- **Audio FX Chain, 10-Band EQ & Eraser Mask**: Expandable Noise Gate, Low-pass, High-pass, Reverb, Echo, and Hall processors; 10-band equalizer (`31Hz–16kHz`); interactive erase/restore/invert brush mask tool.
- **Export Flow & Settings**: Resolution (`720p`, `1080p`, `4K`), FPS (`30`, `50`, `60`), bitrate slider, video/audio/frame export options with export history, and Light/Dark/System theme preferences.

## Limitations & Notes

- Final video/audio encoding uses a simulated render progress workflow and logs export history metadata locally; full hardware `MediaCodec` + `MediaMuxer` muxing can be wired into `runExport` in `EditorViewModel.kt`.
- Audio voiceover recording checks and requests runtime `RECORD_AUDIO` permission before adding a voiceover track layer; raw `AudioRecord` PCM capture and real-time DSP rendering for EQ/FX are prepared as data models and UI controls ready for `AudioTrack` integration.
- The Eraser tool records stroke mask layers visually; full offscreen `Bitmap` alpha compositing on exported video frames is left for the export renderer.
