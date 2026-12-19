# Game Universe Controle — V8 Pro (DualSense Console Architecture • Android 11)

## Arquitetura Modular
- `model/DualSenseConfig.kt`: Modelos de gatilhos adaptativos (`Vibration`, `Feedback`, `Weapon`, `Off`), perfis de precisão radial dos analógicos e estado completo do controle.
- `engine/PrecisionInputEngine.kt`: DSP de console com deadzone radial interna/externa, 4 curvas matemáticas (`LINEAR`, `PRECISION`, `DYNAMIC_S`, `INSTANT`), filtro anti-tremor EMA e auto-calibragem anti-drift.
- `engine/DualSenseHapticEngine.kt`: Sintetizador tátil Android 11 para simular os 3 efeitos adaptativos de L2/R2 (`Start Position`, `End Position`, `Resistive Strength`, `Amplitude`, `Frequency`).
- `network/WifiProtocolV8.kt` & `WifiGamepadSender.kt`: Protocolo binário 20 bytes de baixa latência (60Hz / 120Hz), telemetria de RTT (ms) + perda de pacotes, descoberta automática de TV Philco 40" e fallback TCP.
- `bluetooth/BluetoothHidGamepad.kt`: Controle Bluetooth HID nativo para TV Philco 40", PC e Android.
- `EmbeddedGamepadServer.kt` & `EmbeddedServerService.kt`: Servidor próprio HTTP + WebSocket + REST embutido no celular (porta 8080).
- `assets/gamepad_dualsense_v8.html`: Interface PlayStation 3D preta sobre fundo branco acinzentado limpo, com cores oficiais (△ verde, ○ vermelho, ✕ azul, □ rosa).

## Como gerar o `.apk` instalável (Android 11)
1. **Via GitHub Actions (grátis, sem instalar nada):** suba o conteúdo deste ZIP para um repositório no GitHub e execute **Actions → Compilar APK Android 11 (Game Universe Controle V8 Pro) → Run workflow**, depois baixe o artefato `GameUniverse-Controle-V8-Pro-Android11-APK`.
2. **Via Linux:** `bash compilar_apk_linux.sh GameUniverse_Controle_V8_Pro_Android11.zip`
