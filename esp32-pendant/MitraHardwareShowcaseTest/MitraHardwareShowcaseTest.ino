#include <Arduino.h>
#include <Wire.h>
#include "driver/i2s.h"
#include <math.h>

// ======================================================================
// MITRA HARDWARE SHOWCASE TEST (SPEAKER + MIC + MPU6050 + NEO-6M GPS)
// No Wi-Fi, no BLE, no external libraries needed — works with default partition.
// Serial Monitor: 115200 baud
// ======================================================================

// 1. MPU6050 (I2C)
#define SDA_PIN       21
#define SCL_PIN       22

// 2. INMP441 Microphone (I2S_NUM_0) — ensure L/R pin is tied to GND
#define MIC_PORT      I2S_NUM_0
#define MIC_SCK_PIN   14
#define MIC_WS_PIN    15
#define MIC_SD_PIN    32

// 3. MAX98357A Amplifier + Speaker (I2S_NUM_1)
#define SPK_PORT      I2S_NUM_1
#define SPK_BCLK_PIN  27
#define SPK_LRC_PIN   26
#define SPK_DIN_PIN   25

// 4. NEO-6M GPS (UART2)
#define GPS_RX_PIN    16  // Wire to GPS TX
#define GPS_TX_PIN    17  // Wire to GPS RX
#define GPS_BAUD      9600

#define SAMPLE_RATE   16000

HardwareSerial GPSSerial(2);

uint8_t mpuAddr = 0x68;
bool mpuOk = false;
unsigned long totalGpsBytes = 0;
bool gpsHasFix = false;
double gpsLat = 0.0, gpsLng = 0.0;
int gpsSats = 0;
String lastNmeaLine = "";
unsigned long lastDemoToneMs = 0;
unsigned long lastEchoBeepMs = 0;

// ── Play crisp sine tone through MAX98357A Speaker ─────────────────────
void playSpeakerTone(float freqHz, int durationMs, float volume = 0.28f) {
  const int totalSamples = (SAMPLE_RATE * durationMs) / 1000;
  int16_t stereo[128];
  int sent = 0;

  while (sent < totalSamples) {
    int frames = min(64, totalSamples - sent);
    for (int i = 0; i < frames; i++) {
      float t = (float)(sent + i) / (float)SAMPLE_RATE;
      float env = 1.0f;
      if (sent + i < 120) env = (float)(sent + i) / 120.0f;
      if (totalSamples - (sent + i) < 120) env = (float)(totalSamples - (sent + i)) / 120.0f;
      int16_t s = (int16_t)(sinf(2.0f * PI * freqHz * t) * 32767.0f * volume * env);
      stereo[i * 2]     = s;
      stereo[i * 2 + 1] = s;
    }
    size_t written = 0;
    i2s_write(SPK_PORT, stereo, frames * 2 * sizeof(int16_t), &written, portMAX_DELAY);
    sent += frames;
  }
}

void playStartupMelody() {
  playSpeakerTone(523.25f, 150, 0.45f); // C5
  playSpeakerTone(659.25f, 150, 0.45f); // E5
  playSpeakerTone(783.99f, 180, 0.48f); // G5
  playSpeakerTone(1046.5f, 260, 0.50f); // C6
  delay(60);
  i2s_zero_dma_buffer(SPK_PORT);
  delay(80);
  i2s_zero_dma_buffer(MIC_PORT);
}

// ── MPU6050 helpers ────────────────────────────────────────────────────
bool detectAndWakeMPU() {
  Wire.begin(SDA_PIN, SCL_PIN);
  for (uint8_t addr : {0x68, 0x69}) {
    Wire.beginTransmission(addr);
    if (Wire.endTransmission() == 0) {
      mpuAddr = addr;
      Wire.beginTransmission(addr);
      Wire.write(0x6B);
      Wire.write(0x00);
      Wire.endTransmission();
      return true;
    }
  }
  return false;
}

void readMPUData(float &ax, float &ay, float &az, float &totalG, float &tempC) {
  Wire.beginTransmission(mpuAddr);
  Wire.write(0x3B);
  Wire.endTransmission(false);
  Wire.requestFrom(mpuAddr, (uint8_t)8, (uint8_t)true);
  if (Wire.available() >= 8) {
    int16_t rx = (Wire.read() << 8) | Wire.read();
    int16_t ry = (Wire.read() << 8) | Wire.read();
    int16_t rz = (Wire.read() << 8) | Wire.read();
    int16_t rt = (Wire.read() << 8) | Wire.read();
    ax = rx / 16384.0f;
    ay = ry / 16384.0f;
    az = rz / 16384.0f;
    totalG = sqrtf(ax * ax + ay * ay + az * az);
    tempC = (rt / 340.0f) + 36.53f;
  }
}

// ── GPS NMEA helpers ───────────────────────────────────────────────────
double nmeaToDeg(const String &raw, char dir) {
  if (raw.length() < 4) return 0.0;
  double v = raw.toDouble();
  int d = (int)(v / 100.0);
  double m = v - d * 100.0;
  double out = d + m / 60.0;
  if (dir == 'S' || dir == 'W') out = -out;
  return out;
}

void pollGPS(unsigned long windowMs) {
  static String buf = "";
  unsigned long start = millis();
  while (millis() - start < windowMs) {
    while (GPSSerial.available()) {
      char c = GPSSerial.read();
      totalGpsBytes++;
      if (c == '\n') {
        buf.trim();
        if (buf.startsWith("$GP") || buf.startsWith("$GN")) {
          lastNmeaLine = buf;
          if (buf.startsWith("$GPRMC") || buf.startsWith("$GNRMC")) {
            int idx[13], cnt = 0;
            for (int i = 0; i < (int)buf.length() && cnt < 13; i++) {
              if (buf[i] == ',') idx[cnt++] = i;
            }
            if (cnt >= 6 && buf[idx[1] + 1] == 'A') {
              gpsHasFix = true;
              gpsLat = nmeaToDeg(buf.substring(idx[2] + 1, idx[3]), buf[idx[3] + 1]);
              gpsLng = nmeaToDeg(buf.substring(idx[4] + 1, idx[5]), buf[idx[5] + 1]);
            }
          } else if (buf.startsWith("$GPGGA") || buf.startsWith("$GNGGA")) {
            int idx[10], cnt = 0;
            for (int i = 0; i < (int)buf.length() && cnt < 10; i++) {
              if (buf[i] == ',') idx[cnt++] = i;
            }
            if (cnt >= 7) {
              gpsSats = buf.substring(idx[6] + 1, idx[7]).toInt();
            }
          }
        }
        buf = "";
      } else if (c != '\r' && buf.length() < 120) {
        buf += c;
      }
    }
  }
}

void setup() {
  Serial.begin(115200);
  delay(800);
  Serial.println("\n=======================================================");
  Serial.println("  MITRA HARDWARE SHOWCASE: ALL 4 COMPONENTS LIVE TEST  ");
  Serial.println("=======================================================");

  // 1. MPU6050
  mpuOk = detectAndWakeMPU();
  Serial.println(mpuOk ? "[INIT] MPU6050    : READY" : "[INIT] MPU6050    : NOT FOUND (Check 3V3, GND, SDA=21, SCL=22)");

  // 2. INMP441 Mic (I2S_NUM_0)
  i2s_config_t micCfg = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX),
    .sample_rate = SAMPLE_RATE,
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
  i2s_pin_config_t micPins = {
    .mck_io_num = I2S_PIN_NO_CHANGE,
    .bck_io_num = MIC_SCK_PIN,
    .ws_io_num = MIC_WS_PIN,
    .data_out_num = I2S_PIN_NO_CHANGE,
    .data_in_num = MIC_SD_PIN
  };
  esp_err_t micDrvErr = i2s_driver_install(MIC_PORT, &micCfg, 0, NULL);
  esp_err_t micPinErr = i2s_set_pin(MIC_PORT, &micPins);
  i2s_zero_dma_buffer(MIC_PORT);
  Serial.printf("[INIT] INMP441 Mic: %s (drv=%d pin=%d | SCK=14, WS=15, SD=32)\n",
                (micDrvErr == ESP_OK && micPinErr == ESP_OK) ? "READY" : "ERR", micDrvErr, micPinErr);

  // 3. MAX98357A Speaker Amp (I2S_NUM_1)
  i2s_config_t spkCfg = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_TX),
    .sample_rate = SAMPLE_RATE,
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
  i2s_pin_config_t spkPins = {
    .mck_io_num = I2S_PIN_NO_CHANGE,
    .bck_io_num = SPK_BCLK_PIN,
    .ws_io_num = SPK_LRC_PIN,
    .data_out_num = SPK_DIN_PIN,
    .data_in_num = I2S_PIN_NO_CHANGE
  };
  esp_err_t spkDrvErr = i2s_driver_install(SPK_PORT, &spkCfg, 0, NULL);
  esp_err_t spkPinErr = i2s_set_pin(SPK_PORT, &spkPins);
  i2s_zero_dma_buffer(SPK_PORT);
  Serial.printf("[INIT] MAX98357A  : %s (drv=%d pin=%d | BCLK=27, LRC=26, DIN=25)\n",
                (spkDrvErr == ESP_OK && spkPinErr == ESP_OK) ? "READY" : "ERR", spkDrvErr, spkPinErr);

  // 4. NEO-6M GPS (UART2)
  GPSSerial.begin(GPS_BAUD, SERIAL_8N1, GPS_RX_PIN, GPS_TX_PIN);
  Serial.println("[INIT] NEO-6M GPS : READY (RX2=16, TX2=17 @ 9600)\n");

  Serial.println("[SPEAKER] Playing 4-note startup showcase melody...");
  playStartupMelody();
}

void loop() {
  // Periodic speaker chime every 6 seconds so speaker output is clearly audible
  if (millis() - lastDemoToneMs >= 6000) {
    lastDemoToneMs = millis();
    Serial.println("[SPEAKER] Playing showcase chime (784 Hz -> 1046 Hz)...");
    playSpeakerTone(783.99f, 120, 0.45f);
    playSpeakerTone(1046.5f, 160, 0.48f);
    delay(60);
    i2s_zero_dma_buffer(SPK_PORT);
    delay(80);
    i2s_zero_dma_buffer(MIC_PORT);
  }

  // Read INMP441 Mic (~250ms window)
  int32_t rawBuf[64];
  size_t bytesRead = 0;
  double sumSq = 0.0;
  int16_t micPeak = 0;
  int samples = 0;
  bool micTimedOut = false;

  for (int i = 0; i < 32; i++) {
    i2s_read(MIC_PORT, rawBuf, sizeof(rawBuf), &bytesRead, pdMS_TO_TICKS(150));
    if (bytesRead == 0) { micTimedOut = true; break; }
    int n = bytesRead / sizeof(int32_t);
    for (int j = 0; j < n; j++) {
      int16_t s = (int16_t)(rawBuf[j] >> 14);
      int16_t a = abs(s);
      if (a > micPeak) micPeak = a;
      sumSq += (double)s * (double)s;
      samples++;
    }
  }
  float micRms = samples > 0 ? sqrtf((float)(sumSq / samples)) : 0.0f;

  // Interactive Mic -> Speaker Demo: clap or speak near mic -> speaker replies with a confirmation beep!
  if (!micTimedOut && micRms > 1200.0f && (millis() - lastEchoBeepMs > 2500)) {
    lastEchoBeepMs = millis();
    Serial.println("[MIC -> SPEAKER] Sound heard! Playing speaker reply beep...");
    playSpeakerTone(1318.5f, 110, 0.45f);
    delay(60);
    i2s_zero_dma_buffer(SPK_PORT);
    delay(80);
    i2s_zero_dma_buffer(MIC_PORT);
  }

  // Read MPU6050
  float ax = 0, ay = 0, az = 0, totalG = 0, tempC = 0;
  if (mpuOk) readMPUData(ax, ay, az, totalG, tempC);

  // Read NEO-6M GPS
  pollGPS(250);

  // Print clean live dashboard
  Serial.println("-------------------------------------------------------");
  Serial.println("1) SPEAKER (MAX98357A) : ACTIVE (Startup + 6s chime + Mic reply beep)");
  if (mpuOk) {
    Serial.printf("2) MPU6050 (IMU)       : OK | G=%.2fg (X=%+.2f Y=%+.2f Z=%+.2f) | Temp=%.1fC\n",
                  totalG, ax, ay, az, tempC);
  } else {
    Serial.println("2) MPU6050 (IMU)       : FAIL (Check SDA=21, SCL=22, 3V3, GND)");
  }
  if (micTimedOut) {
    Serial.println("3) INMP441 (Mic)       : TIMEOUT (Check SCK=14, WS=15, SD=32, 3V3, L/R=GND)");
  } else {
    Serial.printf("3) INMP441 (Mic)       : OK | RMS=%.1f | Peak=%d %s\n",
                  micRms, micPeak, (micRms > 700 ? "<-- SOUND/VOICE DETECTED!" : ""));
  }
  if (totalGpsBytes > 0) {
    if (gpsHasFix) {
      Serial.printf("4) NEO-6M (GPS)        : LOCKED (%d Sats) | Lat=%.6f, Lng=%.6f\n",
                    gpsSats, gpsLat, gpsLng);
    } else {
      Serial.printf("4) NEO-6M (GPS)        : STREAMING (%lu bytes, %d Sats) | %s\n",
                    totalGpsBytes, gpsSats, lastNmeaLine.length() ? lastNmeaLine.c_str() : "Waiting NMEA...");
    }
  } else {
    Serial.println("4) NEO-6M (GPS)        : NO BYTES YET (Check VIN=5V, GND, GPS TX->16, RX->17)");
  }

  delay(400);
}

