#pragma once

#include <stdbool.h>
#include "sdkconfig.h"

/**
 * NOVA AIoT — Centralized Board Configuration for ESP32-S3-WROOM-1-N16R8-CAM
 * Reference board match: Xiaozhi bread-compact-wifi-s3cam
 *
 * Verified via read-only esptool/espefuse on COM11 (2026-12-01):
 *   - Chip: ESP32-S3 (QFN56) rev v0.2, 16MB Quad Flash, 8MB Octal PSRAM (AP_3v3)
 *   - UART0 Console/Flash: CH343 on GPIO43 (TX) / GPIO44 (RX) -> COM11
 *   - eFuse: VDD_SPI_FORCE=1, VDD_SPI_TIEH=1 (3.3V locked; GPIO45 strapping safe)
 *   - Reserved internal Octal PSRAM pins: GPIO33–GPIO37 (Octal PSRAM reserved range per Espressif ESP32-S3 datasheet, DO NOT USE)
 *   - Reserved internal Quad Flash pins:  GPIO26..GPIO32 (DO NOT USE)
 */

/* --- INMP441 I2S Microphone (Verified manufacturer pinout; L/R shorted to GND = Left channel; EOL replacement MEMS chip compatible) --- */
#define NOVA_PIN_MIC_WS         1
#define NOVA_PIN_MIC_SCK        2
#define NOVA_PIN_MIC_SD         42

/* --- MAX98357A I2S Speaker Amplifier + 3010/3013 8-ohm 2W Speaker (Vin=3V3, SD shorted to Vin=always enabled; keep vol moderate on 450mA battery boost) --- */
#define NOVA_PIN_SPK_DIN        39
#define NOVA_PIN_SPK_BCLK       40
#define NOVA_PIN_SPK_LRC        41

/* --- 1.54TFT-SPI-ST7789 Ver:1.1 240x240 4-wire SPI LCD (Verified manufacturer pinout; USB-CDC/JTAG disabled in sdkconfig.defaults) --- */
#define NOVA_PIN_LCD_SCLK       19   /* Shares ESP32-S3 USB_D-; safe because CH343 handles UART0 */
#define NOVA_PIN_LCD_MOSI       20   /* Shares ESP32-S3 USB_D+; safe because CH343 handles UART0 */
#define NOVA_PIN_LCD_RST        21
#define NOVA_PIN_LCD_DC         47
#define NOVA_PIN_LCD_CS         45   /* Strapping pin safeguarded by eFuse VDD_SPI_FORCE=1 (3.3V) */
#define NOVA_PIN_LCD_BLK        38

/* --- Push-to-Talk Button (Candidate: GPIO0 BOOT button post-boot; configurable via Kconfig) --- */
#ifdef CONFIG_NOVA_PTT_BUTTON_GPIO
#define NOVA_PIN_PTT_BUTTON     CONFIG_NOVA_PTT_BUTTON_GPIO
#else
#define NOVA_PIN_PTT_BUTTON     0
#endif

/* --- OV3660 Camera Candidate Pins (UNVERIFIED PHYSICALLY — guarded behind Kconfig) --- */
#define NOVA_PIN_CAM_XCLK       15
#define NOVA_PIN_CAM_PCLK       13
#define NOVA_PIN_CAM_VSYNC      6
#define NOVA_PIN_CAM_HREF       7
#define NOVA_PIN_CAM_SIOC       5
#define NOVA_PIN_CAM_SIOD       4
#define NOVA_PIN_CAM_D0         11
#define NOVA_PIN_CAM_D1         9
#define NOVA_PIN_CAM_D2         8
#define NOVA_PIN_CAM_D3         10
#define NOVA_PIN_CAM_D4         12
#define NOVA_PIN_CAM_D5         18
#define NOVA_PIN_CAM_D6         17
#define NOVA_PIN_CAM_D7         16

/* --- Phase A Audio Contract Constants --- */
#define NOVA_AUDIO_SAMPLE_RATE_HZ   16000
#define NOVA_AUDIO_CHANNELS         1
#define NOVA_AUDIO_BITS_PER_SAMPLE  16
#define NOVA_AUDIO_MAX_RECORD_SEC   15
#define NOVA_AUDIO_MAX_PCM_BYTES    (NOVA_AUDIO_SAMPLE_RATE_HZ * 2 * NOVA_AUDIO_MAX_RECORD_SEC)
