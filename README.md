# RF Proximity / Wi-Fi Analyzer

Aplicativo Android nativo (**Kotlin + Jetpack Compose + Material 3**) para medição de intensidade de sinal Wi-Fi (**RSSI em dBm**), análise espectral de pontos de acesso próximos (`2.4 GHz`, `5 GHz`, `6 GHz`), diagrama polar de recepção por azimute (`360°`) e feedback sonoro adaptativo por proximidade (**"bip"**) via `AudioTrack`.

---

## O que foi baixado e instalado no seu computador

Todo o ambiente foi instalado **exclusivamente em espaço de usuário** (sem alterações globais de sistema ou `sudo`):

| Componente | Caminho no disco | Versão / Conteúdo | Tamanho aproximado |
|---|---|---|---|
| **Eclipse Temurin JDK 21** | `~/.local/jdks/jdk-21.0.13.1+2` | OpenJDK `21.0.13.1+2` (`javac`, `java`, toolchain JVM) | `~346 MB` |
| **Android SDK Command-line Tools** | `~/Android/Sdk/cmdline-tools/latest` | `cmdline-tools;24.0` (`sdkmanager`, `apkanalyzer`, `lint`) | Incluído no SDK |
| **Android SDK Platform Tools** | `~/Android/Sdk/platform-tools` | `platform-tools` (`adb`, `fastboot`) | Incluído no SDK |
| **Android SDK Platform 15** | `~/Android/Sdk/platforms/android-35` | API Level `35` (Android 15, rev 2) | Incluído no SDK |
| **Android SDK Build-Tools** | `~/Android/Sdk/build-tools/` | `35.0.0` e `34.0.0` (`aapt2`, `d8`, `apksigner`, `zipalign`) | Total `~/Android/Sdk`: `~627 MB` |
| **Gradle Wrapper + Distribuição** | `~/.gradle/wrapper/dists/gradle-8.11.1-bin` | Gradle `8.11.1` | `~146 MB` |
| **Cache de dependências Gradle** | `~/.gradle/caches` | AGP `8.7.3`, Kotlin `2.0.21`, Jetpack Compose BOM `2024.12.01`, AndroidX *(compartilhado com caches Gradle pré-existentes)* | `~1.9 GB` |
| **Projeto Android + APK** | `/home/lloyd101/app` | Código-fonte, recursos, testes unitários e `app-debug.apk` | `~143 MB` |

> **Nota:** o arquivo `local.properties` na raiz do projeto aponta `sdk.dir=/home/lloyd101/Android/Sdk`. Nenhuma variável global foi gravada em `~/.bashrc` ou `~/.zshrc`.

---

## Como o aplicativo funciona

1. **Medição Wi-Fi em tempo real (`WifiMonitorRepository`)**:
   - **Rede conectada**: combina `ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` (Android 12+) com leitura contínua de `WifiInfo` a cada `~300 ms` fora da main thread (`Dispatchers.IO.limitedParallelism(1)`), exibindo RSSI bruto, RSSI suavizado por filtro **EMA**, banda, canal, frequência (MHz) e BSSID.
   - **Redes próximas (Scanner)**: executa `WifiManager.startScan()` com `BroadcastReceiver`, mapeia canais/bandas (`2.4 / 5 / 6 GHz`), calcula proximidade relativa (`0–100%`) e monitora a cota de **throttling do Android** (4 scans em janela deslizante de 2 minutos) sem travar a interface.
   - Permite alternar entre rastrear a **Rede Conectada** (alta taxa de atualização) ou fixar qualquer **AP específico** encontrado no scan.

2. **Alerta Sonoro Adaptativo (`ProximityBeepEngine`)**:
   - Usa `AudioTrack` (`MODE_STREAM`, PCM 16-bit mono a `44.1 kHz`) em thread dedicada de áudio com `AudioAttributes.USAGE_MEDIA` (canal **Mídia / `STREAM_MUSIC`**), garantindo funcionamento mesmo com o celular no modo silencioso/vibrar.
   - Gera pulsos senoidais curtos (`65 ms`) com envelope cosseno (`6 ms` de fade-in/out) para evitar estalos.
   - Quando o sinal ultrapassa o **limiar (dBm)** configurado, tanto a **cadência** (`1200 ms` → `110 ms`) quanto a **frequência do tom** (`520 Hz` → `1480 Hz`) aumentam progressivamente conforme o sinal aproxima de `-35 dBm`.
   - Inclui botão **Testar Bip**, alerta quando o volume de mídia estiver em `0%`, controle **Pausar / Retomar** e opção de **Segundo Plano** via Foreground Service (`RfProximityService`).

3. **Diagrama Polar RF 360° (`AzimuthSensorMonitor` + `RfPolarDiagramCard`)**:
   - Utiliza o sensor de orientação do aparelho (`TYPE_ROTATION_VECTOR`) para associar o RSSI medido ao azimute (`0°–359°` em 36 setores de `10°`).
   - Ao girar lentamente no próprio eixo segurando o telefone junto ao corpo, o app traça o **lóbulo polar medido** (aproveitando a atenuação direcional do corpo/aparelho) e destaca o azimute de pico.

4. **Espectro e Sobreposição de Canais (`ChannelSpectrumMath` + `ChannelSpectrumCard`)**:
   - Plota curvas parabólicas de largura de banda (`20 / 40 / 80 / 160 / 320 MHz`, usando `centerFreq0` real de cada AP) nas bandas `2.4 GHz`, `5 GHz` e `6 GHz`.
   - Calcula interferência por sobreposição espectral e recomenda os **3 canais mais limpos** da banda selecionada.

---

## Compilação, Testes e Execução via ADB

```bash
export JAVA_HOME="$HOME/.local/jdks/jdk-21.0.13.1+2"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$PATH"

cd /home/lloyd101/app

# Testes unitários + build do APK de debug
./gradlew testDebugUnitTest assembleDebug --no-daemon

# Verificar dispositivo conectado
adb devices -l

# Instalar / atualizar no dispositivo
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Abrir o aplicativo
adb shell am start -W -n com.rfproximity.wifianalyzer/.MainActivity

# Monitorar logs
adb logcat -s RfProximityWifi:V ProximityBeep:V RfProximityService:V AndroidRuntime:E
```

---

## Documentação Detalhada (`docs/`)

- [Arquitetura e Funcionamento](docs/arquitetura-e-funcionamento.md) — fluxo de dados, camadas, permissões Android 13–15, throttling e Foreground Service.
- [Diagrama de Radiação RF e Propagação](docs/diagrama-radiacao-rf.md) — física do sinal Wi-Fi, padrão dipolar vs. leitura escalar em smartphones e como o diagrama polar 360° funciona no app.
- [Ambiente Local e Guia ADB](docs/ambiente-e-adb.md) — detalhes do JDK 21, Android SDK, Gradle e comandos de diagnóstico (`logcat`, `dumpsys audio`, `dumpsys wifi`).
