# Mitra / Smriti (स्मृति) AI — #BuildHybridAI 2026

**Privacy-First Hybrid AI Dementia Memory, Orientation & Safety Companion**

Mitra (Smriti) AI empowers elders living with dementia to stay safe, oriented, and dignified—even when internet connectivity drops—using **Hybrid On-Device + Cloud AI Inference** (`ONLY_ON_DEVICE`, `PREFER_ON_DEVICE`, `ONLY_IN_CLOUD`), an **Android Dual-Role App**, a **Spring Boot Real-Time Backend**, a **Web Caregiver Command Center**, and an **ESP32 Wearable Pendant Prototype**.

---

## Architecture Overview

1. **Spring Boot Backend & Caregiver Web Super-App (`backend/`)**
   - Built with **Java 21 + Spring Boot 3.4.2 + Spring Data JPA (H2) + WebSockets (`/ws/caregiver/{patientId}`, `/ws/pendant/{patientId}`)**.
   - Exposes REST APIs under `/api/v1/**` for patient bootstrap, telemetry, OCR medication verification, Haversine geofencing & safe-return navigation, SOS escalation, offline batch sync, clinical digests, and Caregiver AI Chat.
   - Serves the **Caregiver Command Center** (`http://localhost:8080/`) directly out of the box with live WebSocket updates and seeded demo data (`pat_dadaji_01`).
2. **Android Patient & Caregiver App (`android-app/`)**
   - Built with **Kotlin + Jetpack Compose** (`minSdk 26`, `targetSdk 35`), **CameraX + ML Kit** (face detection & pill OCR), **Sherpa-ONNX**, **Firebase AI Logic**, **Google Maps Compose**, **BLE GATT (`PendantBleManager`)**, phone IMU fallback (`MotionFallMonitor`), offline sync (`OfflineSyncStore`), and multi-language localization (`English`, `हिन्दी`, `Punjabi`, `Marathi`, `Bengali`, `Gujarati`, `Tamil`, `Telugu`).
3. **ESP32 Wearable Pendant Prototype (`esp32-pendant/`)**
   - Firmware (`MitraAiPendantFirmware.ino`), sensor showcase test (`MitraHardwareShowcaseTest.ino`), and 3D-printable faceted heart pendant CAD/STL/GLB (`esp32-pendant/3d-model/`).

---

## Quick Start with Docker Compose (No `.env` or Real API Keys Needed)

```bash
docker compose up --build
```

* **Caregiver Web Command Center (Main Screen):** `http://localhost:8080/`
* **Health Check:** `GET http://localhost:8080/api/v1/health`
* Starts cleanly **without a `.env` file or real API keys** with seeded patient, family, prescription, routine, and landmark data.
* When `GEMINI_API_KEY` is not set, the dashboard header clearly displays **`Cloud Gemini: Key not set`**, `/api/v1/health` reports `"cloudAiStatus": "KEY_NOT_SET"`, and the AI companion runs via the local grounded fallback (`LOCAL_CONTEXT_AGENT`) with a `"GEMINI_API_KEY not set"` status note.

### Environment Variables (`.env.example`)
See [`.env.example`](.env.example) for all optional environment variables (never commit a real `.env` or real API keys):

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP port exposed by Docker Compose |
| `GEMINI_API_KEY` | *(unset)* | Optional Gemini API key for cloud AI fallback & Caregiver Chat |
| `MITRA_DB_PATH` | `/app/data/mitra_db` | H2 database storage path inside container volume |
| `MAPS_API_KEY` | *(unset)* | Optional Google Maps SDK key for Android release builds (`android-app/local.properties`) |
| `FIREBASE_WEB_API_KEY` | *(unset)* | Optional Firebase Web AI key for browser fallback |

---

## Running & Testing Locally Without Docker

### 1. Spring Boot Backend & Integration Tests
```bash
cd backend
mvn test
mvn spring-boot:run
```

### 2. Build & Test Android App
> Place your own `google-services.json` in `android-app/app/google-services.json` and optional `MAPS_API_KEY` / `GEMINI_API_KEY` in `android-app/local.properties` (both are gitignored).

```bash
cd android-app
./gradlew testDebugUnitTest assembleDebug
```

---

## License
Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
