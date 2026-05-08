# SmartAlign Player APK — Build Guide

## Project Structure
```
SmartAlignPlayer/
├── app/
│   ├── src/main/
│   │   ├── kotlin/com/smartalign/player/
│   │   │   └── MainActivity.kt        ← โค้ดหลักทั้งหมด
│   │   ├── assets/
│   │   │   └── index.html             ← SmartAlign Player (Index.html)
│   │   ├── res/
│   │   │   ├── layout/activity_main.xml
│   │   │   └── values/themes.xml
│   │   └── AndroidManifest.xml
│   └── build.gradle
├── build.gradle
└── settings.gradle
```

## วิธี Build

### 1. เตรียมไฟล์
```
คัดลอก Index.html → app/src/main/assets/index.html
```

### 2. เปิดด้วย Android Studio
- File → Open → เลือกโฟลเดอร์ SmartAlignPlayer
- รอ Gradle sync เสร็จ
- Build → Generate Signed APK หรือ Run บน Device

### 3. ทดสอบด่วน (ไม่ต้อง Sign)
- เชื่อมต่อ Android device (เปิด Developer Mode + USB Debugging)
- Run → Run 'app'
- APK ติดตั้งอัตโนมัติ

---

## วิธีใช้งาน

### อัพเดท SmartAlign.html
**ไม่ต้อง build APK ใหม่** — แค่:
1. เปิด SmartAlign Player
2. กด LOAD ENGINE
3. เลือก SmartAlign_V8_0_Player.html ใหม่จาก storage

### Flow ทั้งหมด
```
เปิดแอป → โหลด index.html จาก assets
↓ กด LOAD ENGINE → file picker เปิด (onShowFileChooser ✅)
↓ เลือก SmartAlign_V8_0_Player.html
↓ SmartAlign boot ใน srcdoc
↓ MIC → getUserMedia ✅ (permission จัดการแล้ว)
↓ IMPORT → file picker ✅ (onShowFileChooser)
↓ EXPORT → AndroidBridge.saveFile() → Downloads/ ✅
```

---

## สิ่งที่แก้ได้เทียบ AppMint

| Feature            | AppMint | Custom APK |
|--------------------|---------|------------|
| File Picker        | ❌ block | ✅ ทำงาน   |
| Download/Export    | ❌ error | ✅ บันทึกได้|
| Microphone         | ✅       | ✅          |
| Source Code Access | ❌       | ✅          |
| อัพเดทโดยไม่ rebuild| ✅      | ✅          |

---

## ข้อกำหนด
- Android Studio Hedgehog (2023.1.1) ขึ้นไป
- Android SDK 26+ (Android 8.0+)
- Kotlin 1.9.x
