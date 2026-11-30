#include <Arduino.h>
#include <Wire.h>
#include "driver/i2s.h"
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
#include <WiFi.h>
#include <HTTPClient.h>
#include <ArduinoJson.h>
#include <math.h>
#include <esp_task_wdt.h>

// ======================================================================
// MITRA AI ELDER-CARE PENDANT FIRMWARE (ESP32 30-PIN DOIT DEVKIT V1)
// Hardware:
//   - MPU6050 IMU      : SDA=GPIO21, SCL=GPIO22 (3V3)
//   - INMP441 I2S Mic  : SCK=GPIO14, WS=GPIO15, SD=GPIO32, L/R=GND (3V3)
//   - MAX98357A Amp    : BCLK=GPIO27, LRC=GPIO26, DIN=GPIO25 (VIN 5V)
//   - NEO-6M GPS UART2 : RX2=GPIO16 (to GPS TX), TX2=GPIO17 (to GPS RX) (VIN 5V)
//   - Built-in Button  : GPIO0 (BOOT button: Tap = Voice Check, Hold 2s = SOS)
//   - Built-in LED     : GPIO2 (Status / SOS indicator)
// ======================================================================

// ── WI-FI & BACKEND SETTINGS (Optional; BLE works 100% without Wi-Fi) ──
#define ENABLE_WIFI_BACKEND false
const char* WIFI_SSID        = "Khushi";
const char* WIFI_PASSWORD    = "google00";
const char* BACKEND_BASE_URL = "http://192.168.1.100:8080"; // Replace with your PC LAN IP
const char* PATIENT_ID       = "pat_dadaji_01";
const char* CURRENT_ROOM     = "Living Room";

// ── PIN DEFINITIONS ────────────────────────────────────────────────────
// 1. MPU6050 (I2C)
#define MPU_ADDR        0x68
#define SDA_PIN         21
#define SCL_PIN         22

// 2. INMP441 Microphone (I2S Port 0)
#define MIC_I2S_PORT    I2S_NUM_0
#define MIC_SCK_PIN     14
#define MIC_WS_PIN      15
#define MIC_SD_PIN      32

// 3. MAX98357A Amplifier + Speaker (I2S Port 1)
#define SPK_I2S_PORT    I2S_NUM_1
#define SPK_BCLK_PIN    27
#define SPK_LRC_PIN     26
#define SPK_DIN_PIN     25

// 4. NEO-6M GPS (UART2)
#define GPS_RX_PIN      16  // Connect to GPS TX
#define GPS_TX_PIN      17  // Connect to GPS RX
#define GPS_BAUD        9600

// 5. Onboard Controls & Battery
#define BUTTON_PIN      0   // Built-in BOOT button on ESP32 DevKit
#define LED_PIN         2   // Built-in Blue LED on ESP32 DevKit
#define BATTERY_PIN     34
#define USE_BATTERY_ADC false

// ── AUDIO & SAFETY THRESHOLDS ──────────────────────────────────────────
#define AUDIO_SAMPLE_RATE       16000
#define FALL_IMPACT_G_THRESHOLD 3.50f
#define SPEECH_RMS_THRESHOLD    900.0f
#define DISTRESS_RMS_THRESHOLD  3800.0f
#define WDT_TIMEOUT_SEC         45

// ── MITRA ANDROID BLE GATT UUIDS (Matches PendantBleManager.kt) ─────────
#define BLE_DEVICE_NAME       "Mitra Pendant HW-01"
#define SERVICE_UUID          "0000ff00-0000-1000-8000-00805f9b34fb"
#define CHAR_BUTTON_SOS_UUID  "0000ff01-0000-1000-8000-00805f9b34fb"
#define CHAR_VOICE_QUERY_UUID "0000ff02-0000-1000-8000-00805f9b34fb"
#define CHAR_SNAPSHOT_UUID    "0000ff03-0000-1000-8000-00805f9b34fb"
#define CHAR_LED_CONTROL_UUID "0000ff04-0000-1000-8000-00805f9b34fb"
#define CHAR_TELEMETRY_UUID   "0000ff05-0000-1000-8000-00805f9b34fb"
#define CHAR_AUDIO_OUT_UUID   "0000ff06-0000-1000-8000-00805f9b34fb"

// ======================================================================
// GLOBAL STATE
// ======================================================================
HardwareSerial GPSSerial(2);

BLEServer* pServer = nullptr;
BLECharacteristic* pCharButtonSos = nullptr;
BLECharacteristic* pCharVoiceQuery = nullptr;
BLECharacteristic* pCharSnapshot = nullptr;
BLECharacteristic* pCharLedCtrl = nullptr;
BLECharacteristic* pCharTelemetry = nullptr;
BLECharacteristic* pCharAudioOut = nullptr;

volatile bool bleConnected = false;
volatile uint8_t activeLedMode = 0x00; // 0=OFF, 1=LISTEN, 2=CAM, 3=AI, 4=SOS
volatile bool pendingChimeSound = false;
volatile bool pendingSosSiren = false;
volatile bool pendingAckBeep = false;

uint8_t activeMpuAddr = MPU_ADDR;
bool mpuReady = false;

struct GPSFix {
  bool hasFix = false;
  double lat = 26.846723;
  double lng = 80.946198;
  int satellites = 0;
} currentGps;

unsigned long lastTelemetryMs = 0;
unsigned long lastBackendPostMs = 0;
unsigned long lastVoiceNotifyMs = 0;
unsigned long lastFallNotifyMs = 0;
unsigned long buttonDownMs = 0;
bool buttonLongPressFired = false;

// ======================================================================
// SPEAKER OUTPUT HELPERS (MAX98357A on I2S_NUM_1)
// ======================================================================
void playTone(float freqHz, int durationMs, float volume = 0.25f) {
  const int totalSamples = (AUDIO_SAMPLE_RATE * durationMs) / 1000;
  int16_t stereoChunk[128];
  int sent = 0;

  while (sent < totalSamples) {
    int frames = min(64, totalSamples - sent);
    for (int i = 0; i < frames; i++) {
      float t = (float)(sent + i) / (float)AUDIO_SAMPLE_RATE;
      float env = 1.0f;
      if (sent + i < 120) env = (float)(sent + i) / 120.0f;
      if (totalSamples - (sent + i) < 120) env = (float)(totalSamples - (sent + i)) / 120.0f;
      int16_t sample = (int16_t)(sinf(2.0f * PI * freqHz * t) * 32767.0f * volume * env);
      stereoChunk[i * 2]     = sample;
      stereoChunk[i * 2 + 1] = sample;
    }
    size_t written = 0;
    i2s_write(SPK_I2S_PORT, stereoChunk, frames * 2 * sizeof(int16_t), &written, portMAX_DELAY);
    sent += frames;
  }
}

void silenceSpeakerAndDrainMic() {
  i2s_zero_dma_buffer(SPK_I2S_PORT);
  delay(80);
  i2s_zero_dma_buffer(MIC_I2S_PORT);
}

void playStartupChime() {
  playTone(523.25f, 120, 0.24f);
  playTone(659.25f, 120, 0.24f);
  playTone(783.99f, 190, 0.26f);
  silenceSpeakerAndDrainMic();
}

void playPendantLocateChime() {
  for (int i = 0; i < 2; i++) {
    playTone(880.0f, 150, 0.30f);
    delay(60);
    playTone(1046.5f, 200, 0.32f);
    delay(120);
  }
  silenceSpeakerAndDrainMic();
}

void playSosAlertTone() {
  for (int i = 0; i < 3; i++) {
    playTone(960.0f, 180, 0.36f);
    playTone(680.0f, 180, 0.36f);
  }
  silenceSpeakerAndDrainMic();
}

void playSoftNotifyChime() {
  playTone(660.0f, 90, 0.20f);
  playTone(880.0f, 120, 0.22f);
  silenceSpeakerAndDrainMic();
}

// ======================================================================
// BLE GATT CALLBACKS
// ======================================================================
class MitraServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* server) override {
    bleConnected = true;
    Serial.println("[BLE] Connected to Mitra Android App");
  }
  void onDisconnect(BLEServer* server) override {
    bleConnected = false;
    Serial.println("[BLE] Disconnected — restarting advertising");
    server->getAdvertising()->start();
  }
};

class LedCtrlCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* ch) override {
    uint8_t* data = ch->getData();
    size_t len = ch->getLength();
    if (data != nullptr && len > 0) {
      activeLedMode = data[0];
      Serial.printf("[BLE RX LED] Mode = 0x%02X\n", activeLedMode);
      if (activeLedMode == 0x04) {
        digitalWrite(LED_PIN, HIGH);
        pendingSosSiren = true;
      } else if (activeLedMode == 0x01 || activeLedMode == 0x03) {
        digitalWrite(LED_PIN, HIGH);
        pendingAckBeep = true;
      } else {
        digitalWrite(LED_PIN, LOW);
      }
    }
  }
};

class AudioOutCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* ch) override {
    uint8_t* data = ch->getData();
    size_t len = ch->getLength();
    if (data != nullptr && len > 0) {
      String msg;
      msg.reserve(len + 1);
      for (size_t i = 0; i < len; i++) msg += (char)data[i];
      msg.trim();
      if (msg.length() > 0) {
        Serial.printf("[BLE RX AUDIO_OUT] %s\n", msg.c_str());
        String upper = msg;
        upper.toUpperCase();
        if (upper.indexOf("SOS") >= 0 || upper.indexOf("ALERT") >= 0 || upper.indexOf("HAZARD") >= 0) {
          pendingSosSiren = true;
        } else if (upper.indexOf("CHIME") >= 0 || upper.indexOf("LOCATE") >= 0) {
          pendingChimeSound = true;
        } else {
          pendingAckBeep = true;
        }
      }
    }
  }
};

void sendBleButtonByte(uint8_t codeByte) {
  if (!bleConnected || pCharButtonSos == nullptr) return;
  pCharButtonSos->setValue(&codeByte, 1);
  pCharButtonSos->notify();
  Serial.printf("[BLE TX BUTTON] 0x%02X\n", codeByte);
}

void sendBleVoiceTranscript(const String& text) {
  if (!bleConnected || pCharVoiceQuery == nullptr || text.isEmpty()) return;
  pCharVoiceQuery->setValue((uint8_t*)text.c_str(), text.length());
  pCharVoiceQuery->notify();
  Serial.printf("[BLE TX VOICE] %s\n", text.c_str());
}

void sendBleTelemetryPacket(const String& room, int battPct, float accelG, int doorMins) {
  if (!bleConnected || pCharTelemetry == nullptr) return;
  char pkt[64];
  int n = snprintf(pkt, sizeof(pkt), "%s|%d|%.2f|%d", room.c_str(), battPct, accelG, doorMins);
  if (n > 0) {
    pCharTelemetry->setValue((uint8_t*)pkt, (size_t)n);
    pCharTelemetry->notify();
  }
}

// ======================================================================
// MPU6050 IMU FUNCTIONS
// ======================================================================
bool initMpu6050() {
  Wire.begin(SDA_PIN, SCL_PIN);
  for (uint8_t addr : {0x68, 0x69}) {
    Wire.beginTransmission(addr);
    if (Wire.endTransmission() == 0) {
      activeMpuAddr = addr;
      Wire.beginTransmission(addr);
      Wire.write(0x6B);
      Wire.write(0x00); // Wake up MPU6050
      Wire.endTransmission();
      Serial.printf("[OK] MPU6050 ready at 0x%02X (SDA:%d SCL:%d)\n", addr, SDA_PIN, SCL_PIN);
      return true;
    }
  }
  Serial.println("[WARN] MPU6050 not detected on I2C");
  return false;
}

float readPeakAccelG(int samples = 10) {
  if (!mpuReady) return 1.00f;
  float peakG = 0.0f;
  for (int i = 0; i < samples; i++) {
    Wire.beginTransmission(activeMpuAddr);
    Wire.write(0x3B);
    Wire.endTransmission(false);
    Wire.requestFrom(activeMpuAddr, (uint8_t)6, (uint8_t)true);
    if (Wire.available() >= 6) {
      int16_t rx = (Wire.read() << 8) | Wire.read();
      int16_t ry = (Wire.read() << 8) | Wire.read();
      int16_t rz = (Wire.read() << 8) | Wire.read();
      float ax = rx / 16384.0f;
      float ay = ry / 16384.0f;
      float az = rz / 16384.0f;
      float g = sqrtf(ax * ax + ay * ay + az * az);
      if (g > peakG) peakG = g;
    }
    delay(6);
  }
  return peakG > 0.05f ? peakG : 1.00f;
}

// ======================================================================
// NEO-6M GPS NMEA PARSER (UART2)
// ======================================================================
double parseNmeaCoord(const String& raw, char dir) {
  if (raw.length() < 4) return 0.0;
  double val = raw.toDouble();
  int deg = (int)(val / 100.0);
  double mins = val - (deg * 100.0);
  double dec = deg + (mins / 60.0);
  if (dir == 'S' || dir == 'W') dec = -dec;
  return dec;
}

void processNmeaLine(const String& line) {
  if (line.startsWith("$GPRMC") || line.startsWith("$GNRMC")) {
    int idx[13];
    int count = 0;
    for (int i = 0; i < (int)line.length() && count < 13; i++) {
      if (line[i] == ',') idx[count++] = i;
    }
    if (count >= 6 && line[idx[1] + 1] == 'A') {
      String rawLat = line.substring(idx[2] + 1, idx[3]);
      char latDir   = line[idx[3] + 1];
      String rawLng = line.substring(idx[4] + 1, idx[5]);
      char lngDir   = line[idx[5] + 1];
      double la = parseNmeaCoord(rawLat, latDir);
      double ln = parseNmeaCoord(rawLng, lngDir);
      if (fabs(la) > 0.1 && fabs(ln) > 0.1) {
        currentGps.hasFix = true;
        currentGps.lat = la;
        currentGps.lng = ln;
      }
    }
  } else if (line.startsWith("$GPGGA") || line.startsWith("$GNGGA")) {
    int idx[10];
    int count = 0;
    for (int i = 0; i < (int)line.length() && count < 10; i++) {
      if (line[i] == ',') idx[count++] = i;
    }
    if (count >= 7) {
      currentGps.satellites = line.substring(idx[6] + 1, idx[7]).toInt();
    }
  }
}

void pollGpsNonBlocking() {
  static String nmeaBuf = "";
  while (GPSSerial.available()) {
    char c = GPSSerial.read();
    if (c == '\n') {
      nmeaBuf.trim();
      if (nmeaBuf.startsWith("$")) processNmeaLine(nmeaBuf);
      nmeaBuf = "";
    } else if (c != '\r' && nmeaBuf.length() < 128) {
      nmeaBuf += c;
    }
  }
}

// ======================================================================
// INMP441 MIC LEVEL MONITOR (I2S_NUM_0)
// ======================================================================
float sampleMicRms() {
  int32_t rawBuf[64];
  size_t bytesRead = 0;
  double sumSq = 0.0;
  int count = 0;

  for (int chunk = 0; chunk < 6; chunk++) {
    i2s_read(MIC_I2S_PORT, rawBuf, sizeof(rawBuf), &bytesRead, pdMS_TO_TICKS(120));
    if (bytesRead == 0) break;
    int n = bytesRead / sizeof(int32_t);
    for (int i = 0; i < n; i++) {
      int16_t s = (int16_t)(rawBuf[i] >> 14);
      sumSq += (double)s * (double)s;
      count++;
    }
  }
  return count > 0 ? sqrtf((float)(sumSq / count)) : 0.0f;
}

int readBatteryPercent() {
  if (USE_BATTERY_ADC) {
    int raw = analogRead(BATTERY_PIN);
    float v = (raw / 4095.0f) * 3.3f * 2.0f;
    return constrain((int)((v - 3.3f) / (4.2f - 3.3f) * 100.0f), 5, 100);
  }
  return 92;
}

// ======================================================================
// OPTIONAL WI-FI TELEMETRY / SOS HTTP SYNC (Spring Boot MitraApiController)
// ======================================================================
void postSpringBootTelemetry(int battPct, float accelG) {
  if (!ENABLE_WIFI_BACKEND || WiFi.status() != WL_CONNECTED) return;
  StaticJsonDocument<256> doc;
  doc["connectivityMode"] = "WIFI_ESP32";
  doc["currentRoom"]      = CURRENT_ROOM;
  doc["batteryPercent"]   = battPct;
  doc["latitude"]         = currentGps.lat;
  doc["longitude"]        = currentGps.lng;
  doc["accelMagnitudeG"]  = accelG;
  doc["doorLingerMinutes"] = 0;

  String body;
  serializeJson(doc, body);

  HTTPClient http;
  String url = String(BACKEND_BASE_URL) + "/api/v1/patients/" + PATIENT_ID + "/telemetry";
  http.begin(url);
  http.addHeader("Content-Type", "application/json");
  http.setTimeout(5000);
  int code = http.POST(body);
  http.end();
  Serial.printf("[WIFI TX Telemetry] HTTP %d\n", code);
}

void postSpringBootSos(const char* triggerSource, float peakG, const char* note) {
  if (!ENABLE_WIFI_BACKEND || WiFi.status() != WL_CONNECTED) return;
  StaticJsonDocument<256> doc;
  doc["triggerSource"] = triggerSource;
  doc["peakGImpact"]   = peakG;
  doc["latitude"]      = currentGps.lat;
  doc["longitude"]     = currentGps.lng;
  doc["extraNote"]     = note;

  String body;
  serializeJson(doc, body);

  HTTPClient http;
  String url = String(BACKEND_BASE_URL) + "/api/v1/patients/" + PATIENT_ID + "/emergency/sos";
  http.begin(url);
  http.addHeader("Content-Type", "application/json");
  http.setTimeout(5000);
  int code = http.POST(body);
  http.end();
  Serial.printf("[WIFI TX SOS] HTTP %d\n", code);
}

// ======================================================================
// SETUP
// ======================================================================
void setup() {
  Serial.begin(115200);
  delay(800);
  Serial.println("\n================================================");
  Serial.println("MITRA AI HYBRID CARE PENDANT — ESP32 FIRMWARE");
  Serial.println("================================================");

  pinMode(BUTTON_PIN, INPUT_PULLUP);
  pinMode(LED_PIN, OUTPUT);
  digitalWrite(LED_PIN, LOW);

  // 1. MPU6050
  mpuReady = initMpu6050();

  // 2. INMP441 Mic (I2S_NUM_0)
  i2s_config_t mic_cfg = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX),
    .sample_rate = AUDIO_SAMPLE_RATE,
    .bits_per_sample = I2S_BITS_PER_SAMPLE_32BIT,
    .channel_format = I2S_CHANNEL_FMT_ONLY_LEFT,
    .communication_format = I2S_COMM_FORMAT_I2S,
    .intr_alloc_flags = ESP_INTR_FLAG_LEVEL1,
    .dma_buf_count = 6,
    .dma_buf_len = 64,
    .use_apll = false,
    .tx_desc_auto_clear = false,
    .fixed_mclk = 0
  };
  i2s_pin_config_t mic_pins = {
    .bck_io_num = MIC_SCK_PIN,
    .ws_io_num = MIC_WS_PIN,
    .data_out_num = I2S_PIN_NO_CHANGE,
    .data_in_num = MIC_SD_PIN
  };
  i2s_driver_install(MIC_I2S_PORT, &mic_cfg, 0, NULL);
  i2s_set_pin(MIC_I2S_PORT, &mic_pins);
  i2s_zero_dma_buffer(MIC_I2S_PORT);
  Serial.println("[OK] INMP441 Mic ready (I2S_0)");

  // 3. MAX98357A Speaker Amp (I2S_NUM_1)
  i2s_config_t spk_cfg = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_TX),
    .sample_rate = AUDIO_SAMPLE_RATE,
    .bits_per_sample = I2S_BITS_PER_SAMPLE_16BIT,
    .channel_format = I2S_CHANNEL_FMT_RIGHT_LEFT,
    .communication_format = I2S_COMM_FORMAT_I2S,
    .intr_alloc_flags = ESP_INTR_FLAG_LEVEL1,
    .dma_buf_count = 6,
    .dma_buf_len = 128,
    .use_apll = false,
    .tx_desc_auto_clear = true,
    .fixed_mclk = 0
  };
  i2s_pin_config_t spk_pins = {
    .bck_io_num = SPK_BCLK_PIN,
    .ws_io_num = SPK_LRC_PIN,
    .data_out_num = SPK_DIN_PIN,
    .data_in_num = I2S_PIN_NO_CHANGE
  };
  i2s_driver_install(SPK_I2S_PORT, &spk_cfg, 0, NULL);
  i2s_set_pin(SPK_I2S_PORT, &spk_pins);
  i2s_zero_dma_buffer(SPK_I2S_PORT);
  Serial.println("[OK] MAX98357A Speaker ready (I2S_1)");

  // 4. NEO-6M GPS
  GPSSerial.begin(GPS_BAUD, SERIAL_8N1, GPS_RX_PIN, GPS_TX_PIN);
  Serial.println("[OK] NEO-6M GPS listening on UART2");

  // 5. BLE GATT Server (0xFF00 - 0xFF06 matching PendantBleManager.kt)
  BLEDevice::init(BLE_DEVICE_NAME);
  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new MitraServerCallbacks());

  BLEService* pService = pServer->createService(BLEUUID(SERVICE_UUID), 24);

  pCharButtonSos = pService->createCharacteristic(
    CHAR_BUTTON_SOS_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  pCharButtonSos->addDescriptor(new BLE2902());

  pCharVoiceQuery = pService->createCharacteristic(
    CHAR_VOICE_QUERY_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  pCharVoiceQuery->addDescriptor(new BLE2902());

  pCharSnapshot = pService->createCharacteristic(
    CHAR_SNAPSHOT_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  pCharSnapshot->addDescriptor(new BLE2902());

  pCharLedCtrl = pService->createCharacteristic(
    CHAR_LED_CONTROL_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_WRITE
  );
  pCharLedCtrl->setCallbacks(new LedCtrlCallbacks());

  pCharTelemetry = pService->createCharacteristic(
    CHAR_TELEMETRY_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  pCharTelemetry->addDescriptor(new BLE2902());

  pCharAudioOut = pService->createCharacteristic(
    CHAR_AUDIO_OUT_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_WRITE
  );
  pCharAudioOut->setCallbacks(new AudioOutCallbacks());

  pService->start();
  BLEAdvertising* pAdv = BLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
  pAdv->setScanResponse(true);
  BLEDevice::startAdvertising();
  Serial.printf("[OK] BLE GATT Advertising as '%s'\n", BLE_DEVICE_NAME);

  // 6. Optional Non-Blocking Wi-Fi
  if (ENABLE_WIFI_BACKEND) {
    WiFi.mode(WIFI_STA);
    WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
    Serial.printf("[WIFI] Connecting to %s in background...\n", WIFI_SSID);
  }

  // 7. Watchdog Timer (ESP32 Arduino Core v3.x)
  esp_task_wdt_config_t wdt_cfg = {
    .timeout_ms     = WDT_TIMEOUT_SEC * 1000,
    .idle_core_mask = 0,
    .trigger_panic  = true
  };
  if (esp_task_wdt_init(&wdt_cfg) == ESP_ERR_INVALID_STATE) {
    esp_task_wdt_reconfigure(&wdt_cfg);
  }
  esp_task_wdt_add(NULL);

  playStartupChime();
  Serial.println("[READY] Mitra AI Pendant Loop Started!\n");
}

// ======================================================================
// MAIN LOOP
// ======================================================================
void loop() {
  esp_task_wdt_reset();
  unsigned long now = millis();

  // 1. Handle speaker actions requested asynchronously by BLE callbacks
  if (pendingSosSiren) {
    pendingSosSiren = false;
    playSosAlertTone();
  } else if (pendingChimeSound) {
    pendingChimeSound = false;
    playPendantLocateChime();
  } else if (pendingAckBeep) {
    pendingAckBeep = false;
    playSoftNotifyChime();
  }

  // 2. Continuously parse GPS NMEA sentences
  pollGpsNonBlocking();

  // 3. Handle physical BOOT button (GPIO 0): Short Tap = Query, 2s Hold = SOS
  bool pressed = (digitalRead(BUTTON_PIN) == LOW);
  if (pressed) {
    if (buttonDownMs == 0) {
      buttonDownMs = now;
      buttonLongPressFired = false;
    } else if (!buttonLongPressFired && (now - buttonDownMs >= 2000)) {
      buttonLongPressFired = true;
      digitalWrite(LED_PIN, HIGH);
      sendBleButtonByte(0x02); // SOS_HOLD
      postSpringBootSos("PHYSICAL_BUTTON", 0.0f, "Physical pendant SOS hold");
      playSosAlertTone();
    }
  } else if (buttonDownMs != 0) {
    if (!buttonLongPressFired && (now - buttonDownMs >= 50)) {
      sendBleButtonByte(0x01); // TAP_QUERY ("Where am I?")
      playSoftNotifyChime();
    }
    buttonDownMs = 0;
  }

  // 4. Read MPU6050 acceleration & trigger immediate Fall SOS if >= 3.5g
  float peakG = readPeakAccelG(8);
  int battPct = readBatteryPercent();

  if (peakG >= FALL_IMPACT_G_THRESHOLD && (now - lastFallNotifyMs > 8000)) {
    lastFallNotifyMs = now;
    Serial.printf("[ALERT] Fall impact detected! Peak = %.2fg\n", peakG);
    digitalWrite(LED_PIN, HIGH);
    sendBleTelemetryPacket(CURRENT_ROOM, battPct, peakG, 0);
    postSpringBootSos("IMU_FALL_IMPACT", peakG, "ESP32 MPU6050 fall spike detected");
    playSosAlertTone();
  }

  // 5. Read INMP441 microphone RMS (loud distress vs normal voice trigger)
  float micRms = sampleMicRms();
  if (micRms >= DISTRESS_RMS_THRESHOLD && (now - lastVoiceNotifyMs > 6000)) {
    lastVoiceNotifyMs = now;
    Serial.printf("[MIC] Loud vocal cry/distress (RMS=%.0f)\n", micRms);
    sendBleVoiceTranscript("Help me, bachao!");
    playSoftNotifyChime();
  } else if (micRms >= SPEECH_RMS_THRESHOLD && (now - lastVoiceNotifyMs > 5000)) {
    lastVoiceNotifyMs = now;
    Serial.printf("[MIC] Speech detected on pendant (RMS=%.0f)\n", micRms);
    sendBleVoiceTranscript("Where am I?");
  }

  // 6. Periodic BLE Telemetry Packet ("Living Room|92|1.02|0") every 3 seconds
  if (now - lastTelemetryMs >= 3000) {
    lastTelemetryMs = now;
    sendBleTelemetryPacket(CURRENT_ROOM, battPct, peakG, 0);
    Serial.printf("Telemetry | Room=%s | G=%.2f | MicRMS=%.0f | GPS=%s (%.5f,%.5f Sats=%d) | BLE=%s\n",
                  CURRENT_ROOM, peakG, micRms,
                  currentGps.hasFix ? "FIX" : "WAIT", currentGps.lat, currentGps.lng, currentGps.satellites,
                  bleConnected ? "CONNECTED" : "ADVERTISING");
  }

  // 7. Optional Wi-Fi Telemetry POST every 10 seconds
  if (ENABLE_WIFI_BACKEND && (now - lastBackendPostMs >= 10000)) {
    lastBackendPostMs = now;
    postSpringBootTelemetry(battPct, peakG);
  }

  delay(40);
}
