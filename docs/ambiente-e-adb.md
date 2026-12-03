# Ambiente Local, Dependências e Guia ADB

## 1. Inventário Detalhado do Ambiente Instalado

Nenhum pacote global (`apt`) foi instalado ou alterado com `sudo`. Todas as ferramentas necessárias para compilar e testar o projeto Android foram instaladas na pasta do usuário `lloyd101`:

1. **Java Development Kit (JDK 21)**
   - **Origem**: API oficial Eclipse Adoptium (Temurin 21 Hotspot x64 Linux).
   - **Caminho**: `/home/lloyd101/.local/jdks/jdk-21.0.13.1+2` (`~346 MB`).
   - **Observação**: o sistema possuía apenas um JRE em `/opt/st/stm32cubeclt_1.22.0/jre`, insuficiente para compilação Android/Kotlin (`javac` ausente).

2. **Android SDK**
   - **Caminho**: `/home/lloyd101/Android/Sdk` (`~627 MB`).
   - **Componentes instalados via `sdkmanager`**:
     - `cmdline-tools;24.0` (`~/Android/Sdk/cmdline-tools/latest`)
     - `platform-tools` (`~/Android/Sdk/platform-tools`)
     - `platforms;android-35` (`~/Android/Sdk/platforms/android-35` — Android 15 / API 35)
     - `build-tools;35.0.0` e `build-tools;34.0.0` (`~/Android/Sdk/build-tools/`)
   - **Vínculo com o projeto**: `/home/lloyd101/app/local.properties` contém `sdk.dir=/home/lloyd101/Android/Sdk`.

3. **Gradle Wrapper e Bibliotecas**
   - **Wrapper**: Gradle `8.11.1` gerado no projeto (`/home/lloyd101/app/gradlew` e `/home/lloyd101/app/gradle/wrapper/`), com distribuição em `~/.gradle/wrapper/dists/gradle-8.11.1-bin` (`~146 MB`).
   - **Caches Maven/Gradle**: `~/.gradle/caches` (`~1.9 GB` no total, compartilhado com caches existentes anteriormente no computador).

4. **Como remover (se desejar desinstalar no futuro)**
   - Para remover apenas as ferramentas instaladas localmente para Android sem afetar outros projetos:
     - `rm -rf ~/.local/jdks/jdk-21.0.13.1+2 ~/Android/Sdk ~/.gradle/wrapper/dists/gradle-8.11.1-bin`

---

## 2. Guia Rápido de Build e Diagnóstico via ADB

### Variáveis de Sessão
Sempre que compilar via terminal (caso `JAVA_HOME` e `ANDROID_HOME` não estejam no seu `~/.zshrc`):

```bash
export JAVA_HOME="$HOME/.local/jdks/jdk-21.0.13.1+2"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$PATH"
```

### Build e Testes
```bash
cd /home/lloyd101/app
./gradlew testDebugUnitTest assembleDebug --no-daemon
```
- O APK gerado fica em: `app/build/outputs/apk/debug/app-debug.apk`.
- O relatório HTML/XML de testes unitários fica em: `app/build/test-results/testDebugUnitTest/`.

### Instalação, Execução e Logs no Aparelho (`adb`)
```bash
# 1. Confirmar aparelho autorizado
adb devices -l

# 2. Instalar ou atualizar mantendo dados/permissões
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Iniciar a Activity principal medindo tempo de launch
adb shell am start -W -n com.rfproximity.wifianalyzer/.MainActivity

# 4. Limpar buffer e acompanhar logs específicos do app
adb logcat -c
adb logcat -s RfProximityWifi:V ProximityBeep:V RfProximityService:V RfAzimuthSensor:V AndroidRuntime:E
```

### Comandos Úteis de Diagnóstico
- **Verificar se os bips de áudio estão saindo pelo canal de mídia sem mudo**:
  ```bash
  adb shell dumpsys audio | grep -A 8 -E "STREAM_MUSIC:|AudioPlaybackConfiguration"
  ```
  - Confirme que `STREAM_MUSIC` tem `Muted: false` e `streamVolume > 0`.
  - Durante o bip ligado com sinal acima do limiar, `AudioPlaybackConfiguration` para o UID do app deve aparecer sem `mutedState:streamVolume`.
- **Inspecionar estado atual do Wi-Fi e canais suportados pelo aparelho**:
  ```bash
  adb shell dumpsys wifi | head -n 60
  ```
- **Desativar temporariamente a limitação de 4 scans / 2 min** *(opcional, diretamente no aparelho)*:
  - *Configurações → Sistema → Opções do desenvolvedor → Limitação de busca Wi-Fi* (desativar).
