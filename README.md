# SmartVoiceRecorder — Crash-Safe Android Audio Recorder (Kotlin + LAME MP3)

![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Audio](https://img.shields.io/badge/LAME_MP3-Atomic_Recovery-E6B85C?style=for-the-badge)
![Android](https://img.shields.io/badge/WorkManager-ForegroundService-3DDC84?style=for-the-badge&logo=android&logoColor=0B0E14)

> High-reliability Android field voice recorder engineered to survive aggressive OEM background process killers, prevent corrupted recordings on sudden power loss, and automatically mirror audio files via WorkManager.

## Reliability Architecture

```mermaid
flowchart LR
  MIC["AudioRecord PCM Stream"] --> ENC["Native LAME MP3 Encoder<br/>Atomic .mp3.part Writer"]
  SVC["START_STICKY ForegroundService<br/>Live WaveformVisualizer"] --> ENC
  ENC --> REC["Crash Recovery & Finalize (.mp3)"]
  REC --> WM["WorkManager UploadWorker<br/>Reliable Background Sync"]
```

## Key Engineering Features

- **Crash-Safe Atomic Recording:** Streams encoded MP3 frames into `.mp3.part` buffers with safe recovery on unexpected battery/process termination.
- **OEM-Resilient Background Service:** Uses `START_STICKY` foreground service notifications to survive strict background restrictions.
- **Native LAME MP3 Encoding & Live Waveform:** Real-time audio visualization (`WaveformVisualizer`) with compact MP3 storage and unit tests (`SmartVoiceRecorderTest.kt`).

---
**Author:** [Ziad Sadawy](https://s3dawy.vercel.app) · [LinkedIn](https://linkedin.com/in/s3dawy)
