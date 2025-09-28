# Plan: Continuous STT App with HF Whisper, VAD, and Chunking

## Overview
This plan outlines the implementation of a continuous speech-to-text (STT) app using Hugging Face (HF) Whisper API for online transcription, WebRTC VAD for voice activation, and audio chunking for efficient uploading. Vosk serves as offline fallback. The app runs in a foreground service for always-on mic input, with UI for control and viewing results. Structure uses Decompose for navigation, Koin for DI, Ktor for API calls. Focus on low cost (~$0.09/day with VAD), privacy, and battery efficiency.

Key Goals:
- Trigger transcription only on speech (VAD reduces API calls by 70-80%).
- Chunk audio (5-10s) for HF API (no native streaming; simulate if needed).
- Multilingual support (Whisper auto-detects 99 languages).
- Offline fallback with Vosk asset model.
- Cost: Free tier for testing; paid ~$0.0005/sec on HF GPU.

Dependencies to Add (in composeApp/build.gradle.kts):
- Ktor: `implementation("io.ktor:ktor-client-android:2.3.4")`, `implementation("io.ktor:ktor-client-content-negotiation:2.3.4")`, `implementation("io.ktor:ktor-serialization-kotlinx-json:2.3.4")`.
- WebRTC VAD: `implementation("org.webrtc:google-webrtc:1.0.32006")` (JitPack for JNI).
- ONNX Runtime (if Silero VAD alternative): `implementation("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")`.
- FFmpeg for encoding (optional): Use Android MediaCodec instead for simplicity.

Permissions (AndroidManifest.xml): RECORD_AUDIO, INTERNET, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE.

## 1. STT Service (HF Whisper Integration)
**Location**: `composeApp/src/androidMain/kotlin/dev/onelenyk/laas/audio/HFRecognizer.kt` (new file, replace/extend VoskRecognizer).

**Purpose**: Handle online transcription via HF API; fallback to Vosk offline.

**Functions**:
- `initHFClient(token: String)`: Setup Ktor client with HF token (from settings).
- `suspend fun transcribeChunk(base64Audio: String, language: String = "en"): String`: POST to `/models/openai/whisper-base` (body: `{ "inputs": base64Audio, "parameters": { "language": language, "task": "automatic-speech-recognition" } }`). Parse JSON response for `text`. Retry on fail (3x, exponential backoff).
- `setResultListener(listener: (String) -> Unit)`: Callback for transcribed text (partial/final).
- `startRecognition()` / `stopRecognition()`: Manage API state (no real streaming; queue chunks).
- `isOnline(): Boolean`: Check connectivity; fallback to Vosk if false.

**Changes to VoskRecognizer.kt**:
- Add `fallbackToVosk()` method to switch on offline.
- Update constructor to accept HF token optional.

**DI (AppModule.kt)**:
- `single { HFRecognizer(get(), get<String>("hf_token")) }` (token from secure prefs).

**Cost Handling**: Log usage; alert if exceeding free tier (1,000 req/day).

## 2. Voice Activity Detection (VAD)
**Location**: `composeApp/src/androidMain/kotlin/dev/onelenyk/laas/audio/VADDetector.kt` (new file).

**Purpose**: Detect speech in mic stream to gate chunking (trigger on start, end on silence).

**Choice**: WebRTC VAD (lightweight, offline, low latency).

**Functions**:
- `initVAD(mode: Int = 2)`: Initialize with aggressiveness (0-3; 2 balanced).
- `isSpeechActive(buffer: ShortArray, sampleRate: Int = 16000): Boolean`: Process 10-30ms frame; return true if speech probability > threshold (e.g., 0.5).
- `onSpeechStart(callback: () -> Unit)` / `onSilenceEnd(callback: () -> Unit)`: Event listeners for triggering chunk collection.
- `setThreshold(prob: Float = 0.5)` / `setSilenceDuration(ms: Int = 500)`: Tune sensitivity.

**Integration in AudioRecorder.kt**:
- In recording loop: Feed buffer to VAD; if active, add to chunk buffer until silence.
- Max chunk 10s to avoid API timeouts.

**Alternative (Silero VAD)**: If noise issues, load ONNX model from assets; higher accuracy but +10MB APK.

**DI**: `factory { VADDetector() }`.

## 3. Audio Chunking & Uploading
**Location**: `composeApp/src/androidMain/kotlin/dev/onelenyk/laas/audio/AudioChunker.kt` (new file); update AudioBuffer.kt.

**Purpose**: Buffer active audio, encode, upload to HF.

**Functions**:
- `startChunking()` / `stopChunking()`: Begin/end collection on VAD events.
- `addToBuffer(pcmData: ShortArray)`: Append to current chunk (16kHz mono).
- `suspend fun processChunk(): String`: On silence/end: Convert PCM to WAV (use Android AudioTrack or MediaCodec), base64-encode, call HFRecognizer.transcribeChunk. Return text.
- `clearBuffer()`: Reset on error/max size.

**Update AudioBuffer.kt**:
- Add `isActive: Boolean` for VAD state.
- `getChunkAsBase64(): String`: Encode and return for upload.

**Streaming Option**: If needed, use Ktor WebSockets to HF Spaces endpoint (custom deploy ~$0.03/hour); send PCM frames, receive partial text. Else, chunking suffices (1-2s latency).

**DI**: `factory { AudioChunker(get<VADDetector>(), get<HFRecognizer>()) }`.

## 4. Foreground Service for Continuous Operation
**Location**: `composeApp/src/androidMain/kotlin/dev/onelenyk/laas/service/TranscriptionService.kt` (update to interface impl).

**Purpose**: Always-on mic with VAD/chunking; persists across app close.

**Functions**:
- `onStartCommand()`: Check permissions, start AudioRecorder + VAD loop, show notification ("Listening...").
- `onDestroy()`: Stop recording, save pending chunk.
- `bindToUI(callback: (String) -> Unit)`: Send transcribed text to MainScreen ViewModel.

**Manifest**: Add `<service android:name=".service.TranscriptionService" android:foregroundServiceType="microphone" />`.

**Battery Optimization**: VAD gates processing; pause on low battery/doze.

**DI**: `single { TranscriptionService(get(), get()) }`.

## 5. UI & Navigation Updates
**Location**: `composeApp/src/androidMain/kotlin/dev/onelenyk/laas/ui/screens/MainScreen.kt`, SettingsScreen.kt; RootComponent.kt.

**Changes**:
- **MainScreen**: Add toggle button ("Start Listening") to call service.start/stop. Live text display (TextField with transcribed results from ViewModel). Settings button navigates to model/API config.
- **SettingsScreen**: HF token input (secure save), language selector, VAD threshold slider, toggle offline mode.
- **ViewModel (TranscriptionViewModel.kt)**: Expose `transcriptions: StateFlow<List<Transcription>>`, `serviceState: StateFlow<String>` (running/idle). Inject service for control.
- **RootComponent**: Add Configuration.Settings; push on button click.

**Decompose**: Update Child.Settings for navigation.

## 6. Data Layer & Error Handling
**Location**: Update TranscriptionRepository.kt, AppDatabase.kt.

**Changes**:
- Add `saveTranscription(text: String, timestamp: Long)` to repo (insert to DB).
- Offline queue: If no internet, buffer chunks for Vosk processing later.
- Errors: Retry API (3x), log to console, UI toast (e.g., "Network error - using offline").

**Security**: Store HF token in EncryptedSharedPreferences. No audio persistence.

## 7. Testing & Deployment
- **Unit Tests**: Mock HF API/VAD for transcription flow (JUnit + MockK).
- **Integration**: Device test for 1h mic (check battery, accuracy). Simulate noise/silence.
- **Edge Cases**: No internet (Vosk fallback), low battery, permission deny.
- **Timeline**: 1 week HF + chunking; 1 week VAD/service; 1 week UI/testing.
- **Cost Monitoring**: Track req/min in logs; alert >1,000/day.

This plan builds on existing structure (Vosk, DB, permissions). Proceed to implementation? 

## Keeping Original Rules
- Follow existing format: Numbered sections, locations, purposes, functions, changes.
- No premature code; plan first.
- Use Koin for DI, Decompose for UI.
- Test builds after each major change.
