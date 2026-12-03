# Arquitetura e Funcionamento do Sistema

## 1. Visão Geral em Camadas

O projeto segue uma arquitetura modular enxuta sem frameworks pesados de injeção de dependência, utilizando um container explícito em `RfProximityApp` (`AppContainer`).

```text
app/src/main/java/com/rfproximity/wifianalyzer/
├── RfProximityApp.kt                 # Application + AppContainer (singletons controlados)
├── MainActivity.kt                   # Host Compose, permissões em runtime e lifecycle
├── domain/
│   ├── model/WifiModels.kt           # Modelos imutáveis de rede, scan, alvo e áudio
│   └── rf/
│       ├── RfSignalMath.kt           # Canais, EMA, proximidade, curva de bip, setores polares
│       └── ChannelSpectrumMath.kt    # Máscara espectral OFDM e recomendação de canais limpos
├── data/
│   ├── wifi/WifiMonitorRepository.kt # WifiManager + NetworkCallback + BroadcastReceiver + throttling
│   └── sensor/AzimuthSensorMonitor.kt# SensorManager (TYPE_ROTATION_VECTOR) para azimute 360°
├── audio/
│   └── ProximityBeepEngine.kt        # Síntese PCM 16-bit via AudioTrack em thread dedicada
├── service/
│   └── RfProximityService.kt         # Foreground Service opcional (mediaPlayback) para segundo plano
└── ui/
    ├── MainUiState.kt                # Estado único da tela (TrackingSessionState)
    ├── MainViewModel.kt              # Ponte reativa para a UI Compose
    ├── RfTrackingCoordinator.kt      # Orquestração de leituras, histórico, diagrama polar e áudio
    ├── RfProximityScreen.kt          # Tela principal Compose (Material 3)
    ├── theme/Theme.kt                # Paletas clara e escura
    └── components/                   # Medidor, gráfico Canvas, diagrama polar, controles e lista de APs
```

---

## 2. Fluxo de Dados em Tempo Real

```mermaid
flowchart LR
    WM["WifiManager / NetworkCallback"] -->|"~300 ms / Broadcast"| REPO["WifiMonitorRepository"]
    SENS["AzimuthSensorMonitor (Rotation Vector)"] -->|"Azimute 0..359°"| COORD["RfTrackingCoordinator"]
    REPO -->|"WifiEnvironmentState"| COORD
    COORD -->|"RfSignalMath (EMA + Curva)"| BEEP["ProximityBeepEngine (AudioTrack STREAM_MUSIC)"]
    COORD -->|"TrackingSessionState (StateFlow)"| UI["MainViewModel + RfProximityScreen"]
    COORD -.->|"Quando modo 2º plano ativo"| FGS["RfProximityService (Notificação)"]
```

---

## 3. Detalhes de Implementação no Android Moderno (API 26–35)

### Leitura da Rede Conectada vs. Pontos de Acesso Próximos
- **Rede Conectada (`TrackingTarget.ConnectedNetwork`)**:
  - No Android 12+ (API 31+), `ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` fornece `WifiInfo` sem redação de SSID/BSSID.
  - Em paralelo, uma corrotina serializada (`Dispatchers.IO.limitedParallelism(1)`) coleta `WifiManager.connectionInfo` a cada `300 ms` para capturar variações imediatas de RSSI conforme o usuário caminha.
- **AP Específico (`TrackingTarget.SpecificAp`)**:
  - Os dados vêm de `WifiManager.scanResults` disparados por `startScan()` + `SCAN_RESULTS_AVAILABLE_ACTION`.
  - Valores sentinela inválidos do Android (como `-127 dBm`) são descartados por `RfSignalMath.isPlausibleRssi()`.

### Permissões e Requisitos do Sistema
O app declara e verifica em tempo de execução:
1. `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` (exigidas pelo Android para acessar `scanResults`, SSID e BSSID).
2. `NEARBY_WIFI_DEVICES` (obrigatória no Android 13+ / API 33+; mantida **sem** `neverForLocation`, pois o aplicativo usa localização de scan Wi-Fi).
3. `POST_NOTIFICATIONS` (Android 13+) solicitada apenas quando o usuário ativa **Manter ativo em segundo plano**.
4. Verificação contínua de **Wi-Fi ligado** e **Serviço de Localização do Sistema ligado** (`LocationManagerCompat.isLocationEnabled`), pois com a localização global desligada o Android bloqueia scans Wi-Fi e oculta SSID/BSSID.

### Limitação de Throttling do Android
- Desde o Android 9/10, apps em primeiro plano podem chamar `WifiManager.startScan()` no máximo **4 vezes a cada 2 minutos** (a menos que o usuário desative *"Limitação de busca Wi-Fi"* nas *Opções do Desenvolvedor*).
- `WifiMonitorRepository` mantém uma janela deslizante de `120 s` com timestamps dos scans aceitos, agenda scans automáticos a cada `32 s` (respeitando a cota) e informa na interface se o retorno foi do cache (`EXTRA_RESULTS_UPDATED == false`) e quantos segundos faltam para o próximo slot.

---

## 4. Motor Sonoro (`ProximityBeepEngine`)

- Utiliza **`AudioTrack` (`MODE_STREAM`, `44.1 kHz`, PCM 16-bit mono)** com `AudioAttributes.USAGE_MEDIA` e `CONTENT_TYPE_SONIFICATION`.
- **Por que `USAGE_MEDIA`?** `USAGE_ASSISTANCE_SONIFICATION` é roteado para `STREAM_SYSTEM` / `STREAM_RING`, que fica mudo quando o aparelho está em modo Vibrar/Silencioso. Usar `USAGE_MEDIA` garante que o bip saia pelo canal de mídia (`STREAM_MUSIC`) e seja controlado diretamente pelos botões físicos de volume dentro da `MainActivity`.
- Cada pulso dura `65 ms` com janela cosseno de `6 ms` nas bordas (fade-in/out) seguida de `15 ms` de silêncio (`0`), evitando estalos no alto-falante.
- Mapeamento do sinal acima do limiar (`thresholdDbm`, padrão `-85 dBm` até `-35 dBm`):
  - **Intervalo entre bips**: reduz de `1200 ms` até `110 ms`.
  - **Frequência do tom**: sobe de `520 Hz` até `1480 Hz`.

---

## 5. Ciclo de Vida e Segundo Plano

- **Padrão (segundo plano desligado)**: ao minimizar o app (`Lifecycle.Event.ON_STOP`), `RfTrackingCoordinator` suspende imediatamente o monitoramento Wi-Fi, o sensor de orientação e os bips, retomando automaticamente em `ON_START` (a menos que o usuário tenha clicado em **Pausar**).
- **Modo em segundo plano ativado**: inicia `RfProximityService` com `foregroundServiceType="mediaPlayback"` e notificação contínua exibindo o RSSI atual e um botão **"Parar"**. Ao deslizar o app para fora dos recentes (`onTaskRemoved`), o serviço libera os recursos e se encerra corretamente.
